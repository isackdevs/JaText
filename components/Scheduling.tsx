"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { BarChart3, CalendarClock, Clock, Paperclip, Plus, X } from "lucide-react";
import GlassModal from "@/components/GlassModal";
import { createClient } from "@/utils/supabase/client";

const MAX_CHARS = 4000;
const MIN_LEAD_MS = 60 * 1000;
const MAX_LEAD_MS = 365 * 24 * 60 * 60 * 1000;
const EXIT_MS = 160;

/** A local date-time in the format datetime-local inputs use. */
function localInputValue(d: Date) {
  const p = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}`;
}

function formatSendTime(iso: string) {
  return new Date(iso).toLocaleString([], {
    month: "short",
    day: "numeric",
    hour: "numeric",
    minute: "2-digit",
  });
}

/* ---------------------------------------------------------------- modal -- */

/** "Schedule messages": type, pick a future time, then Send. */
export function ScheduleModal({
  conversationId,
  onClose,
  onScheduled,
}: {
  conversationId: string;
  onClose: () => void;
  onScheduled: () => void;
}) {
  const supabase = useMemo(() => createClient(), []);
  const [text, setText] = useState("");
  const [when, setWhen] = useState(() => localInputValue(new Date(Date.now() + 10 * 60 * 1000)));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  // Bounds are computed once when the popup opens.
  const [minWhen] = useState(() => localInputValue(new Date(Date.now() + MIN_LEAD_MS)));
  const [maxWhen] = useState(() => localInputValue(new Date(Date.now() + MAX_LEAD_MS)));

  const sendAt = new Date(when);
  const lead = sendAt.getTime() - Date.now();
  const validTime = when !== "" && !Number.isNaN(sendAt.getTime()) && lead >= MIN_LEAD_MS && lead <= MAX_LEAD_MS;
  const trimmed = text.trim();
  const canSend = trimmed.length > 0 && trimmed.length <= MAX_CHARS && validTime && !busy;

  return (
    <GlassModal title="Schedule messages" onClose={onClose} width={420}>
      {(close) => (
        <form
          className="flex flex-col gap-3 px-5 pb-5 pt-2"
          onSubmit={async (e) => {
            e.preventDefault();
            if (!canSend) return;
            setBusy(true);
            setError(null);
            const { error: err } = await supabase.rpc("schedule_message", {
              p_conv: conversationId,
              p_content: trimmed,
              p_send_at: sendAt.toISOString(),
            });
            setBusy(false);
            if (err) {
              setError(err.message);
              return;
            }
            onScheduled();
            close();
          }}
        >
          <textarea
            autoFocus
            rows={3}
            maxLength={MAX_CHARS}
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder="Type your message"
            className="max-h-40 min-h-[84px] w-full resize-none rounded-2xl border border-black/10 bg-white/70 px-4 py-3 text-[15px] text-[#1D1D1F] outline-none placeholder:text-black/35 focus:border-[#007AFF] dark:border-white/10 dark:bg-white/5 dark:text-white dark:placeholder:text-white/35"
          />
          <label className="flex flex-col gap-1.5">
            <span className="text-[13px] font-medium text-black/60 dark:text-white/60">Send at</span>
            <input
              type="datetime-local"
              value={when}
              min={minWhen}
              max={maxWhen}
              onChange={(e) => setWhen(e.target.value)}
              className="w-full rounded-2xl border border-black/10 bg-white/70 px-4 py-2.5 text-[15px] text-[#1D1D1F] outline-none focus:border-[#007AFF] dark:border-white/10 dark:bg-white/5 dark:text-white dark:[color-scheme:dark]"
            />
          </label>
          <p className="text-[12px] text-black/50 dark:text-white/50">
            {validTime
              ? `Sends ${formatSendTime(sendAt.toISOString())}, even if JaText is closed.`
              : "Pick a time at least a minute from now, within a year."}
          </p>
          {error && <p className="text-[13px] text-[#FF453A]">{error}</p>}
          <button
            type="submit"
            disabled={!canSend}
            className="mt-1 h-11 w-full rounded-full bg-black text-[15px] font-semibold text-white transition-all duration-200 hover:opacity-90 active:scale-[0.98] disabled:opacity-35 dark:bg-white dark:text-black"
          >
            {busy ? "Scheduling…" : "Send"}
          </button>
        </form>
      )}
    </GlassModal>
  );
}

/* --------------------------------------------------------- scheduled row -- */

type Scheduled = { id: string; content: string; send_at: string };

/** "Scheduled message" rows for this chat, with the send time and a cancel button. */
export function ScheduledList({
  conversationId,
  meId,
  refreshKey,
}: {
  conversationId: string;
  meId: string;
  refreshKey: number;
}) {
  const supabase = useMemo(() => createClient(), []);
  const [items, setItems] = useState<Scheduled[]>([]);
  const [leaving, setLeaving] = useState<Set<string>>(new Set());

  const load = useCallback(async () => {
    const { data } = await supabase
      .from("scheduled_messages")
      .select("id, content, send_at")
      .eq("conversation_id", conversationId)
      .eq("sender_id", meId)
      .eq("status", "pending")
      .order("send_at", { ascending: true });
    setItems((data ?? []) as Scheduled[]);
  }, [supabase, conversationId, meId]);

  useEffect(() => {
    void load();
  }, [load, refreshKey]);

  // Re-check while rows are waiting, so a row disappears once it has been sent.
  useEffect(() => {
    if (items.length === 0) return;
    const t = window.setInterval(() => void load(), 20000);
    return () => window.clearInterval(t);
  }, [items.length, load]);

  const cancel = async (id: string) => {
    setLeaving((s) => new Set(s).add(id));
    const { error } = await supabase.rpc("cancel_scheduled_message", { p_id: id });
    window.setTimeout(() => {
      setItems((list) => list.filter((m) => m.id !== id));
      setLeaving((s) => {
        const next = new Set(s);
        next.delete(id);
        return next;
      });
    }, EXIT_MS);
    if (error) void load();
  };

  if (items.length === 0) return null;

  return (
    <div className="flex w-full max-w-xl flex-col gap-2">
      {items.map((m) => {
        const out = leaving.has(m.id);
        return (
          <div
            key={m.id}
            className={`flex items-center gap-3 rounded-2xl border border-white/60 bg-white/85 px-3 py-2 shadow-[0_8px_32px_rgba(0,0,0,0.06)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#1a1d22]/90 ${
              out ? "animate-[jatext-fade-out_0.16s_ease-in_forwards]" : "animate-[jatext-pop-in_0.2s_ease-out]"
            }`}
          >
            <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-[#007AFF]/12 text-[#007AFF]">
              <Clock size={17} />
            </span>
            <div className="min-w-0 flex-1">
              <div className="text-[12px] font-semibold text-[#007AFF]">Scheduled message</div>
              <div className="truncate text-[14px] text-[#1D1D1F] dark:text-white">{m.content}</div>
              <div className="text-[12px] text-black/50 dark:text-white/50">Sends {formatSendTime(m.send_at)}</div>
            </div>
            <button
              type="button"
              onClick={() => void cancel(m.id)}
              title="Cancel scheduled message"
              className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-black/5 text-black/55 transition-transform duration-150 active:scale-90 dark:bg-white/10 dark:text-white/60"
            >
              <X size={14} />
            </button>
          </div>
        );
      })}
    </div>
  );
}

/* ------------------------------------------------------------- + popup -- */

export type PlusChoice = "attachments" | "poll" | "schedule";

const OPTIONS: { id: PlusChoice; label: string; icon: typeof Paperclip }[] = [
  { id: "attachments", label: "Attachments", icon: Paperclip },
  { id: "poll", label: "Poll", icon: BarChart3 },
  { id: "schedule", label: "Schedule Message", icon: CalendarClock },
];

/**
 * The + button beside the composer. Opens an animated popup above the input bar
 * with Attachments, Poll and Schedule Message. Rendered in a portal so the dim
 * backdrop is not trapped by the blurred composer.
 */
export function PlusMenu({ onPick }: { onPick: (choice: PlusChoice) => void }) {
  const [mounted, setMounted] = useState(false);
  const [leaving, setLeaving] = useState(false);
  const [anchor, setAnchor] = useState<{ left: number; bottom: number } | null>(null);
  const btnRef = useRef<HTMLButtonElement>(null);
  const timer = useRef<number | null>(null);

  const close = useCallback(() => {
    if (!mounted || leaving) return;
    setLeaving(true);
    timer.current = window.setTimeout(() => {
      setMounted(false);
      setLeaving(false);
    }, EXIT_MS);
  }, [mounted, leaving]);

  const open = () => {
    if (timer.current) window.clearTimeout(timer.current);
    const r = btnRef.current?.getBoundingClientRect();
    if (r) setAnchor({ left: r.left, bottom: window.innerHeight - r.top + 12 });
    setLeaving(false);
    setMounted(true);
  };

  const toggle = () => (mounted && !leaving ? close() : open());

  useEffect(() => {
    if (!mounted) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") close();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [mounted, close]);

  useEffect(() => () => {
    if (timer.current) window.clearTimeout(timer.current);
  }, []);

  const pick = (choice: PlusChoice) => {
    onPick(choice);
    close();
  };

  return (
    <>
      <button
        ref={btnRef}
        type="button"
        onClick={toggle}
        title="More"
        aria-expanded={mounted && !leaving}
        className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-black/5 text-black/55 transition-transform duration-150 hover:scale-105 active:scale-90 dark:bg-white/10 dark:text-white/60"
      >
        <Plus
          size={18}
          className={`transition-transform duration-200 ${mounted && !leaving ? "rotate-45" : "rotate-0"}`}
        />
      </button>
      {mounted && anchor &&
        createPortal(
          <div className="fixed inset-0 z-[60]">
            <div
              onClick={close}
              className={`absolute inset-0 bg-black/25 dark:bg-black/55 ${
                leaving ? "animate-[jatext-fade-out_0.16s_ease-in_forwards]" : "animate-[jatext-fade-in_0.15s_ease-out]"
              }`}
            />
            <div
              role="menu"
              style={{ left: anchor.left, bottom: anchor.bottom }}
              className={`absolute w-64 origin-bottom-left overflow-hidden rounded-3xl border border-white/70 bg-[#DCDDE2]/95 py-2 shadow-[0_20px_60px_rgba(0,0,0,0.2)] backdrop-blur-2xl dark:border-white/15 dark:bg-[#3A3D45]/95 ${
                leaving ? "animate-[jatext-modal-out_0.16s_ease-in_forwards]" : "animate-[jatext-modal-in_0.22s_cubic-bezier(0.22,1,0.36,1)]"
              }`}
            >
              {OPTIONS.map((o, i) => {
                const Icon = o.icon;
                return (
                  <button
                    key={o.id}
                    type="button"
                    role="menuitem"
                    onClick={() => pick(o.id)}
                    style={{ animationDelay: `${i * 45}ms` }}
                    className="flex w-full animate-[jatext-pop-in_0.22s_ease-out_both] items-center gap-3 px-4 py-3 text-left text-[15px] font-medium text-[#1D1D1F] transition-colors duration-150 hover:bg-black/5 dark:text-white dark:hover:bg-white/10"
                  >
                    <span className="flex h-8 w-8 items-center justify-center rounded-full bg-black/5 dark:bg-white/10">
                      <Icon size={16} />
                    </span>
                    {o.label}
                  </button>
                );
              })}
            </div>
          </div>,
          document.body
        )}
    </>
  );
}
