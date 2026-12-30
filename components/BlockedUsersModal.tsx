"use client";

import { useEffect, useMemo, useState } from "react";
import { createClient } from "@/utils/supabase/client";
import GlassModal from "@/components/GlassModal";
import Avatar from "@/components/Avatar";
import { handle } from "@/utils/format";
import { notifyBlocksChanged } from "@/utils/chatActions";

interface BlockedRow {
  id: string;
  name: string;
  username: string | null;
  email: string | null;
  avatar_url: string | null;
}

/** Settings > Blocked users. Unblocking brings their messages back in that chat. */
export default function BlockedUsersModal({ onClose }: { onClose: () => void }) {
  const supabase = useMemo(() => createClient(), []);
  const [rows, setRows] = useState<BlockedRow[] | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [err, setErr] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    const load = async () => {
      const { data, error } = await supabase
        .from("user_blocks")
        .select("blocked:profiles!blocked_id(id, full_name, email, username, avatar_url)")
        .order("created_at", { ascending: false });
      if (cancelled) return;
      if (error) {
        setErr(error.message);
        setRows([]);
        return;
      }
      type Row = { blocked: { id: string; full_name: string | null; email: string | null; username: string | null; avatar_url: string | null } | null };
      const list: BlockedRow[] = [];
      for (const r of (data ?? []) as unknown as Row[]) {
        const p = r.blocked;
        if (!p) continue;
        list.push({
          id: p.id,
          name: p.full_name?.trim() || (p.username ? `@${p.username}` : p.email?.split("@")[0]) || "Unnamed",
          username: p.username,
          email: p.email,
          avatar_url: p.avatar_url,
        });
      }
      setRows(list);
    };
    void load();
    return () => {
      cancelled = true;
    };
  }, [supabase]);

  const unblock = async (id: string) => {
    setBusyId(id);
    setErr(null);
    const { error } = await supabase.rpc("unblock_user", { p_user: id });
    setBusyId(null);
    if (error) {
      setErr(error.message);
      return;
    }
    setRows((prev) => (prev ? prev.filter((r) => r.id !== id) : prev));
    notifyBlocksChanged();
  };

  return (
    <GlassModal title="Blocked users" onClose={onClose} width={400}>
      <div className="max-h-[70vh] overflow-y-auto overscroll-contain px-4 pb-4">
        {err && <div className="mb-2 rounded-xl bg-red-500/10 px-3 py-2 text-[13px] text-red-600 dark:text-red-400">{err}</div>}
        {rows === null && (
          <div className="py-10 text-center text-[13px] text-black/40 dark:text-white/40">Loading...</div>
        )}
        {rows !== null && rows.length === 0 && (
          <div className="py-10 text-center text-[13px] text-black/40 dark:text-white/40">No blocked users.</div>
        )}
        <div className="flex flex-col gap-2">
          {rows?.map((r, i) => (
            <div
              key={r.id}
              style={{ animationDelay: `${Math.min(i, 10) * 30}ms` }}
              className="flex animate-[jatext-fade-in_0.2s_ease-out_both] items-center gap-3 rounded-2xl border border-black/5 bg-white/70 px-3.5 py-2.5 dark:border-white/10 dark:bg-white/5"
            >
              <Avatar src={r.avatar_url} name={r.name} size={40} />
              <div className="min-w-0 flex-1">
                <div className="truncate text-[14px] font-medium text-[#1D1D1F] dark:text-white">{r.name}</div>
                <div className="truncate text-[12px] text-black/45 dark:text-white/45">
                  {handle({ username: r.username, email: r.email }) || " "}
                </div>
              </div>
              <button
                type="button"
                onClick={() => void unblock(r.id)}
                disabled={busyId === r.id}
                className="h-8 shrink-0 rounded-full bg-[#007AFF]/10 px-3.5 text-[13px] font-semibold text-[#007AFF] transition-transform active:scale-95 disabled:opacity-40"
              >
                {busyId === r.id ? "..." : "Unblock"}
              </button>
            </div>
          ))}
        </div>
      </div>
    </GlassModal>
  );
}
