"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { MessageCircle } from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import Sidebar from "@/components/Sidebar";
import SettingsModal from "@/components/SettingsModal";
import ChatWindow from "@/components/ChatWindow";
import { CONVERSATIONS_CHANGED } from "@/utils/chatActions";
import { PresenceContext } from "@/components/Presence";
import { ensurePush } from "@/components/push";
import type { ChatMessage, Conversation, Profile, UserInfo } from "@/types";

const UNSENT_PREVIEW = "This message was unsended.";

const PROFILE_COLS =
  "id, full_name, email, avatar_url, username, bio, pronouns, banner_url, bubble_style";

function LoadingScreen() {
  return (
    <div className="flex h-dvh items-center justify-center">
      <div className="flex h-14 w-14 items-center justify-center rounded-2xl bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-white shadow-[0_2px_10px_rgba(0,122,255,0.35)]">
        <MessageCircle size={26} />
      </div>
    </div>
  );
}

function EmptyState() {
  return (
    <div className="hidden h-full w-full items-center justify-center md:flex">
      <div className="text-center">
        <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-2xl bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-white shadow-[0_2px_10px_rgba(0,122,255,0.35)]">
          <MessageCircle size={26} />
        </div>
        <div className="mt-4 text-[15px] font-semibold text-black/60 dark:text-white/60">
          Your conversations
        </div>
        <div className="mt-1 max-w-[240px] text-[13px] text-black/40 dark:text-white/40">
          Pick a chat on the left, or open People to add friends.
        </div>
      </div>
    </div>
  );
}

export default function ChatApp() {
  const supabase = useMemo(() => createClient(), []);
  // If this browser already has permission (and the user has not turned notifications off),
  // restore its subscription and register it for the signed-in user. Subscriptions can be lost
  // or rotate, and a shared device may change owner.
  useEffect(() => {
    void ensurePush(supabase);
  }, [supabase]);
  const router = useRouter();
  // Settings opens in the main pane (not a popup), like the phone's You tab.
  const [settingsOpen, setSettingsOpen] = useState(false);
  const searchParams = useSearchParams();
  const activeId = searchParams.get("c");
  // Set when arriving from Starred messages: scroll to this message.
  const jumpMessageId = searchParams.get("m");
  const jumpNonce = searchParams.get("t") ?? "";
  const [user, setUser] = useState<UserInfo | null>(null);
  const [conversations, setConversations] = useState<Conversation[]>([]);
  const [requestCount, setRequestCount] = useState(0);
  const [ready, setReady] = useState(false);
  // My id for realtime handlers that cannot read state.
  const meId = useRef<string | null>(null);
  // Users online right now (realtime presence), for the avatar dots.
  const [onlineIds, setOnlineIds] = useState<ReadonlySet<string>>(new Set());

  // Auth guard + conversation load. Reused for background resync.
  const loadAll = useCallback(async () => {
    const {
      data: { user },
    } = await supabase.auth.getUser();
    if (!user) {
      router.replace("/login");
      return;
    }
    meId.current = user.id;
    // Opening the app means I have received everything waiting for me.
    // supabase-js builders only send when awaited or .then()ed; `void` alone never sends.
    supabase.rpc("mark_delivered", { p_conv: null }).then(() => {});

      // Own profile (with a fallback for users created before the trigger).
      let { data: profile } = await supabase
        .from("profiles")
        .select(`${PROFILE_COLS}, username_changed_at`)
        .eq("id", user.id)
        .maybeSingle();

      if (!profile) {
        const meta = (user.user_metadata ?? {}) as Record<string, string>;
        const fallback = {
          id: user.id,
          full_name: meta.full_name ?? meta.name ?? "",
          email: user.email ?? "",
          avatar_url: meta.avatar_url ?? meta.picture ?? "",
          username: null,
          username_changed_at: null,
          bio: null,
          pronouns: null,
          banner_url: null,
          bubble_style: null,
        };
        await supabase.from("profiles").upsert(fallback);
        profile = fallback;
      }

      // Every participant row of conversations I belong to (RLS scopes this).
      const { data: participantRows } = await supabase
        .from("conversation_participants")
        .select("conversation_id, user_id, hidden_at");

      const rows = participantRows ?? [];
      // Chats I deleted stay out of my list until someone writes to them again.
      const hiddenForMe = new Set(
        rows
          .filter((r) => r.user_id === user.id && r.hidden_at)
          .map((r) => r.conversation_id)
      );
      const convIds = Array.from(new Set(rows.map((r) => r.conversation_id))).filter(
        (id) => !hiddenForMe.has(id)
      );
      const loaded: Conversation[] = [];

      if (convIds.length > 0) {
        const [convRes, msgRes, profRes, hideRes] = await Promise.all([
          supabase
            .from("conversations")
            .select("id, last_message_at, theme_key, theme_url")
            .in("id", convIds),
          supabase
            .from("messages")
            .select("id, conversation_id, sender_id, content, created_at, unsent_at")
            .in("conversation_id", convIds)
            .order("created_at", { ascending: false })
            .limit(500),
          supabase
            .from("profiles")
            .select(PROFILE_COLS)
            .in(
              "id",
              Array.from(
                new Set(
                  rows
                    .filter((r) => r.user_id !== user.id)
                    .map((r) => r.user_id)
                )
              )
            ),
          // My own hides only (RLS): what I cleared or unsent for me.
          supabase.from("message_hides").select("message_id"),
        ]);

        const profMap = new Map(
          (profRes.data ?? []).map((p) => [p.id, p])
        );

        // Messages I cleared (or unsent for me) must not show as the preview.
        const hiddenByMe = new Set(
          (hideRes.data ?? []).map((h) => h.message_id as string)
        );
        const lastMap = new Map<
          string,
          { sender_id: string; content: string; created_at: string }
        >();
        for (const m of msgRes.data ?? []) {
          if (hiddenByMe.has(m.id)) continue;
          if (!lastMap.has(m.conversation_id)) {
            lastMap.set(m.conversation_id, {
              sender_id: m.sender_id,
              content: m.unsent_at ? UNSENT_PREVIEW : m.content,
              created_at: m.created_at,
            });
          }
        }

        for (const id of convIds) {
          const otherRow = rows.find(
            (r) => r.conversation_id === id && r.user_id !== user.id
          );
          if (!otherRow) continue;
          const other = profMap.get(otherRow.user_id);
          const conv = (convRes.data ?? []).find((c) => c.id === id);
          const last = lastMap.get(id);
          loaded.push({
            id,
            theme_key: conv?.theme_key ?? "default",
            theme_url: conv?.theme_url ?? null,
            last_message_at:
              conv?.last_message_at ??
              last?.created_at ??
              new Date().toISOString(),
            other: {
              id: otherRow.user_id,
              full_name: other?.full_name ?? null,
              email: other?.email ?? null,
              avatar_url: other?.avatar_url ?? null,
              username: other?.username ?? null,
              bio: other?.bio ?? null,
              pronouns: other?.pronouns ?? null,
              banner_url: other?.banner_url ?? null,
            },
            lastMessage: last ?? null,
          });
        }

        loaded.sort(
          (a, b) =>
            new Date(b.last_message_at).getTime() -
            new Date(a.last_message_at).getTime()
        );
      }

      const { count: pending } = await supabase
        .from("friend_requests")
        .select("id", { count: "exact", head: true })
        .eq("receiver_id", user.id)
        .eq("status", "pending");

      const p = profile as Record<string, string | null>;
      setUser({
        id: user.id,
        full_name:
          p.full_name ||
          (user.email ? user.email.split("@")[0] : "") ||
          "Me",
        email: p.email || user.email || "",
        avatar_url: p.avatar_url,
        username: p.username ?? null,
        username_changed_at: p.username_changed_at ?? null,
        bio: p.bio ?? null,
        pronouns: p.pronouns ?? null,
        banner_url: p.banner_url ?? null,
        bubble_style: p.bubble_style ?? null,
      });
      setConversations(loaded);
      setRequestCount(pending ?? 0);
      setReady(true);
  }, [supabase, router]);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  // Resync conversations when returning from the background (PWA/TWA).
  useEffect(() => {
    const onVis = () => {
      if (document.visibilityState === "visible") void loadAll();
    };
    document.addEventListener("visibilitychange", onVis);
    return () => document.removeEventListener("visibilitychange", onVis);
  }, [loadAll]);

  // A theme set by the other person changes this chat live, here and in the list.
  useEffect(() => {
    const channel = supabase
      .channel("sidebar-themes")
      .on(
        "postgres_changes",
        { event: "UPDATE", schema: "public", table: "conversations" },
        (payload) => {
          const c = payload.new as { id: string; theme_key?: string; theme_url?: string | null };
          setConversations((prev) =>
            prev.map((x) =>
              x.id === c.id ? { ...x, theme_key: c.theme_key ?? "default", theme_url: c.theme_url ?? null } : x
            )
          );
        }
      )
      .subscribe();
    return () => {
      supabase.removeChannel(channel);
    };
  }, [supabase]);

  // Unsending the newest message updates its preview on both sides.
  useEffect(() => {
    const channel = supabase
      .channel("sidebar-unsends")
      .on(
        "postgres_changes",
        { event: "UPDATE", schema: "public", table: "messages" },
        (payload) => {
          const m = payload.new as { conversation_id: string; created_at: string; unsent_at: string | null };
          if (!m.unsent_at) return;
          setConversations((prev) =>
            prev.map((c) =>
              c.id === m.conversation_id &&
              c.lastMessage?.created_at === m.created_at
                ? { ...c, lastMessage: { ...c.lastMessage, content: UNSENT_PREVIEW } }
                : c
            )
          );
        }
      )
      .subscribe();
    return () => {
      supabase.removeChannel(channel);
    };
  }, [supabase]);

  // Sidebar previews stay live: any new message updates the row and re-sorts.
  // Chats in the list right now, read by the realtime handler below.
  const knownIds = useRef<Set<string>>(new Set());
  useEffect(() => {
    knownIds.current = new Set(conversations.map((c) => c.id));
  }, [conversations]);

  useEffect(() => {
    const channel = supabase
      .channel("sidebar-messages")
      .on(
        "postgres_changes",
        { event: "INSERT", schema: "public", table: "messages" },
        (payload) => {
          const m = payload.new as ChatMessage;
          // Someone else's message reached this device: mark it delivered for them.
          if (m.sender_id !== meId.current && m.conversation_id) {
            supabase.rpc("mark_delivered", { p_conv: m.conversation_id }).then(() => {});
          }
          // A chat I had deleted comes back when someone writes to it: reload the list.
          if (!m.conversation_id || !knownIds.current.has(m.conversation_id)) {
            void loadAll();
            return;
          }
          setConversations((prev) => {
            const next = prev.map((c) =>
              c.id === m.conversation_id
                ? {
                    ...c,
                    last_message_at: m.created_at,
                    lastMessage: {
                      sender_id: m.sender_id,
                      content: m.unsent_at ? UNSENT_PREVIEW : m.content,
                      created_at: m.created_at,
                    },
                  }
                : c
            );
            next.sort(
              (a, b) =>
                new Date(b.last_message_at).getTime() -
                new Date(a.last_message_at).getTime()
            );
            return next;
          });
        }
      )
      .subscribe();

    return () => {
      supabase.removeChannel(channel);
    };
  }, [supabase, loadAll]);

  // Profile updates propagate instantly to everyone: names, usernames, and
  // avatars refresh live in chat rows, the header, and the footer.
  useEffect(() => {
    const channel = supabase
      .channel("profiles-sync")
      .on(
        "postgres_changes",
        { event: "UPDATE", schema: "public", table: "profiles" },
        (payload) => {
          const p = payload.new as Profile;
          setUser((u) =>
            u && u.id === p.id
              ? {
                  ...u,
                  full_name: p.full_name ?? u.full_name,
                  email: p.email ?? u.email,
                  avatar_url: p.avatar_url,
                  username: p.username ?? null,
                  bio: p.bio ?? null,
                  pronouns: p.pronouns ?? null,
                  banner_url: p.banner_url ?? null,
                  bubble_style: p.bubble_style ?? u.bubble_style ?? null,
                }
              : u
          );
          setConversations((prev) =>
            prev.map((c) =>
              c.other.id === p.id
                ? {
                    ...c,
                    other: {
                      id: p.id,
                      full_name: p.full_name,
                      email: p.email,
                      avatar_url: p.avatar_url,
                      username: p.username ?? null,
                      bio: p.bio ?? null,
                      pronouns: p.pronouns ?? null,
                      banner_url: p.banner_url ?? null,
                    },
                  }
                : c
            )
          );
        }
      )
      .subscribe();

    return () => {
      supabase.removeChannel(channel);
    };
  }, [supabase]);

  // Incoming friend requests raise the badge live.
  useEffect(() => {
    if (!user) return;
    const channel = supabase
      .channel(`friend-requests-${user.id}`)
      .on(
        "postgres_changes",
        {
          event: "*",
          schema: "public",
          table: "friend_requests",
          filter: `receiver_id=eq.${user.id}`,
        },
        () => {
          supabase
            .from("friend_requests")
            .select("id", { count: "exact", head: true })
            .eq("receiver_id", user.id)
            .eq("status", "pending")
            .then(({ count }) => setRequestCount(count ?? 0));
        }
      )
      .subscribe();

    return () => {
      supabase.removeChannel(channel);
    };
  }, [supabase, user]);

  const select = useCallback(
    (id: string | null) => {
      router.push(id ? `/chats?c=${id}` : "/chats", { scroll: false });
    },
    [router]
  );

  // Clear, delete (leave), and block changes re-read the list.
  useEffect(() => {
    const onChanged = () => void loadAll();
    window.addEventListener(CONVERSATIONS_CHANGED, onChanged);
    return () => window.removeEventListener(CONVERSATIONS_CHANGED, onChanged);
  }, [loadAll]);

  const onCreate = useCallback(
    (id: string, profile: Profile) => {
      setConversations((prev) => {
        if (prev.some((c) => c.id === id)) return prev;
        const next = [
          {
            id,
            last_message_at: new Date().toISOString(),
            other: profile,
            lastMessage: null,
          },
          ...prev,
        ];
        return next;
      });
      select(id);
    },
    [select]
  );

  // Presence: I am online while my realtime socket is open. Closing the app or
  // tab (or the phone backgrounding it) drops the socket, so I go offline.
  const uid = user?.id;
  useEffect(() => {
    if (!uid) return;
    const channel = supabase.channel("online", {
      config: { presence: { key: uid } },
    });
    channel.on("presence", { event: "sync" }, () => {
      setOnlineIds(new Set(Object.keys(channel.presenceState())));
    });
    // Re-announce every 20 seconds. Other devices refresh their list from these updates,
    // so someone who was already online when they opened the chat appears promptly.
    let beat: number | null = null;
    const announce = () =>
      void channel.track({ user_id: uid, online_at: new Date().toISOString() });
    channel.subscribe((status) => {
      if (status === "SUBSCRIBED") {
        announce();
        if (beat === null) beat = window.setInterval(announce, 20_000);
      }
    });
    return () => {
      if (beat !== null) window.clearInterval(beat);
      void supabase.removeChannel(channel);
    };
  }, [supabase, uid]);

  if (!ready || !user) return <LoadingScreen />;

  const activeConversation = conversations.find((c) => c.id === activeId);

  return (
    <PresenceContext.Provider value={onlineIds}>
    <div className="flex h-dvh overflow-hidden">
      <div className="pointer-events-none fixed inset-0">
        <div className="absolute -left-32 -top-32 h-96 w-96 rounded-full bg-blue-300/25 blur-3xl dark:bg-blue-500/10" />
        <div className="absolute right-0 top-1/3 h-[26rem] w-[26rem] rounded-full bg-cyan-200/25 blur-3xl dark:bg-cyan-400/10" />
        <div className="absolute -bottom-24 left-1/3 h-80 w-80 rounded-full bg-sky-200/25 blur-3xl dark:bg-sky-400/10" />
      </div>

      <Sidebar
        user={user}
        conversations={conversations}
        activeId={activeId}
        mobileVisible={!activeId && !settingsOpen}
        requestCount={requestCount}
        onSelect={(id) => {
          setSettingsOpen(false);
          select(id);
        }}
        onCreate={(id, profile) => {
          setSettingsOpen(false);
          onCreate(id, profile);
        }}
        onProfileUpdated={(u) => setUser(u)}
        onOpenSettings={() => setSettingsOpen(true)}
      />

      <section
        className={`relative min-w-0 flex-1 ${activeId || settingsOpen ? "flex" : "hidden md:flex"}`}
      >
        {settingsOpen ? (
          <SettingsModal
            variant="page"
            user={user}
            conversations={conversations}
            onClose={() => setSettingsOpen(false)}
            onUpdated={(u) => setUser(u)}
            onSignedOut={() => {
              setSettingsOpen(false);
              router.replace("/login");
              router.refresh();
            }}
          />
        ) : activeConversation ? (
          <ChatWindow
            key={activeConversation.id}
            user={user}
            conversation={activeConversation}
            conversations={conversations}
            jumpTo={jumpMessageId ? { id: jumpMessageId, nonce: jumpNonce } : null}
            onBack={() => select(null)}
            onOpenChat={onCreate}
            onThemeChanged={(id, key, url) =>
              setConversations((prev) =>
                prev.map((c) => (c.id === id ? { ...c, theme_key: key, theme_url: url } : c))
              )
            }
            onBubbleSaved={(key) => setUser((u) => (u ? { ...u, bubble_style: key } : u))}
            onRemoved={(id) => {
              setConversations((prev) => prev.filter((c) => c.id !== id));
              select(null);
            }}
          />
        ) : (
          <EmptyState />
        )}
      </section>
    </div>
    </PresenceContext.Provider>
  );
}
