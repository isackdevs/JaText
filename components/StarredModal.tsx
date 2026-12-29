"use client";

import { useEffect, useMemo, useState } from "react";
import { createClient } from "@/utils/supabase/client";
import GlassModal from "@/components/GlassModal";
import Avatar from "@/components/Avatar";
import { dayLabel, timeShort } from "@/utils/format";
import { loadStarred, type StarredItem } from "@/utils/starred";
import type { Conversation } from "@/types";

function nameOf(p: { full_name?: string | null; email?: string | null }) {
  if (p.full_name && p.full_name.trim().length > 0) return p.full_name.trim();
  if (p.email && p.email.includes("@")) return p.email.split("@")[0];
  return "Unnamed";
}

export default function StarredModal({
  userId,
  me,
  conversations,
  onClose,
  onOpen,
}: {
  userId: string;
  /** My own profile, for the avatar on messages I sent. */
  me: { full_name: string | null; email: string | null; avatar_url: string | null };
  conversations: Conversation[];
  onClose: () => void;
  onOpen: (conversationId: string, messageId: string) => void;
}) {
  const supabase = useMemo(() => createClient(), []);
  const [items, setItems] = useState<StarredItem[] | null>(null);

  useEffect(() => {
    let cancelled = false;
    loadStarred(supabase, userId).then((rows) => {
      if (!cancelled) setItems(rows);
    });
    return () => {
      cancelled = true;
    };
  }, [supabase, userId]);

  return (
    <GlassModal title="Starred messages" onClose={onClose} width={380}>
      <div className="max-h-[70vh] overflow-y-auto overscroll-contain px-4 pb-4">
        {items === null && (
          <div className="py-10 text-center text-[13px] text-black/40 dark:text-white/40">
            Loading...
          </div>
        )}
        {items !== null && items.length === 0 && (
          <div className="py-10 text-center text-[13px] text-black/40 dark:text-white/40">
            No starred messages.
          </div>
        )}
        <div className="flex flex-col gap-2">
          {items?.map((it) => {
            const conv = conversations.find((c) => c.id === it.conversation_id);
            // Avatar and name of whoever sent the message.
            const sender = it.sender_id === userId ? me : conv?.other;
            const senderName = it.sender_id === userId ? "You" : sender ? nameOf(sender) : "Unknown";
            return (
              <button
                key={it.id}
                onClick={() => onOpen(it.conversation_id, it.id)}
                className="flex items-start gap-3 rounded-2xl border border-black/5 bg-white/70 px-3.5 py-2.5 text-left shadow-[0_2px_10px_rgba(0,0,0,0.04)] transition-transform duration-150 hover:scale-[1.01] active:scale-[0.98] dark:border-white/10 dark:bg-white/5"
              >
                <Avatar
                  src={sender?.avatar_url ?? null}
                  name={senderName}
                  size={36}
                />
                <div className="min-w-0 flex-1">
                  <div className="line-clamp-3 whitespace-pre-wrap break-words text-[14px] text-[#1D1D1F] dark:text-white">
                    {it.content}
                  </div>
                  <div className="mt-1.5 flex items-center justify-between gap-2 text-[11px] text-black/45 dark:text-white/45">
                    <span className="truncate">{senderName}</span>
                    <span className="shrink-0">
                      {dayLabel(it.created_at)} {timeShort(it.created_at)}
                    </span>
                  </div>
                </div>
              </button>
            );
          })}
        </div>
      </div>
    </GlassModal>
  );
}
