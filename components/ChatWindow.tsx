"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { ArrowLeft, ArrowUp, AudioLines, ChevronRight, Video } from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import Avatar from "@/components/Avatar";
import PeopleModal from "@/components/PeopleModal";
import ProfileModal from "@/components/ProfileModal";
import { dayLabel, handle, startOfLocal, timeShort } from "@/utils/format";
import type { ChatMessage, Conversation, UserInfo } from "@/types";

const THIRTY_MIN = 30 * 60 * 1000;
const TYPING_INTERVAL_MS = 1800;
const TYPING_VISIBLE_MS = 2600;

function nameOf(p: { full_name?: string | null; email?: string | null }) {
  if (p.full_name && p.full_name.trim().length > 0) return p.full_name.trim();
  if (p.email && p.email.includes("@")) return p.email.split("@")[0];
  return "Unnamed";
}

const sideBtn =
  "flex h-10 w-10 shrink-0 items-center justify-center rounded-full border border-black/5 bg-white/70 text-black/60 shadow-[0_4px_16px_rgba(0,0,0,0.08)] backdrop-blur-xl transition-transform duration-150 hover:scale-105 active:scale-95 dark:border-white/10 dark:bg-white/10 dark:text-white/70";

export default function ChatWindow({
  user,
  conversation,
  onBack,
  onOpenChat,
}: {
  user: UserInfo;
  conversation: Conversation;
  onBack: () => void;
  onOpenChat: (id: string, profile: Conversation["other"]) => void;
}) {
  const supabase = useMemo(() => createClient(), []);
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [text, setText] = useState("");
  const [otherTyping, setOtherTyping] = useState(false);
  const [showPeople, setShowPeople] = useState(false);
  const [showProfile, setShowProfile] = useState(false);
  const scrollRef = useRef<HTMLDivElement>(null);
  const taRef = useRef<HTMLTextAreaElement>(null);
  const channelRef = useRef<ReturnType<typeof supabase.channel> | null>(null);
  const typingSentAt = useRef(0);
  const typingHideTimer = useRef<number | null>(null);

  // Load history once per conversation, then stream new messages live.
  useEffect(() => {
    let cancelled = false;
    setLoaded(false);
    setMessages([]);
    setOtherTyping(false);

    const load = async () => {
      const { data } = await supabase
        .from("messages")
        .select("id, sender_id, content, created_at")
        .eq("conversation_id", conversation.id)
        .order("created_at", { ascending: true })
        .limit(500);
      if (!cancelled) {
        setMessages((data ?? []) as ChatMessage[]);
        setLoaded(true);
      }
    };
    load();

    const channel = supabase
      .channel(`room:${conversation.id}`)
      .on(
        "postgres_changes",
        {
          event: "INSERT",
          schema: "public",
          table: "messages",
          filter: `conversation_id=eq.${conversation.id}`,
        },
        (payload) => {
          const m = payload.new as ChatMessage;
          setMessages((prev) => {
            // Strict id-based reconciliation: identical consecutive texts
            // are separate rows and must all show.
            const idx = prev.findIndex(
              (x) => x.id === m.id || x.real_id === m.id
            );
            if (idx === -1) return [...prev, { ...m, real_id: m.id }];
            // Confirm the matching optimistic bubble without changing its
            // React key (a key change would remount and replay the pop-in).
            return prev.map((x) =>
              x.id === m.id || x.real_id === m.id ? { ...x, pending: false } : x
            );
          });
        }
      )
      // Typing indicator over realtime broadcast: no database writes.
      .on("broadcast", { event: "typing" }, ({ payload }) => {
        const p = payload as { user_id?: string };
        if (!p || p.user_id === user.id) return;
        setOtherTyping(true);
        if (typingHideTimer.current) {
          window.clearTimeout(typingHideTimer.current);
        }
        typingHideTimer.current = window.setTimeout(
          () => setOtherTyping(false),
          TYPING_VISIBLE_MS
        );
      })
      .subscribe((status) => {
        if (status === "SUBSCRIBED") {
          channelRef.current = channel;
        }
      });

    return () => {
      cancelled = true;
      channelRef.current = null;
      if (typingHideTimer.current) {
        window.clearTimeout(typingHideTimer.current);
      }
      supabase.removeChannel(channel);
    };
  }, [supabase, conversation.id, user.id]);

  // Resync messages when returning from the background (PWA/TWA); keeps any
  // in-flight optimistic bubbles that have not been confirmed yet.
  useEffect(() => {
    const onVis = async () => {
      if (document.visibilityState !== "visible") return;
      const { data } = await supabase
        .from("messages")
        .select("id, sender_id, content, created_at")
        .eq("conversation_id", conversation.id)
        .order("created_at", { ascending: true })
        .limit(500);
      if (!data) return;
      const rows = data as ChatMessage[];
      setMessages((prev) => {
        const keep = prev.filter(
          (m) =>
            m.pending &&
            !m.failed &&
            !rows.some(
              (r) =>
                r.sender_id === m.sender_id &&
                r.content === m.content &&
                Math.abs(
                  new Date(r.created_at).getTime() -
                    new Date(m.created_at).getTime()
                ) < 15000
            )
        );
        return [...rows, ...keep];
      });
    };
    document.addEventListener("visibilitychange", onVis);
    return () => document.removeEventListener("visibilitychange", onVis);
  }, [supabase, conversation.id]);

  useEffect(() => {
    const el = scrollRef.current;
    if (el) el.scrollTop = el.scrollHeight;
  }, [messages, loaded, otherTyping]);

  const send = useCallback(
    async (contentOverride?: string) => {
      const content = (contentOverride ?? text).trim();
      if (!content) return;
      if (!contentOverride) {
        setText("");
        if (taRef.current) taRef.current.style.height = "auto";
      }

      const tempId = crypto.randomUUID();
      const temp: ChatMessage = {
        id: tempId,
        sender_id: user.id,
        content,
        created_at: new Date().toISOString(),
        pending: true,
      };
      setMessages((prev) => [...prev, temp]);

      const { data, error } = await supabase
        .from("messages")
        .insert({
          conversation_id: conversation.id,
          sender_id: user.id,
          content,
        })
        .select("id, sender_id, content, created_at")
        .single();

      if (error) {
        console.error("Send failed:", error.message);
        setMessages((prev) =>
          prev.map((m) =>
            m.id === tempId ? { ...m, pending: false, failed: true } : m
          )
        );
        return;
      }

      const row = data as ChatMessage;
      setMessages((prev) => {
        // The realtime echo may have landed before the REST response. If so,
        // drop the optimistic copy and keep the echo.
        const echoLanded = prev.some(
          (x) => x.id === row.id || x.real_id === row.id
        );
        if (echoLanded) {
          return prev.filter((x) => x.id !== tempId);
        }
        // Otherwise confirm in place: same React key, no remount, no flicker.
        return prev.map((x) =>
          x.id === tempId
            ? {
                ...x,
                real_id: row.id,
                created_at: row.created_at,
                pending: false,
              }
            : x
        );
      });
    },
    [text, conversation.id, user.id, supabase]
  );

  const retry = (failed: ChatMessage) => {
    setMessages((prev) => prev.filter((m) => m.id !== failed.id));
    void send(failed.content);
  };

  const onKeyDown = (e: React.KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === "Enter" && !e.shiftKey) {
      e.preventDefault();
      void send();
    }
  };

  const onChange = (e: React.ChangeEvent<HTMLTextAreaElement>) => {
    setText(e.target.value);
    const el = e.target;
    el.style.height = "auto";
    el.style.height = `${Math.min(el.scrollHeight, 160)}px`;
    // Throttled typing broadcast.
    const now = Date.now();
    if (channelRef.current && now - typingSentAt.current > TYPING_INTERVAL_MS) {
      typingSentAt.current = now;
      void channelRef.current.send({
        type: "broadcast",
        event: "typing",
        payload: { user_id: user.id },
      });
    }
  };

  const dividerLabel = (prev: ChatMessage | undefined, cur: ChatMessage) => {
    const cd = new Date(cur.created_at);
    if (!prev)
      return `${dayLabel(cur.created_at)} ${timeShort(cur.created_at)}`;
    const pd = new Date(prev.created_at);
    const sameDay = startOfLocal(pd) === startOfLocal(cd);
    if (!sameDay)
      return `${dayLabel(cur.created_at)} ${timeShort(cur.created_at)}`;
    if (cd.getTime() - pd.getTime() > THIRTY_MIN)
      return timeShort(cur.created_at);
    return null;
  };

  const other = conversation.other;

  return (
    <div className="relative h-full w-full animate-[jatext-fade-in_0.25s_ease-out] md:animate-[jatext-slide-in-right_0.3s_cubic-bezier(0.22,1,0.36,1)]">
      {/* Centered floating contact pill (iMessage style) */}
      <header className="absolute inset-x-0 top-[max(1.5rem,env(safe-area-inset-top))] z-20 px-3">
        <div className="relative mx-auto flex max-w-2xl justify-center">
          <button
            onClick={onBack}
            title="Back"
            className={`${sideBtn} absolute left-0 top-0.5 md:hidden`}
          >
            <ArrowLeft size={19} />
          </button>
          <button
            title="Video calls coming soon"
            className={`${sideBtn} absolute right-0 top-0.5`}
          >
            <Video size={18} />
          </button>

          <div className="flex animate-[jatext-slide-up_0.3s_ease-out] flex-col items-center">
            <button
              onClick={() => setShowProfile(true)}
              title="View profile"
              className="transition-transform duration-150 hover:scale-105 active:scale-95"
            >
              <Avatar
                src={other.avatar_url}
                name={nameOf(other)}
                size={44}
                className="ring-[3px] ring-white/80 dark:ring-white/15"
              />
            </button>
            <button
              onClick={() => setShowProfile(true)}
              title="View profile"
              className="z-10 -mt-2.5 flex items-center gap-1 rounded-full border border-black/5 bg-white/85 px-3 py-1 shadow-[0_4px_16px_rgba(0,0,0,0.10)] backdrop-blur-xl transition-transform duration-150 hover:scale-[1.03] active:scale-95 dark:border-white/10 dark:bg-[#1c1f24]/95"
            >
              <span
                title={handle(other)}
                className="max-w-[180px] truncate text-[13px] font-semibold"
              >
                {nameOf(other)}
              </span>
              <ChevronRight
                size={13}
                className="shrink-0 text-black/35 dark:text-white/35"
              />
            </button>
          </div>
        </div>
      </header>

      <div
        ref={scrollRef}
        className="absolute inset-0 transform-gpu overscroll-contain overflow-y-auto px-4 pb-[max(7rem,env(safe-area-inset-bottom))] pt-[max(8rem,env(safe-area-inset-top))] md:px-8"
      >
        {loaded && messages.length === 0 && (
          <div className="flex h-full animate-[jatext-fade-in_0.3s_ease-out] items-center justify-center">
            <div className="text-center">
              <div className="text-[15px] font-medium text-black/50 dark:text-white/50">
                No messages yet
              </div>
              <div className="mt-1 text-[13px] text-black/35 dark:text-white/35">
                Say hello to {nameOf(other)}.
              </div>
            </div>
          </div>
        )}
        {!loaded && (
          <div className="flex h-full items-center justify-center text-[13px] text-black/30 dark:text-white/30">
            Loading...
          </div>
        )}

        {messages.map((m, i) => {
          const prev = messages[i - 1];
          const next = messages[i + 1];
          const mine = m.sender_id === user.id;
          const cd = new Date(m.created_at);

          const prevGap = prev
            ? cd.getTime() - new Date(prev.created_at).getTime() > THIRTY_MIN ||
              startOfLocal(new Date(prev.created_at)) !== startOfLocal(cd)
            : true;
          const nextGap = next
            ? new Date(next.created_at).getTime() - cd.getTime() > THIRTY_MIN ||
              startOfLocal(new Date(next.created_at)) !== startOfLocal(cd)
            : true;

          const startGroup = !prev || prev.sender_id !== m.sender_id || prevGap;
          const endGroup = !next || next.sender_id !== m.sender_id || nextGap;
          const label = dividerLabel(prev, m);

          return (
            <div
              key={m.id}
              className="animate-[jatext-pop-in_0.22s_ease-out]"
            >
              {label && (
                <div className="py-3 text-center text-[11px] font-medium text-black/40 dark:text-white/40">
                  {label}
                </div>
              )}
              <div
                className={`flex ${mine ? "justify-end" : "justify-start"} ${
                  startGroup ? "mt-1" : "mt-0.5"
                }`}
              >
                <div className="max-w-[75%] md:max-w-[65%]">
                  <div
                    onClick={mine && m.failed ? () => retry(m) : undefined}
                    className={`whitespace-pre-wrap break-words rounded-2xl px-3.5 py-2 text-[15px] leading-snug ${
                      mine
                        ? `bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-white shadow-[0_2px_10px_rgba(0,122,255,0.30)] ${endGroup ? "rounded-br-sm" : ""}`
                        : `border border-black/5 bg-white/85 text-[#1D1D1F] shadow-[0_2px_10px_rgba(0,0,0,0.05)] backdrop-blur-md dark:border-white/10 dark:bg-white/10 dark:text-white ${endGroup ? "rounded-bl-sm" : ""}`
                    } ${m.pending && !m.failed ? "opacity-70" : ""} ${
                      m.failed ? "cursor-pointer ring-1 ring-red-400" : ""
                    }`}
                  >
                    {m.content}
                  </div>
                  {m.failed && (
                    <div className="mt-0.5 text-right text-[11px] font-medium text-red-500">
                      Not delivered. Tap to retry.
                    </div>
                  )}
                </div>
              </div>
            </div>
          );
        })}

        {/* Typing indicator */}
        {otherTyping && loaded && (
          <div className="mt-1 flex animate-[jatext-pop-in_0.2s_ease-out] justify-start">
            <div className="flex items-center gap-1 rounded-2xl rounded-bl-sm border border-black/5 bg-white/85 px-4 py-3 shadow-[0_2px_10px_rgba(0,0,0,0.05)] backdrop-blur-md dark:border-white/10 dark:bg-white/10">
              {[0, 1, 2].map((i) => (
                <span
                  key={i}
                  style={{ animationDelay: `${i * 0.18}s` }}
                  className="h-2 w-2 animate-[jatext-typing_1.2s_ease-in-out_infinite] rounded-full bg-black/45 dark:bg-white/55"
                />
              ))}
            </div>
          </div>
        )}
      </div>

      {/* Centered liquid glass input pill (iMessage style) */}
      <form
        onSubmit={(e) => {
          e.preventDefault();
          void send();
        }}
        className="absolute inset-x-0 bottom-[max(1rem,env(safe-area-inset-bottom))] z-20 flex justify-center px-3"
      >
        <div className="flex w-full max-w-xl transform-gpu items-end gap-2 rounded-full border border-white/60 bg-white/75 py-2 pl-2 pr-2 shadow-[inset_0_1px_0_rgba(255,255,255,0.9),0_8px_32px_rgba(0,0,0,0.06)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#1a1d22]/85 dark:shadow-[inset_0_1px_0_rgba(255,255,255,0.06),0_8px_32px_rgba(0,0,0,0.5)]">
          <button
            type="button"
            onClick={() => setShowPeople(true)}
            title="Add friends"
            className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-black/5 text-black/55 transition-transform duration-150 hover:scale-105 active:scale-90 dark:bg-white/10 dark:text-white/60"
          >
            <PlusIcon />
          </button>
          <textarea
            ref={taRef}
            rows={1}
            value={text}
            onChange={onChange}
            onKeyDown={onKeyDown}
            placeholder="Message"
            className="max-h-40 flex-1 resize-none bg-transparent px-1 py-1.5 text-[16px] text-[#1D1D1F] outline-none placeholder:text-black/30 dark:text-white dark:placeholder:text-white/30"
          />
          {text.trim().length > 0 ? (
            <button
              type="submit"
              title="Send"
              className="flex h-9 w-9 shrink-0 animate-[jatext-pop-in_0.15s_ease-out] items-center justify-center rounded-full bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-white shadow-[0_2px_10px_rgba(0,122,255,0.35)]"
            >
              <ArrowUp size={18} />
            </button>
          ) : (
            <button
              type="button"
              onClick={() => taRef.current?.focus()}
              title="Voice messages coming soon"
              className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full text-black/45 transition-colors hover:bg-black/5 dark:text-white/45 dark:hover:bg-white/10"
            >
              <AudioLines size={19} />
            </button>
          )}
        </div>
      </form>

      {showPeople && (
        <PeopleModal
          myId={user.id}
          onClose={() => setShowPeople(false)}
          onOpenChat={onOpenChat}
        />
      )}

      {showProfile && (
        <ProfileModal
          profile={other}
          canMessage={false}
          onClose={() => setShowProfile(false)}
        />
      )}
    </div>
  );
}

function PlusIcon() {
  return (
    <svg
      width="18"
      height="18"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      aria-hidden="true"
    >
      <path d="M12 5v14M5 12h14" />
    </svg>
  );
}
