"use client";

import { useEffect, useMemo, useState } from "react";
import { Megaphone, Trash2 } from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import GlassModal from "@/components/GlassModal";
import { dayLabel, timeShort } from "@/utils/format";

interface InboxItem {
  key: string;
  kind: "notice" | "announcement";
  id: string;
  title: string;
  body: string;
  created_at: string;
}

/**
 * Settings > Inbox. Notices are personal and deleted outright. Announcements go to
 * everyone; deleting one only hides it for me (a dismissal row).
 */
export default function InboxModal({
  userId,
  onClose,
}: {
  userId: string;
  onClose: () => void;
}) {
  const supabase = useMemo(() => createClient(), []);
  const [items, setItems] = useState<InboxItem[] | null>(null);

  useEffect(() => {
    let cancelled = false;
    const load = async () => {
      const [notes, anns, dismissed] = await Promise.all([
        supabase
          .from("notifications")
          .select("id, title, body, created_at")
          .order("created_at", { ascending: false })
          .limit(200),
        supabase
          .from("announcements")
          .select("id, title, body, created_at")
          .order("created_at", { ascending: false })
          .limit(100),
        supabase.from("announcement_dismissals").select("announcement_id"),
      ]);
      const hidden = new Set(
        (dismissed.data ?? []).map((r) => r.announcement_id as string)
      );
      const merged: InboxItem[] = [
        ...(notes.data ?? []).map((n) => ({
          key: `n-${n.id}`,
          kind: "notice" as const,
          id: n.id as string,
          title: n.title as string,
          body: (n.body as string) ?? "",
          created_at: n.created_at as string,
        })),
        ...(anns.data ?? [])
          .filter((a) => !hidden.has(a.id as string))
          .map((a) => ({
            key: `a-${a.id}`,
            kind: "announcement" as const,
            id: a.id as string,
            title: a.title as string,
            body: (a.body as string) ?? "",
            created_at: a.created_at as string,
          })),
      ].sort((a, b) => b.created_at.localeCompare(a.created_at));
      if (!cancelled) setItems(merged);
    };
    void load();
    return () => {
      cancelled = true;
    };
  }, [supabase]);

  const remove = async (item: InboxItem) => {
    setItems((prev) => (prev ? prev.filter((x) => x.key !== item.key) : prev));
    if (item.kind === "notice") {
      const { error } = await supabase.from("notifications").delete().eq("id", item.id);
      if (error) console.error("Delete notice failed:", error.message);
    } else {
      const { error } = await supabase
        .from("announcement_dismissals")
        .insert({ user_id: userId, announcement_id: item.id });
      if (error) console.error("Hide announcement failed:", error.message);
    }
  };

  return (
    <GlassModal title="Inbox" onClose={onClose} width={400}>
      <div className="max-h-[70vh] overflow-y-auto overscroll-contain px-4 pb-4">
        {items === null && (
          <div className="py-10 text-center text-[13px] text-black/40 dark:text-white/40">
            Loading...
          </div>
        )}
        {items !== null && items.length === 0 && (
          <div className="py-10 text-center text-[13px] text-black/40 dark:text-white/40">
            Nothing here yet.
          </div>
        )}
        <div className="flex flex-col gap-2">
          {items?.map((it) => (
            <div
              key={it.key}
              className="flex items-start gap-3 rounded-2xl border border-black/5 bg-white/70 px-3.5 py-3 shadow-[0_2px_10px_rgba(0,0,0,0.04)] dark:border-white/10 dark:bg-white/5"
            >
              <div className="min-w-0 flex-1">
                {it.kind === "announcement" && (
                  <div className="mb-1 flex items-center gap-1 text-[11px] font-semibold uppercase tracking-wide text-[#007AFF]">
                    <Megaphone size={11} />
                    Announcement
                  </div>
                )}
                <div className="text-[14px] font-medium text-[#1D1D1F] dark:text-white">
                  {it.title}
                </div>
                {it.body && (
                  <div className="mt-1 whitespace-pre-wrap break-words text-[13px] text-black/65 dark:text-white/65">
                    {it.body}
                  </div>
                )}
                <div className="mt-1.5 text-[11px] text-black/40 dark:text-white/40">
                  {dayLabel(it.created_at)} {timeShort(it.created_at)}
                </div>
              </div>
              <button
                type="button"
                onClick={() => void remove(it)}
                title="Delete"
                className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-black/5 text-black/55 transition-transform hover:scale-105 active:scale-90 dark:bg-white/10 dark:text-white/60"
              >
                <Trash2 size={14} />
              </button>
            </div>
          ))}
        </div>
      </div>
    </GlassModal>
  );
}
