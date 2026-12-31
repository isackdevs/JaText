"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { ImagePlus, X } from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import {
  MAX_REASON_CHARS,
  MAX_REASON_WORDS,
  MIN_REASON_WORDS,
  REPORT_IMAGE_MAX,
  wordCount,
} from "@/utils/chatActions";

const btnPlain =
  "h-11 flex-1 rounded-2xl bg-black/5 text-[15px] font-semibold text-[#1D1D1F] transition-transform active:scale-[0.97] dark:bg-white/10 dark:text-white";
const btnPrimary =
  "h-11 flex-1 rounded-2xl bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-[15px] font-semibold text-white shadow-[0_2px_10px_rgba(0,122,255,0.30)] transition-transform active:scale-[0.97] disabled:opacity-40";

/**
 * Report a person from their chat. Needs a reason of 10 to 200 words and takes an
 * optional image. The database records it, and the reporter gets a thank-you notice.
 */
export default function ReportUserModal({
  reporterId,
  targetId,
  targetName,
  onClose,
  onSent,
}: {
  reporterId: string;
  targetId: string;
  targetName: string;
  onClose: () => void;
  onSent: (message: string) => void;
}) {
  const supabase = useMemo(() => createClient(), []);
  const fileRef = useRef<HTMLInputElement>(null);
  const [reason, setReason] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const [preview, setPreview] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [leaving, setLeaving] = useState(false);

  const words = wordCount(reason);
  const tooLong = words > MAX_REASON_WORDS;
  const enough = words >= MIN_REASON_WORDS && !tooLong;

  useEffect(() => {
    return () => {
      if (preview) URL.revokeObjectURL(preview);
    };
  }, [preview]);

  const leave = () => {
    if (leaving || busy) return;
    setLeaving(true);
    window.setTimeout(onClose, 160);
  };

  const pick = (f: File | undefined) => {
    if (!f) return;
    if (!f.type.startsWith("image/")) {
      setErr("Pick an image file.");
      return;
    }
    if (f.size > REPORT_IMAGE_MAX) {
      setErr("The image must be smaller than 5 MB.");
      return;
    }
    setErr(null);
    setFile(f);
    setPreview(URL.createObjectURL(f));
  };

  const removeImage = () => {
    setFile(null);
    setPreview(null);
  };

  const send = async () => {
    if (!enough || busy) return;
    setBusy(true);
    setErr(null);
    let attachment: string | null = null;
    if (file) {
      const ext = (file.name.split(".").pop() || "jpg").toLowerCase().replace(/[^a-z0-9]/g, "") || "jpg";
      const path = `${reporterId}/${crypto.randomUUID()}.${ext}`;
      const { error: upErr } = await supabase.storage
        .from("report-attachments")
        .upload(path, file, { contentType: file.type, upsert: false });
      if (upErr) {
        setBusy(false);
        setErr(upErr.message);
        return;
      }
      attachment = supabase.storage.from("report-attachments").getPublicUrl(path).data.publicUrl;
    }
    const { error } = await supabase.rpc("report_user", {
      p_user: targetId,
      p_reason: reason.trim(),
      p_attachment: attachment,
    });
    setBusy(false);
    if (error) {
      setErr(error.message);
      return;
    }
    setLeaving(true);
    window.setTimeout(() => onSent(`Report sent about ${targetName}. Check your inbox in Settings.`), 160);
  };

  return (
    <div
      className={`fixed inset-0 z-50 flex items-center justify-center bg-transparent px-4 ${
        leaving ? "animate-[jatext-fade-out_0.16s_ease-in_forwards]" : "animate-[jatext-fade-in_0.15s_ease-out]"
      }`}
      onClick={leave}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        className={`w-full max-w-md rounded-3xl border border-white/60 bg-white/95 p-5 shadow-[0_20px_60px_rgba(0,0,0,0.25)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#1c1f24]/95 ${
          leaving ? "animate-[jatext-modal-out_0.16s_ease-in_forwards]" : "animate-[jatext-modal-in_0.22s_cubic-bezier(0.22,1,0.36,1)]"
        }`}
      >
        <div className="text-center text-[16px] font-semibold text-[#1D1D1F] dark:text-white">
          Report {targetName}
        </div>
        <p className="mt-1 text-center text-[13px] text-black/50 dark:text-white/50">
          Explain why, in your own words. A moderator reads every report.
        </p>

        <textarea
          value={reason}
          onChange={(e) => setReason(e.target.value)}
          maxLength={MAX_REASON_CHARS}
          rows={5}
          placeholder="What happened? Write 10 to 200 words."
          className="mt-4 w-full resize-none rounded-2xl bg-black/5 px-3.5 py-3 text-[14px] text-[#1D1D1F] outline-none placeholder:text-black/35 focus:ring-2 focus:ring-[#007AFF]/40 dark:bg-white/10 dark:text-white dark:placeholder:text-white/35"
        />
        <div
          className={`mt-1.5 text-right text-[12px] transition-colors ${
            tooLong
              ? "text-[#FF3B30]"
              : enough
                ? "text-[#007AFF]"
                : "text-black/45 dark:text-white/45"
          }`}
        >
          {words}/{MAX_REASON_WORDS} words{!enough && !tooLong ? ` (at least ${MIN_REASON_WORDS})` : ""}
        </div>

        <input
          ref={fileRef}
          type="file"
          accept="image/*"
          className="hidden"
          onChange={(e) => {
            pick(e.target.files?.[0]);
            e.target.value = "";
          }}
        />
        <div className="mt-3 flex items-center gap-3">
          {preview ? (
            <div className="relative animate-[jatext-pop-in_0.18s_ease-out]">
              {/* eslint-disable-next-line @next/next/no-img-element */}
              <img src={preview} alt="Attached" className="h-16 w-16 rounded-xl object-cover" />
              <button
                type="button"
                onClick={removeImage}
                aria-label="Remove image"
                className="absolute -right-1.5 -top-1.5 flex h-6 w-6 items-center justify-center rounded-full bg-black/70 text-white transition-transform active:scale-90"
              >
                <X size={12} />
              </button>
            </div>
          ) : (
            <button
              type="button"
              onClick={() => fileRef.current?.click()}
              className="flex h-10 items-center gap-2 rounded-full bg-black/5 px-4 text-[13px] font-medium text-[#1D1D1F] transition-transform active:scale-95 dark:bg-white/10 dark:text-white"
            >
              <ImagePlus size={16} />
              Add a photo (optional)
            </button>
          )}
        </div>

        {err && <div className="mt-3 text-[13px] text-red-500">{err}</div>}

        <div className="mt-5 flex gap-2.5">
          <button type="button" onClick={leave} disabled={busy} className={btnPlain}>
            Cancel
          </button>
          <button type="button" onClick={() => void send()} disabled={!enough || busy} className={btnPrimary}>
            {busy ? "Sending..." : "Send report"}
          </button>
        </div>
      </div>
    </div>
  );
}
