"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Check, Plus, Search, X } from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import Avatar from "@/components/Avatar";
import GlassModal from "@/components/GlassModal";
import ProfileModal from "@/components/ProfileModal";
import { displayName, handle } from "@/utils/format";
import type { FriendRequest, Profile } from "@/types";

type Tab = "friends" | "add" | "requests";

const PROFILE_COLS =
  "id, full_name, email, avatar_url, username, bio, pronouns, banner_url";

export default function PeopleModal({
  myId,
  onClose,
  onOpenChat,
}: {
  myId: string;
  onClose: () => void;
  onOpenChat: (id: string, profile: Profile) => void;
}) {
  const supabase = useMemo(() => createClient(), []);
  const [tab, setTab] = useState<Tab>("friends");
  const [friends, setFriends] = useState<Profile[]>([]);
  const [incoming, setIncoming] = useState<FriendRequest[]>([]);
  const [outgoing, setOutgoing] = useState<FriendRequest[]>([]);
  const [loading, setLoading] = useState(true);
  const [query, setQuery] = useState("");
  const [results, setResults] = useState<Profile[]>([]);
  const [searching, setSearching] = useState(false);
  const [sentTo, setSentTo] = useState<Set<string>>(new Set());
  const [toast, setToast] = useState<string | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const [viewProfile, setViewProfile] = useState<Profile | null>(null);

  const showToast = useCallback((msg: string) => {
    setToast(msg);
    window.setTimeout(() => setToast(null), 2600);
  }, []);

  const load = useCallback(async () => {
    const [fr, req] = await Promise.all([
      supabase.from("friends").select("friend_id").eq("user_id", myId),
      supabase
        .from("friend_requests")
        .select(
          "id, sender_id, receiver_id, status, created_at, sender:profiles!friend_requests_sender_id_fkey(" +
            PROFILE_COLS +
            "), receiver:profiles!friend_requests_receiver_id_fkey(" +
            PROFILE_COLS +
            ")"
        ),
    ]);
    const friendIds = (fr.data ?? []).map((r) => r.friend_id);
    let friendProfiles: Profile[] = [];
    if (friendIds.length > 0) {
      const { data } = await supabase
        .from("profiles")
        .select(PROFILE_COLS)
        .in("id", friendIds);
      friendProfiles = (data ?? []) as unknown as Profile[];
    }
    const rows = (req.data ?? []) as unknown as FriendRequest[];
    setFriends(friendProfiles);
    setIncoming(
      rows.filter((r) => r.receiver_id === myId && r.status === "pending")
    );
    setOutgoing(
      rows.filter((r) => r.sender_id === myId && r.status === "pending")
    );
    setLoading(false);
  }, [supabase, myId]);

  useEffect(() => {
    load();
  }, [load]);

  // Live updates while the modal is open.
  useEffect(() => {
    const ch = supabase
      .channel("people-live")
      .on(
        "postgres_changes",
        { event: "*", schema: "public", table: "friend_requests" },
        () => {
          load();
        }
      )
      .subscribe();
    return () => {
      supabase.removeChannel(ch);
    };
  }, [supabase, load]);

  // Search people by display name, username, or email.
  useEffect(() => {
    const q = query.trim();
    if (q.length === 0) {
      setResults([]);
      setSearching(false);
      return;
    }
    setSearching(true);
    const t = setTimeout(async () => {
      const { data } = await supabase
        .from("profiles")
        .select(PROFILE_COLS)
        .or(
          `full_name.ilike.%${q}%,username.ilike.%${q}%,email.ilike.%${q}%`
        )
        .neq("id", myId)
        .limit(12);
      setResults((data ?? []) as unknown as Profile[]);
      setSearching(false);
    }, 150);
    return () => clearTimeout(t);
  }, [query, supabase, myId]);

  const personState = useCallback(
    (p: Profile): "friend" | "requested" | "incoming" | "none" => {
      if (friends.some((f) => f.id === p.id)) return "friend";
      if (outgoing.some((r) => r.receiver_id === p.id) || sentTo.has(p.id))
        return "requested";
      if (incoming.some((r) => r.sender_id === p.id)) return "incoming";
      return "none";
    },
    [friends, outgoing, incoming, sentTo]
  );

  const sendRequest = async (p: Profile) => {
    setBusy(p.id);
    const { error } = await supabase.rpc("send_friend_request", {
      p_receiver: p.id,
    });
    setBusy(null);
    if (error) {
      showToast(error.message);
      return;
    }
    setSentTo((prev) => new Set(prev).add(p.id));
    showToast(`Friend request sent to ${displayName(p)}!`);
  };

  const respond = async (r: FriendRequest, accept: boolean) => {
    setBusy(r.id);
    await supabase.rpc("respond_friend_request", {
      p_request: r.id,
      p_accept: accept,
    });
    setBusy(null);
    load();
    if (accept) {
      showToast(
        `You are now friends with ${displayName(r.sender ?? {})}`
      );
    }
  };

  const cancelRequest = async (r: FriendRequest) => {
    setBusy(r.id);
    await supabase.from("friend_requests").delete().eq("id", r.id);
    setBusy(null);
    load();
  };

  const openChat = async (p: Profile, close: () => void) => {
    setBusy(p.id);
    const { data, error } = await supabase.rpc("get_or_create_conversation", {
      other_user: p.id,
    });
    setBusy(null);
    if (error || !data) {
      showToast(error?.message ?? "Could not open the chat");
      return;
    }
    onOpenChat(String(data), p);
    close();
  };

  const tabBtn = (id: Tab, label: string, badge?: number) => (
    <button
      key={id}
      onClick={() => setTab(id)}
      className={`relative flex-1 rounded-full px-3 py-1.5 text-[13px] font-medium transition-all duration-200 ${
        tab === id
          ? "bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-white shadow-[0_2px_8px_rgba(0,122,255,0.30)]"
          : "text-black/60 hover:bg-black/5 dark:text-white/60 dark:hover:bg-white/10"
      }`}
    >
      {label}
      {badge ? (
        <span className="absolute -right-0.5 -top-0.5 flex h-4 min-w-4 items-center justify-center rounded-full bg-red-500 px-1 text-[10px] font-bold text-white">
          {badge}
        </span>
      ) : null}
    </button>
  );

  return (
    <GlassModal title="People" onClose={onClose} width={440}>
      {(close) => (
        <>
          <div className="px-5 pt-1">
            {toast && (
              <div className="mb-2 animate-[jatext-slide-up_0.25s_ease-out] rounded-2xl bg-[#007AFF]/10 px-3.5 py-2 text-[13px] font-medium text-[#007AFF] dark:bg-[#007AFF]/20 dark:text-[#6EB8FF]">
                {toast}
              </div>
            )}
            <div className="flex gap-1 rounded-full bg-black/5 p-1 dark:bg-white/10">
              {tabBtn("friends", "Friends", 0)}
              {tabBtn("add", "Add")}
              {tabBtn("requests", "Requests", incoming.length)}
            </div>
          </div>

          <div
            key={tab}
            className="max-h-[360px] animate-[jatext-fade-in_0.2s_ease-out] overscroll-contain overflow-y-auto px-2.5 py-2.5"
          >
            {tab === "friends" && (
              <>
                {loading && (
                  <div className="px-2.5 py-8 text-center text-[13px] text-black/35 dark:text-white/35">
                    Loading...
                  </div>
                )}
                {!loading && friends.length === 0 && (
                  <div className="px-2.5 py-8 text-center text-[13px] text-black/35 dark:text-white/35">
                    No friends yet. Open the Add tab to find people and send a
                    friend request.
                  </div>
                )}
                {friends.map((p) => (
                  <div
                    key={p.id}
                    onClick={() => setViewProfile(p)}
                    className="flex w-full cursor-pointer items-center gap-3 rounded-2xl px-2.5 py-2 transition-colors hover:bg-black/5 dark:hover:bg-white/10"
                  >
                    <Avatar src={p.avatar_url} name={displayName(p)} size={40} />
                    <div className="min-w-0 flex-1">
                      <div className="truncate text-[15px] font-semibold">
                        {displayName(p)}
                      </div>
                      <div className="truncate text-[13px] text-black/45 dark:text-white/45">
                        {handle(p)}
                      </div>
                    </div>
                    <button
                      onClick={(e) => {
                        e.stopPropagation();
                        void openChat(p, close);
                      }}
                      disabled={busy === p.id}
                      className="shrink-0 rounded-full bg-[#007AFF]/10 px-3 py-1.5 text-[11px] font-medium text-[#007AFF] transition-transform duration-150 hover:scale-105 active:scale-90 disabled:opacity-50 dark:bg-[#007AFF]/25 dark:text-[#6EB8FF]"
                    >
                      Message
                    </button>
                  </div>
                ))}
              </>
            )}

            {tab === "add" && (
              <>
                <div className="px-2.5 pb-2">
                  <div className="relative">
                    <Search
                      size={15}
                      className="absolute left-3 top-1/2 -translate-y-1/2 text-black/35 dark:text-white/35"
                    />
                    <input
                      autoFocus
                      value={query}
                      onChange={(e) => setQuery(e.target.value)}
                      placeholder="Search by display name or @username"
                      className="h-10 w-full rounded-full bg-black/5 pl-9 pr-3 text-[14px] text-[#1D1D1F] outline-none transition-colors placeholder:text-black/35 focus:bg-black/10 dark:bg-white/10 dark:text-white dark:placeholder:text-white/30 dark:focus:bg-white/15"
                    />
                  </div>
                </div>
                {query.trim() === "" && (
                  <div className="px-2.5 py-6 text-center text-[13px] text-black/35 dark:text-white/35">
                    Find people on JaText by their display name or username.
                  </div>
                )}
                {searching && query.trim() !== "" && (
                  <div className="px-2.5 py-6 text-center text-[13px] text-black/35 dark:text-white/35">
                    Searching...
                  </div>
                )}
                {!searching && query.trim() !== "" && results.length === 0 && (
                  <div className="px-2.5 py-6 text-center text-[13px] text-black/35 dark:text-white/35">
                    No people found for &ldquo;{query.trim()}&rdquo;
                  </div>
                )}
                {results.map((p) => {
                  const st = personState(p);
                  return (
                    <div
                      key={p.id}
                      onClick={() => setViewProfile(p)}
                      className="flex w-full cursor-pointer items-center gap-3 rounded-2xl px-2.5 py-2 transition-colors hover:bg-black/5 dark:hover:bg-white/10"
                    >
                      <Avatar
                        src={p.avatar_url}
                        name={displayName(p)}
                        size={40}
                      />
                      <div className="min-w-0 flex-1">
                        <div className="truncate text-[15px] font-semibold">
                          {displayName(p)}
                        </div>
                        <div className="truncate text-[13px] text-black/45 dark:text-white/45">
                          {handle(p)}
                        </div>
                      </div>
                      {st === "none" && (
                        <button
                          onClick={(e) => {
                            e.stopPropagation();
                            void sendRequest(p);
                          }}
                          disabled={busy === p.id}
                          title={`Add ${displayName(p)}`}
                          className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-[#007AFF] text-white shadow-[0_2px_8px_rgba(0,122,255,0.30)] transition-transform duration-150 hover:scale-110 active:scale-90 disabled:opacity-50"
                        >
                          <Plus size={16} />
                        </button>
                      )}
                      {st === "friend" && (
                        <span className="shrink-0 rounded-full bg-black/5 px-2.5 py-1 text-[11px] font-medium text-black/50 dark:bg-white/10 dark:text-white/50">
                          Friend
                        </span>
                      )}
                      {st === "requested" && (
                        <span className="shrink-0 rounded-full bg-[#007AFF]/10 px-2.5 py-1 text-[11px] font-medium text-[#007AFF] dark:bg-[#007AFF]/20 dark:text-[#6EB8FF]">
                          Sent
                        </span>
                      )}
                      {st === "incoming" && (
                        <button
                          onClick={(e) => {
                            e.stopPropagation();
                            setTab("requests");
                          }}
                          className="shrink-0 rounded-full bg-[#007AFF]/10 px-2.5 py-1 text-[11px] font-medium text-[#007AFF] dark:bg-[#007AFF]/20 dark:text-[#6EB8FF]"
                        >
                          Respond
                        </button>
                      )}
                    </div>
                  );
                })}
              </>
            )}

            {tab === "requests" && (
              <>
                {!loading && incoming.length === 0 && outgoing.length === 0 && (
                  <div className="px-2.5 py-8 text-center text-[13px] text-black/35 dark:text-white/35">
                    No pending requests.
                  </div>
                )}
                {incoming.map((r) => (
                  <div
                    key={r.id}
                    className="flex w-full items-center gap-3 rounded-2xl px-2.5 py-2"
                  >
                    <button
                      onClick={() =>
                        r.sender && setViewProfile(r.sender)
                      }
                      title="View profile"
                    >
                      <Avatar
                        src={r.sender?.avatar_url}
                        name={displayName(r.sender ?? {})}
                        size={40}
                      />
                    </button>
                    <div className="min-w-0 flex-1">
                      <div className="truncate text-[15px] font-semibold">
                        {displayName(r.sender ?? {})}
                      </div>
                      <div className="truncate text-[13px] text-black/45 dark:text-white/45">
                        {handle(r.sender ?? {})} wants to chat
                      </div>
                    </div>
                    <button
                      onClick={() => respond(r, true)}
                      disabled={busy === r.id}
                      title="Accept"
                      className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-[#007AFF] text-white shadow-[0_2px_8px_rgba(0,122,255,0.30)] transition-transform duration-150 hover:scale-110 active:scale-90 disabled:opacity-50"
                    >
                      <Check size={16} />
                    </button>
                    <button
                      onClick={() => respond(r, false)}
                      disabled={busy === r.id}
                      title="Decline"
                      className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-black/5 text-black/50 transition-colors hover:bg-black/10 disabled:opacity-50 dark:bg-white/10 dark:text-white/50 dark:hover:bg-white/20"
                    >
                      <X size={16} />
                    </button>
                  </div>
                ))}
                {outgoing.map((r) => (
                  <div
                    key={r.id}
                    className="flex w-full items-center gap-3 rounded-2xl px-2.5 py-2"
                  >
                    <button
                      onClick={() =>
                        r.receiver && setViewProfile(r.receiver)
                      }
                      title="View profile"
                    >
                      <Avatar
                        src={r.receiver?.avatar_url}
                        name={displayName(r.receiver ?? {})}
                        size={40}
                      />
                    </button>
                    <div className="min-w-0 flex-1">
                      <div className="truncate text-[15px] font-semibold">
                        {displayName(r.receiver ?? {})}
                      </div>
                      <div className="truncate text-[13px] text-black/45 dark:text-white/45">
                        Waiting for {handle(r.receiver ?? {})} to accept
                      </div>
                    </div>
                    <button
                      onClick={() => cancelRequest(r)}
                      disabled={busy === r.id}
                      title="Cancel request"
                      className="shrink-0 rounded-full bg-black/5 px-3 py-1.5 text-[11px] font-medium text-black/50 transition-colors hover:bg-black/10 disabled:opacity-50 dark:bg-white/10 dark:text-white/50 dark:hover:bg-white/20"
                    >
                      Cancel
                    </button>
                  </div>
                ))}
              </>
            )}
          </div>

          {viewProfile && (
            <ProfileModal
              profile={viewProfile}
              canMessage={personState(viewProfile) === "friend"}
              onMessage={(p) => void openChat(p, () => setViewProfile(null))}
              onClose={() => setViewProfile(null)}
            />
          )}
        </>
      )}
    </GlassModal>
  );
}
