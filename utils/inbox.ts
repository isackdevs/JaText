"use client";

import { useEffect, useMemo, useState } from "react";
import { createClient } from "@/utils/supabase/client";

/** Fired after any inbox change so every mounted badge re-counts at once. */
export const INBOX_CHANGED = "jatext:inbox-changed";

export function notifyInboxChanged() {
  window.dispatchEvent(new Event(INBOX_CHANGED));
}

/**
 * Number of unread inbox items (unread notices plus announcements I have not read
 * or deleted). Re-counts on realtime inserts and on local changes.
 */
export function useInboxUnread(userId: string): number {
  const supabase = useMemo(() => createClient(), []);
  const [count, setCount] = useState(0);

  useEffect(() => {
    let cancelled = false;
    const refresh = async () => {
      const { data, error } = await supabase.rpc("inbox_unread_count");
      if (cancelled) return;
      if (error) {
        console.error("Inbox count failed:", error.message);
        return;
      }
      setCount(typeof data === "number" ? data : 0);
    };

    void refresh();
    const channel = supabase
      .channel(`inbox-badge-${userId}`)
      .on("postgres_changes", { event: "INSERT", schema: "public", table: "notifications" }, () => {
        void refresh();
      })
      .on("postgres_changes", { event: "INSERT", schema: "public", table: "announcements" }, () => {
        void refresh();
      })
      .subscribe();

    window.addEventListener(INBOX_CHANGED, refresh);
    return () => {
      cancelled = true;
      window.removeEventListener(INBOX_CHANGED, refresh);
      void supabase.removeChannel(channel);
    };
  }, [supabase, userId]);

  return count;
}

/** Marks one inbox item read. Opening an item calls this. */
export async function markInboxRead(kind: "notice" | "announcement", id: string) {
  const supabase = createClient();
  const { error } = await supabase.rpc("mark_inbox_read", { p_kind: kind, p_id: id });
  if (error) {
    console.error("Mark read failed:", error.message);
    return;
  }
  notifyInboxChanged();
}
