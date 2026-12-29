"use client";

import { useEffect, useMemo, useState } from "react";
import { ChevronDown, Trash2 } from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import GlassModal from "@/components/GlassModal";
import Expandable from "@/components/Expandable";
import Avatar from "@/components/Avatar";
import { dayLabel, timeShort } from "@/utils/format";
import { markInboxRead, notifyInboxChanged } from "@/utils/inbox";

interface Owner {
  full_name: string | null;
  username: string | null;
  avatar_url: string | null;
}

interface InboxItem {
  key: string;
  kind: "notice" | "announcement";
  id: string;
  title: string;
  body: string;
  created_at: string;
  owner: Owner | null;
}

function ownerName(o: Owner | null): string {
  if (!o) return "JaText";
  if (o.full_name && o.full_name.trim()) return o.full_name.trim();
  if (o.username) return `@${o.username}`;
  return "JaText";
}

/**
 * Settings > Inbox. Notices are personal and deleted outright. Announcements go to
 * everyone; deleting one only hides it for me (a dismissal row). Opening an item
 * marks it read, and the Settings icon's red glow clears once nothing is unread.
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
  // One item open at a time; tapping the open one closes it.
  const [openKey, setOpenKey] = useState<string | null>(null);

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
          .select(
            "id, title, body, created_at, owner:profiles!created_by(full_name, username, avatar_url)"
          )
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
          owner: null,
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
            owner: (a.owner as unknown as Owner | null) ?? null,
          })),
      ].sort((a, b) => b.created_at.localeCompare(a.created_at));
      if (!cancelled) setItems(merged);
    };
    void load();
    return () => {
      cancelled = true;
    };
  }, [supabase]);

  const toggle = (item: InboxItem) => {
    const opening = openKey !== item.key;
    setOpenKey(opening ? item.key : null);
    if (opening) void markInboxRead(item.kind === "notice" ? "notice" : "announcement", item.id);
  };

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
    notifyInboxChanged();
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
          {items?.map((it) => {
            const expanded = openKey === it.key;
            const isAnnouncement = it.kind === "announcement";
            return (
              <div
                key={it.key}
                className="overflow-hidden rounded-2xl border border-black/5 bg-white/70 shadow-[0_2px_10px_rgba(0,0,0,0.04)] dark:border-white/10 dark:bg-white/5"
              >
                <button
                  type="button"
                  onClick={() => toggle(it)}
                  aria-expanded={expanded}
                  className="flex w-full items-center gap-3 px-3.5 py-3 text-left transition-colors duration-150 active:bg-black/5 dark:active:bg-white/10"
                >
                  {isAnnouncement && (
                    <Avatar
                      src={it.owner?.avatar_url}
                      name={ownerName(it.owner)}
                      size={34}
                    />
                  )}
                  <div className="min-w-0 flex-1">
                    {isAnnouncement && (
                      <div className="mb-0.5 flex items-center gap-1.5">
                        <span className="truncate text-[12px] font-semibold text-[#1D1D1F] dark:text-white">
                          {ownerName(it.owner)}
                        </span>
                        <span className="shrink-0 rounded-full bg-[#007AFF]/15 px-1.5 py-px text-[9px] font-bold tracking-wider text-[#007AFF]">
                          OWNER
                        </span>
                      </div>
                    )}
                    <div className="truncate text-[14px] font-medium text-[#1D1D1F] dark:text-white">
                      {it.title}
                    </div>
                    <div className="mt-0.5 text-[11px] text-black/40 dark:text-white/40">
                      {dayLabel(it.created_at)} {timeShort(it.created_at)}
                    </div>
                  </div>
                  <ChevronDown
                    size={16}
                    className={`shrink-0 text-black/40 transition-transform duration-200 dark:text-white/40 ${
                      expanded ? "rotate-180" : ""
                    }`}
                  />
                </button>
                <Expandable open={expanded}>
                  <div className="px-3.5 pb-3.5">
                    <div className="whitespace-pre-wrap break-words text-[13px] text-black/65 dark:text-white/65">
                      {it.body || "No details."}
                    </div>
                    <div className="mt-2.5 flex justify-end">
                      <button
                        type="button"
                        onClick={() => void remove(it)}
                        className="flex items-center gap-1.5 rounded-full bg-black/5 px-3 py-1.5 text-[12px] text-black/50 transition-colors hover:bg-black/10 dark:bg-white/10 dark:text-white/50 dark:hover:bg-white/15"
                      >
                        <Trash2 size={12} />
                        Delete
                      </button>
                    </div>
                  </div>
                </Expandable>
              </div>
            );
          })}
        </div>
      </div>
    </GlassModal>
  );
}
