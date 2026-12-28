"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { ArrowLeft, ArrowUp } from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import Avatar from "@/components/Avatar";
import {
  dayLabel,
  handle,
  startOfLocal,
  timeShort,
} from "@/utils/format";
import type { ChatMessage, Conversation, UserInfo } from "@/types";

const THIRTY_MIN = 30 * 60 * 1000;

export default function ChatWindow({
  user,
  conversation,
  onBack,
}: {
  user: UserInfo;
  conversation: Conversation;
  onBack: () => void;
}) {
  const supabase = useMemo(() => createClient(), []);
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [text, setText] = useState("");
  const scrollRef = useRef<HTMLDivElement>(null);
  const taRef = useRef<HTMLTextAreaElement>(null);

  // Load history once per conversation, then stream new messages live.
  useEffect(() => {
    let cancelled = false;
    setLoaded(false);
    setMessages([]);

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
            // Reconcile: drop the optimistic copy that matches this row.
            const cleaned = prev.filter(
              (p) =>
                !(
                  p.pending &&
                  p.sender_id === m.sender_id &&
                  p.content === m.content
                )
            );
            if (cleaned.some((x) => x.id === m.id)) return cleaned;
            // If the fallback already confirmed it, do not duplicate.
            const recentDup = cleaned.some(
              (x) =>
                x.sender_id === m.sender_id &&
                x.content === m.content &&
                Math.abs(
                  new Date(x.created_at).getTime() -
                    new Date(m.created_at).getTime()
                ) < 5000
            );
            return recentDup ? cleaned : [...cleaned, m];
          });
        }
      )
      .subscribe();

    return () => {
      cancelled = true;
      supabase.removeChannel(channel);
    };
  }, [supabase, conversation.id]);

  useEffect(() => {
    const el = scrollRef.current;
    if (el) el.scrollTop = el.scrollHeight;
  }, [messages, loaded]);

  const send = useCallback(
    async (contentOverride?: string, replaceId?: string) => {
      const content = (contentOverride ?? text).trim();
      if (!content) return;
      if (!contentOverride) {
        setText("");
        if (taRef.current) taRef.current.style.height = "auto";
      }

      const temp: ChatMessage = {
        id: replaceId ?? crypto.randomUUID(),
        sender_id: user.id,
        content,
        created_at: new Date().toISOString(),
        pending: true,
      };
      if (replaceId) {
        setMessages((prev) =>
          prev.map((m) => (m.id === replaceId ? { ...m, pending: true, failed: false } : m))
        );
      } else {
        setMessages((prev) => [...prev, temp]);
      }

      const { error } = await supabase.from("messages").insert({
        conversation_id: conversation.id,
        sender_id: user.id,
        content,
      });

      if (error) {
        // Keep the bubble visible and mark it failed instead of silently
        // dropping the user's text.
        console.error("Send failed:", error.message);
        setMessages((prev) =>
          prev.map((m) =>
            m.id === temp.id ? { ...m, pending: false, failed: true } : m
          )
        );
        return;
      }

      // The realtime echo normally replaces the optimistic copy. If realtime
      // is slow or unavailable, confirm the message after a short delay so it
      // never looks stuck.
      window.setTimeout(() => {
        setMessages((prev) =>
          prev.map((m) =>
            m.id === temp.id && m.pending ? { ...m, pending: false } : m
          )
        );
      }, 2500);
    },
    [text, conversation.id, user.id, supabase]
  );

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
    <div className="relative h-full w-full">
      <header className="absolute inset-x-3 top-3 z-20 flex h-14 items-center gap-3 rounded-2xl border border-white/80 bg-white/65 px-3 shadow-[inset_0_1px_0_rgba(255,255,255,0.9),0_8px_32px_rgba(0,0,0,0.06)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#101216]/75">
        <button
          onClick={onBack}
          title="Back"
          className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full text-[#007AFF] transition-colors hover:bg-black/5 dark:hover:bg-white/10 md:hidden"
        >
          <ArrowLeft size={20} />
        </button>
        <Avatar src={other.avatar_url} name={displayNameSafe(other)} size={36} />
        <div className="min-w-0">
          <div className="truncate text-[15px] font-semibold">
            {displayNameSafe(other)}
          </div>
          <div className="truncate text-[12px] text-black/40 dark:text-white/40">
            {handle(other)}
          </div>
        </div>
      </header>

      <div
        ref={scrollRef}
        className="absolute inset-0 overflow-y-auto px-4 pb-28 pt-20 md:px-8"
      >
        {loaded && messages.length === 0 && (
          <div className="flex h-full items-center justify-center">
            <div className="text-center">
              <div className="text-[15px] font-medium text-black/50 dark:text-white/50">
                No messages yet
              </div>
              <div className="mt-1 text-[13px] text-black/35 dark:text-white/35">
                Say hello to {displayNameSafe(other)}.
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
            <div key={m.id}>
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
                    onClick={
                      mine && m.failed
                        ? () => void send(m.content, m.id)
                        : undefined
                    }
                    className={`whitespace-pre-wrap break-words rounded-2xl px-3.5 py-2 text-[15px] leading-snug ${
                      mine
                        ? `bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-white shadow-[0_2px_10px_rgba(0,122,255,0.30)] ${endGroup ? "rounded-br-sm" : ""}`
                        : `border border-black/5 bg-white/85 text-[#1D1D1F] shadow-[0_2px_10px_rgba(0,0,0,0.05)] backdrop-blur-md dark:border-white/10 dark:bg-white/10 dark:text-white ${endGroup ? "rounded-bl-sm" : ""}`
                    } ${m.pending && !m.failed ? "opacity-70" : ""} ${
                      m.failed
                        ? "ring-1 ring-red-400 cursor-pointer"
                        : ""
                    }`}
                  >
                    {m.content}
                  </div>
                  {m.failed && (
                    <div
                      className={`mt-0.5 text-right text-[11px] font-medium text-red-500 ${mine ? "text-right" : ""}`}
                    >
                      Not delivered. Tap to retry.
                    </div>
                  )}
                </div>
              </div>
            </div>
          );
        })}
      </div>

      <form
        onSubmit={(e) => {
          e.preventDefault();
          void send();
        }}
        className="absolute inset-x-3 bottom-4 z-20 flex items-end gap-2 rounded-full border border-white/80 bg-white/75 px-3 py-2 shadow-[inset_0_1px_0_rgba(255,255,255,0.9),0_8px_32px_rgba(0,0,0,0.06)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#1a1d22]/85"
      >
        <textarea
          ref={taRef}
          rows={1}
          value={text}
          onChange={onChange}
          onKeyDown={onKeyDown}
          placeholder="Message"
          className="max-h-40 flex-1 resize-none bg-transparent px-1 py-1.5 text-[15px] text-[#1D1D1F] outline-none placeholder:text-black/30 dark:text-white dark:placeholder:text-white/30"
        />
        {text.trim().length > 0 && (
          <button
            type="submit"
            title="Send"
            className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-white shadow-[0_2px_10px_rgba(0,122,255,0.35)]"
          >
            <ArrowUp size={18} />
          </button>
        )}
      </form>
    </div>
  );
}

function displayNameSafe(p: { full_name?: string | null; email?: string | null }) {
  if (p.full_name && p.full_name.trim().length > 0) return p.full_name.trim();
  if (p.email && p.email.includes("@")) return p.email.split("@")[0];
  return "Unnamed";
}
