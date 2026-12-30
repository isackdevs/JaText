"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { ChevronDown } from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import GlassModal from "@/components/GlassModal";
import Expandable from "@/components/Expandable";
import Avatar from "@/components/Avatar";
import { dayLabel, timeShort } from "@/utils/format";

type Sanction = "none" | "timeout" | "ban";
type Unit = "minutes" | "hours" | "days" | "months" | "years";

interface Person {
  full_name: string | null;
  username: string | null;
  email: string | null;
  avatar_url: string | null;
}

interface ReportRow {
  id: string;
  content: string;
  created_at: string;
  status: "open" | "resolved";
  resolution: string | null;
  kind: "message" | "user";
  attachment_url: string | null;
  reporter: Person | null;
  reported: Person | null;
}

function who(p: Person | null): string {
  if (!p) return "Removed user";
  if (p.full_name && p.full_name.trim()) return p.full_name.trim();
  if (p.username) return `@${p.username}`;
  if (p.email) return p.email.split("@")[0];
  return "Unnamed";
}

/** Moderators only. The database checks the same thing for every action here. */
export default function ReportsModal({ onClose }: { onClose: () => void }) {
  const supabase = useMemo(() => createClient(), []);
  const [reports, setReports] = useState<ReportRow[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  // One report open at a time; tapping the open one closes it.
  const [openId, setOpenId] = useState<string | null>(null);
  // Reports whose action was just applied. They collapse out, then leave the list.
  const [leaving, setLeaving] = useState<Set<string>>(() => new Set());

  const load = useCallback(async () => {
    // Only open reports. A resolved report leaves the list on its own.
    const { data, error } = await supabase
      .from("message_reports")
      .select(
        "id, content, created_at, status, resolution, kind, attachment_url, reporter:profiles!reporter_id(full_name, username, email, avatar_url), reported:profiles!reported_user_id(full_name, username, email, avatar_url)"
      )
      .eq("status", "open")
      .order("created_at", { ascending: false })
      .limit(200);
    if (error) {
      setError(error.message);
      setReports([]);
      return;
    }
    setReports((data ?? []) as unknown as ReportRow[]);
  }, [supabase]);

  useEffect(() => {
    void load();
  }, [load]);

  // Collapse the card out, then drop it and re-read so other reports on the
  // same message (resolved by the same takedown) disappear too.
  const dismiss = (id: string) => {
    setLeaving((prev) => new Set(prev).add(id));
    window.setTimeout(() => {
      setReports((prev) => (prev ? prev.filter((r) => r.id !== id) : prev));
      setLeaving((prev) => {
        const next = new Set(prev);
        next.delete(id);
        return next;
      });
      void load();
    }, 260);
  };

  return (
    <GlassModal title="Reports" onClose={onClose} width={440}>
      <div className="max-h-[72vh] overflow-y-auto overscroll-contain px-4 pb-4">
        {error && (
          <div className="mb-2 rounded-xl bg-red-500/10 px-3 py-2 text-[13px] text-red-600 dark:text-red-400">
            {error}
          </div>
        )}
        {reports === null && (
          <div className="py-10 text-center text-[13px] text-black/40 dark:text-white/40">Loading...</div>
        )}
        {reports !== null && reports.length === 0 && !error && (
          <div className="py-10 text-center text-[13px] text-black/40 dark:text-white/40">No reports.</div>
        )}
        <div className="flex flex-col gap-3">
          {reports?.map((r) => (
            <ReportCard
              key={r.id}
              report={r}
              expanded={openId === r.id}
              leaving={leaving.has(r.id)}
              onToggle={() => setOpenId((cur) => (cur === r.id ? null : r.id))}
              onApplied={() => dismiss(r.id)}
            />
          ))}
        </div>
      </div>
    </GlassModal>
  );
}

function ReportCard({
  report,
  expanded,
  leaving,
  onToggle,
  onApplied,
}: {
  report: ReportRow;
  expanded: boolean;
  leaving: boolean;
  onToggle: () => void;
  onApplied: () => void;
}) {
  const supabase = useMemo(() => createClient(), []);
  const [takedown, setTakedown] = useState(true);
  const [sanction, setSanction] = useState<Sanction>("none");
  const [amount, setAmount] = useState("1");
  const [unit, setUnit] = useState<Unit>("days");
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const open = report.status === "open";

  const apply = async () => {
    setErr(null);
    const n = Number(amount);
    if (sanction !== "none" && (!Number.isInteger(n) || n < 1 || n > 1000)) {
      setErr("Enter a whole number from 1 to 1000.");
      return;
    }
    setBusy(true);
    const { error } = await supabase.rpc("moderate_report", {
      p_report: report.id,
      // A user report has no message to take down. The database ignores this for them anyway.
      p_takedown: report.kind === "message" && takedown,
      p_sanction: sanction,
      p_amount: sanction === "none" ? null : n,
      p_unit: sanction === "none" ? null : unit,
    });
    setBusy(false);
    if (error) {
      setErr(error.message);
      return;
    }
    onApplied();
  };

  return (
    <Expandable open={!leaving}>
    <div className="overflow-hidden rounded-2xl border border-black/5 bg-white/70 shadow-[0_2px_10px_rgba(0,0,0,0.04)] dark:border-white/10 dark:bg-white/5">
      <button
        type="button"
        onClick={onToggle}
        aria-expanded={expanded}
        className="flex w-full items-center gap-3 px-3.5 py-3 text-left transition-colors duration-150 active:bg-black/5 dark:active:bg-white/10"
      >
        <Avatar src={report.reporter?.avatar_url} name={who(report.reporter)} size={34} />
        <div className="min-w-0 flex-1">
          <div className="truncate text-[12px] text-black/50 dark:text-white/50">
            Reported by{" "}
            <span className="font-semibold text-[#1D1D1F] dark:text-white">{who(report.reporter)}</span>
          </div>
          <div className="mt-0.5 truncate text-[14px] text-[#1D1D1F] dark:text-white">{report.content}</div>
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
      <div className="flex items-center gap-2.5 text-[12px] text-black/50 dark:text-white/50">
        <Avatar src={report.reporter?.avatar_url} name={who(report.reporter)} size={28} />
        <span className="min-w-0 flex-1 truncate">
          Reported by <span className="font-semibold text-[#1D1D1F] dark:text-white">{who(report.reporter)}</span>
        </span>
        <span className="shrink-0">
          {dayLabel(report.created_at)} {timeShort(report.created_at)}
        </span>
      </div>
      <div className="mt-2 rounded-xl bg-black/[0.04] px-3 py-2 text-[14px] text-[#1D1D1F] whitespace-pre-wrap break-words dark:bg-white/[0.06] dark:text-white">
        {report.content}
      </div>
      <div className="mt-1.5 text-[12px] text-black/50 dark:text-white/50">
        {report.kind === "user" ? "About user " : "From "}
        <span className="font-semibold text-[#1D1D1F] dark:text-white">{who(report.reported)}</span>
      </div>
      {report.attachment_url && (
        <a href={report.attachment_url} target="_blank" rel="noreferrer" className="mt-2 block w-fit transition-transform active:scale-[0.98]">
          {/* eslint-disable-next-line @next/next/no-img-element */}
          <img src={report.attachment_url} alt="Attached evidence" className="max-h-48 rounded-xl object-cover" />
        </a>
      )}

      {open ? (
        <div className="mt-3 flex flex-col gap-2.5">
          {report.kind === "message" && (
            <label className="flex items-center gap-2 text-[13px] text-[#1D1D1F] dark:text-white">
              <input type="checkbox" checked={takedown} onChange={(e) => setTakedown(e.target.checked)} />
              Take down the message
            </label>
          )}
          <div className="flex items-center gap-2">
            <select
              value={sanction}
              onChange={(e) => setSanction(e.target.value as Sanction)}
              className="h-9 rounded-full bg-black/5 px-3 text-[13px] outline-none dark:bg-white/10 dark:text-white"
            >
              <option value="none">No timeout or ban</option>
              <option value="timeout">Timeout</option>
              <option value="ban">Ban</option>
            </select>
            {sanction !== "none" && (
              <>
                <input
                  type="number"
                  min={1}
                  max={1000}
                  value={amount}
                  onChange={(e) => setAmount(e.target.value)}
                  className="h-9 w-20 rounded-full bg-black/5 px-3 text-[13px] outline-none dark:bg-white/10 dark:text-white"
                />
                <select
                  value={unit}
                  onChange={(e) => setUnit(e.target.value as Unit)}
                  className="h-9 rounded-full bg-black/5 px-3 text-[13px] outline-none dark:bg-white/10 dark:text-white"
                >
                  <option value="minutes">minutes</option>
                  <option value="hours">hours</option>
                  <option value="days">days</option>
                  <option value="months">months</option>
                  <option value="years">years</option>
                </select>
              </>
            )}
          </div>
          {err && <div className="text-[12px] text-red-600 dark:text-red-400">{err}</div>}
          <button
            type="button"
            onClick={() => void apply()}
            disabled={busy}
            className="h-9 rounded-full bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-[13px] font-semibold text-white shadow-[0_2px_10px_rgba(0,122,255,0.30)] disabled:opacity-50"
          >
            {busy ? "Applying..." : "Apply action"}
          </button>
        </div>
      ) : (
        <div className="mt-2 text-[12px] font-medium text-black/50 dark:text-white/50">
          Resolved{report.resolution ? `: ${report.resolution}` : ""}
        </div>
      )}
      </div>
      </Expandable>
    </div>
    </Expandable>
  );
}
