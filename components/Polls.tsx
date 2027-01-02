"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Plus, X } from "lucide-react";
import GlassModal from "@/components/GlassModal";
import { createClient } from "@/utils/supabase/client";

export const POLL_MIN_OPTIONS = 2;
export const POLL_MAX_OPTIONS = 10;
export const POLL_MAX_QUESTION = 200;
export const POLL_MAX_OPTION = 100;

/** Poll body on the message. ends_at is set when the poll has an end time or was ended early. */
export type PollData = { question: string; options: string[]; ends_at?: string | null };
export type PollVote = { message_id: string; user_id: string; option_index: number };

type Row = { id: number; text: string };

const DAY = 86_400_000;
/** End-time choices offered when creating a poll. */
export const POLL_END_CHOICES: { id: string; label: string; ms: number | null }[] = [
  { id: "none", label: "No end", ms: null },
  { id: "1h", label: "1 hour", ms: 3_600_000 },
  { id: "1d", label: "1 day", ms: DAY },
  { id: "7d", label: "7 days", ms: 7 * DAY },
];

/** "3d 2h left", "5h 10m left", "42m left", or "Ending now". */
export function pollTimeLeft(ms: number): string {
  const s = Math.max(0, Math.floor(ms / 1000));
  if (s >= 86_400) return `${Math.floor(s / 86_400)}d ${Math.floor((s % 86_400) / 3600)}h left`;
  if (s >= 3600) return `${Math.floor(s / 3600)}h ${Math.floor((s % 3600) / 60)}m left`;
  if (s >= 60) return `${Math.floor(s / 60)}m left`;
  return "Ending now";
}

/** The current time, refreshed while a poll has an end time so the countdown and the end update live. */
function useNow(endMs: number | null): number {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    setNow(Date.now());
    if (endMs === null) return;
    const id = window.setInterval(() => setNow(Date.now()), 15_000);
    return () => window.clearInterval(id);
  }, [endMs]);
  return now;
}

/* ----------------------------------------------------------- create popup -- */

/** Question, 2 to 10 options, and an optional end time. Rows animate in and out. */
export function PollModal({
  conversationId,
  onClose,
  onSent,
}: {
  conversationId: string;
  onClose: () => void;
  onSent: () => void;
}) {
  const supabase = useMemo(() => createClient(), []);
  const nextId = useRef(3);
  const [question, setQuestion] = useState("");
  const [rows, setRows] = useState<Row[]>([
    { id: 1, text: "" },
    { id: 2, text: "" },
  ]);
  const [endId, setEndId] = useState("none");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const cleaned = rows.map((r) => r.text.trim()).filter((t) => t.length > 0);
  const distinct = new Set(cleaned.map((t) => t.toLowerCase())).size === cleaned.length;
  const tooLong = cleaned.some((t) => t.length > POLL_MAX_OPTION);
  const trimmedQ = question.trim();
  const canSend =
    trimmedQ.length > 0 &&
    trimmedQ.length <= POLL_MAX_QUESTION &&
    cleaned.length >= POLL_MIN_OPTIONS &&
    distinct &&
    !tooLong &&
    !busy;

  const addRow = () => {
    if (rows.length >= POLL_MAX_OPTIONS) return;
    const id = nextId.current++;
    setRows((r) => [...r, { id, text: "" }]);
  };
  const removeRow = (id: number) => {
    setRows((r) => (r.length > POLL_MIN_OPTIONS ? r.filter((x) => x.id !== id) : r));
  };
  const setRowText = (id: number, text: string) =>
    setRows((r) => r.map((x) => (x.id === id ? { ...x, text } : x)));

  const inputClass =
    "w-full rounded-2xl border border-black/10 bg-white/70 px-4 py-2.5 text-[15px] text-[#1D1D1F] outline-none placeholder:text-black/35 focus:border-[#007AFF] dark:border-white/10 dark:bg-white/5 dark:text-white dark:placeholder:text-white/35";

  return (
    <GlassModal title="Create poll" onClose={onClose} width={420}>
      {(close) => (
        <form
          className="flex flex-col gap-3 px-5 pb-5 pt-2"
          onSubmit={async (e) => {
            e.preventDefault();
            if (!canSend) return;
            setBusy(true);
            setError(null);
            const choice = POLL_END_CHOICES.find((c) => c.id === endId) ?? POLL_END_CHOICES[0];
            const { error: err } = await supabase.rpc("create_poll", {
              p_conversation: conversationId,
              p_question: trimmedQ,
              p_options: cleaned,
              p_ends_at: choice.ms ? new Date(Date.now() + choice.ms).toISOString() : null,
            });
            setBusy(false);
            if (err) {
              setError(err.message);
              return;
            }
            onSent();
            close();
          }}
        >
          <input
            autoFocus
            value={question}
            maxLength={POLL_MAX_QUESTION}
            onChange={(e) => setQuestion(e.target.value)}
            placeholder="Ask a question"
            className={inputClass}
          />
          <div className="flex flex-col gap-2">
            {rows.map((r, i) => (
              <div
                key={r.id}
                className="flex animate-[jatext-pop-in_0.18s_ease-out] items-center gap-2"
              >
                <input
                  value={r.text}
                  maxLength={POLL_MAX_OPTION}
                  onChange={(e) => setRowText(r.id, e.target.value)}
                  placeholder={`Option ${i + 1}`}
                  className={inputClass}
                />
                {rows.length > POLL_MIN_OPTIONS && (
                  <button
                    type="button"
                    aria-label="Remove option"
                    onClick={() => removeRow(r.id)}
                    className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full text-black/50 transition-colors duration-150 hover:bg-black/5 dark:text-white/60 dark:hover:bg-white/10"
                  >
                    <X size={16} />
                  </button>
                )}
              </div>
            ))}
          </div>
          <button
            type="button"
            onClick={addRow}
            disabled={rows.length >= POLL_MAX_OPTIONS}
            className="flex h-10 items-center justify-center gap-1.5 rounded-full border border-black/10 text-[14px] font-medium text-[#007AFF] transition-all duration-200 hover:bg-black/[0.03] active:scale-[0.98] disabled:opacity-40 dark:border-white/10 dark:hover:bg-white/5"
          >
            <Plus size={15} />
            Add option
          </button>

          <div className="flex flex-col gap-2 pt-1">
            <span className="text-[12px] font-medium text-black/55 dark:text-white/55">Poll ends</span>
            <div role="radiogroup" className="grid grid-cols-4 gap-1.5">
              {POLL_END_CHOICES.map((c) => {
                const on = endId === c.id;
                return (
                  <button
                    key={c.id}
                    type="button"
                    role="radio"
                    aria-checked={on}
                    onClick={() => setEndId(c.id)}
                    className={`h-9 rounded-full text-[13px] font-medium transition-colors duration-200 active:scale-[0.97] ${
                      on
                        ? "bg-black text-white dark:bg-white dark:text-black"
                        : "border border-black/10 text-black/70 hover:bg-black/[0.04] dark:border-white/10 dark:text-white/70 dark:hover:bg-white/5"
                    }`}
                  >
                    {c.label}
                  </button>
                );
              })}
            </div>
          </div>

          <p className="text-[12px] text-black/50 dark:text-white/50">
            {rows.length >= POLL_MAX_OPTIONS
              ? `A poll can have up to ${POLL_MAX_OPTIONS} options.`
              : `Between ${POLL_MIN_OPTIONS} and ${POLL_MAX_OPTIONS} options. Each person can vote once.`}
          </p>
          {!distinct && <p className="text-[13px] text-[#FF453A]">Options must be different.</p>}
          {tooLong && <p className="text-[13px] text-[#FF453A]">Each option must be {POLL_MAX_OPTION} characters or fewer.</p>}
          {error && <p className="text-[13px] text-[#FF453A]">{error}</p>}
          {/* Solid colours only: the disabled state is a grey fill, never a faded black. */}
          <button
            type="submit"
            disabled={!canSend}
            className="mt-1 h-11 w-full rounded-full bg-black text-[15px] font-semibold text-white transition-colors duration-200 hover:bg-black/85 active:scale-[0.98] disabled:bg-[#D1D1D6] disabled:text-[#8E8E93] dark:bg-white dark:text-black dark:hover:bg-white/85 dark:disabled:bg-[#3A3A3C] dark:disabled:text-[#8E8E93]"
          >
            {busy ? "Creating…" : "Create poll"}
          </button>
        </form>
      )}
    </GlassModal>
  );
}

/* ----------------------------------------------------------- live votes -- */

/**
 * Votes for the polls in this chat. Loads them for the given message ids and
 * follows new votes over realtime (RLS limits them to people in the chat).
 */
export function usePollVotes(conversationId: string, pollIds: string[], meId: string) {
  const supabase = useMemo(() => createClient(), []);
  const [votes, setVotes] = useState<Record<string, PollVote[]>>({});
  const key = pollIds.join(",");

  useEffect(() => {
    if (!key) return;
    const ids = key.split(",");
    let cancelled = false;
    supabase
      .from("poll_votes")
      .select("message_id, user_id, option_index")
      .in("message_id", ids)
      .then(({ data }) => {
        if (cancelled || !data) return;
        setVotes((prev) => {
          const next = { ...prev };
          for (const id of ids) next[id] = [];
          for (const r of data as PollVote[]) next[r.message_id] = [...(next[r.message_id] ?? []), r];
          return next;
        });
      });
    return () => {
      cancelled = true;
    };
  }, [supabase, key]);

  useEffect(() => {
    const channel = supabase
      .channel(`polls:${conversationId}`)
      .on(
        "postgres_changes",
        { event: "INSERT", schema: "public", table: "poll_votes" },
        (payload) => {
          const r = payload.new as PollVote;
          setVotes((prev) => {
            const list = prev[r.message_id];
            if (!list || list.some((v) => v.user_id === r.user_id)) return prev;
            return { ...prev, [r.message_id]: [...list, r] };
          });
        }
      )
      // Someone changed their vote: replace their choice so the bars move for everyone.
      .on(
        "postgres_changes",
        { event: "UPDATE", schema: "public", table: "poll_votes" },
        (payload) => {
          const r = payload.new as PollVote;
          setVotes((prev) => {
            const list = prev[r.message_id];
            if (!list) return prev;
            return { ...prev, [r.message_id]: [...list.filter((v) => v.user_id !== r.user_id), r] };
          });
        }
      )
      .subscribe();
    return () => {
      supabase.removeChannel(channel);
    };
  }, [supabase, conversationId]);

  const cast = useCallback(
    async (messageId: string, option: number): Promise<string | null> => {
      const before = votes[messageId] ?? [];
      setVotes((prev) => ({
        ...prev,
        [messageId]: [
          ...(prev[messageId] ?? []).filter((v) => v.user_id !== meId),
          { message_id: messageId, user_id: meId, option_index: option },
        ],
      }));
      const { error } = await supabase.rpc("vote_poll", { p_message: messageId, p_option: option });
      if (error) {
        setVotes((prev) => ({ ...prev, [messageId]: before }));
        return error.message;
      }
      return null;
    },
    [supabase, votes, meId]
  );

  return { votes, cast };
}

/* ---------------------------------------------------------- bubble body -- */

/**
 * Question, options with live animated bars, the vote count and the time left.
 * One tap votes; the choice is final. The sender also gets "End poll now" below.
 */
export function PollBlock({
  messageId,
  poll,
  votes,
  meId,
  mine,
  onVote,
  onEnd,
}: {
  messageId: string;
  poll: PollData;
  votes: PollVote[];
  meId: string;
  mine: boolean;
  onVote: (messageId: string, option: number) => void;
  onEnd?: (messageId: string) => void;
}) {
  const endMs = poll.ends_at ? Date.parse(poll.ends_at) : null;
  const nowMs = useNow(endMs);
  const ended = endMs !== null && !Number.isNaN(endMs) && nowMs >= endMs;
  const total = votes.length;
  const myChoice = votes.find((v) => v.user_id === meId)?.option_index;
  // A person can change their vote until the poll ends; the latest choice counts.
  const canChange = !ended;
  const counts = poll.options.map((_, i) => votes.filter((v) => v.option_index === i).length);
  const ink = mine ? "text-white" : "text-[#1D1D1F] dark:text-white";
  const muted = mine ? "text-white/75" : "text-black/55 dark:text-white/60";
  const track = mine ? "bg-white/20" : "bg-[#007AFF]/15 dark:bg-[#0A84FF]/25";

  const status = ended
    ? "Poll ended"
    : endMs !== null && !Number.isNaN(endMs)
      ? pollTimeLeft(endMs - nowMs)
      : "";

  return (
    <div className={`flex w-[240px] max-w-full flex-col gap-2 ${ink}`}>
      <div className="text-[15px] font-semibold leading-snug">{poll.question}</div>
      {poll.options.map((opt, i) => {
        const pct = total ? Math.round((counts[i] / total) * 100) : 0;
        const chosen = myChoice === i;
        return (
          <button
            key={i}
            type="button"
            disabled={!canChange}
            onClick={(e) => {
              e.stopPropagation();
              if (!chosen) onVote(messageId, i);
            }}
            className={`relative overflow-hidden rounded-xl border text-left transition-all duration-200 ${
              mine ? "border-white/30" : "border-black/10 dark:border-white/15"
            } ${canChange ? "hover:scale-[1.01] active:scale-[0.99]" : ""} disabled:cursor-default`}
          >
            <span
              className={`absolute inset-y-0 left-0 rounded-xl transition-[width] duration-500 ease-out ${track}`}
              style={{ width: `${pct}%` }}
            />
            <span className="relative flex items-center justify-between gap-2 px-3 py-2 text-[14px]">
              <span className="flex min-w-0 items-center gap-1.5">
                <span
                  className={`flex h-4 w-4 shrink-0 items-center justify-center rounded-full border transition-colors duration-200 ${
                    chosen
                      ? mine
                        ? "border-white bg-white"
                        : "border-[#007AFF] bg-[#007AFF]"
                      : mine
                        ? "border-white/60"
                        : "border-black/25 dark:border-white/35"
                  }`}
                >
                  {chosen && <span className={`h-1.5 w-1.5 rounded-full ${mine ? "bg-[#007AFF]" : "bg-white"}`} />}
                </span>
                <span className="truncate">{opt}</span>
              </span>
              <span className={`shrink-0 text-[12px] tabular-nums transition-opacity duration-300 ${muted}`}>
                {counts[i]} · {pct}%
              </span>
            </span>
          </button>
        );
      })}
      <div className={`text-[12px] ${muted}`}>
        {total} {total === 1 ? "vote" : "votes"}
        {status ? ` · ${status}` : ""}
        {canChange ? (myChoice === undefined ? " · Tap an option to vote" : " · Tap another option to change your vote") : ""}
      </div>
      {mine && !ended && onEnd && (
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            onEnd(messageId);
          }}
          className="mt-0.5 h-8 w-full animate-[jatext-pop-in_0.2s_ease-out] rounded-full border border-white/40 bg-white/10 text-[13px] font-medium text-white transition-colors duration-200 hover:bg-white/20 active:scale-[0.98] dark:border-white/40"
        >
          End poll now
        </button>
      )}
    </div>
  );
}
