"use client";

import { useMemo, useState } from "react";
import { createClient } from "@/utils/supabase/client";
import GlassModal from "@/components/GlassModal";

/** Moderators only. Sends an announcement that every user sees in their inbox. */
export default function AnnouncementModal({ onClose }: { onClose: () => void }) {
  const supabase = useMemo(() => createClient(), []);
  const [title, setTitle] = useState("");
  const [body, setBody] = useState("");
  const [busy, setBusy] = useState(false);
  const [status, setStatus] = useState<{ ok: boolean; text: string } | null>(null);

  const send = async () => {
    const t = title.trim();
    if (!t) {
      setStatus({ ok: false, text: "Add a title." });
      return;
    }
    setBusy(true);
    setStatus(null);
    const { error } = await supabase.rpc("send_announcement", {
      p_title: t,
      p_body: body.trim(),
    });
    setBusy(false);
    if (error) {
      setStatus({ ok: false, text: error.message });
      return;
    }
    setTitle("");
    setBody("");
    setStatus({ ok: true, text: "Announcement sent to everyone's inbox." });
  };

  const field =
    "w-full rounded-2xl bg-black/5 px-4 py-2.5 text-[14px] text-[#1D1D1F] outline-none placeholder:text-black/35 dark:bg-white/10 dark:text-white dark:placeholder:text-white/35";

  return (
    <GlassModal title="Send announcement" onClose={onClose} width={400}>
      <div className="flex flex-col gap-3 px-5 pb-5">
        <input
          value={title}
          onChange={(e) => setTitle(e.target.value.slice(0, 120))}
          placeholder="Title"
          className={field}
        />
        <textarea
          value={body}
          onChange={(e) => setBody(e.target.value.slice(0, 2000))}
          placeholder="Description"
          rows={5}
          className={`${field} resize-none`}
        />
        {status && (
          <div
            className={`text-[13px] ${status.ok ? "text-[#007AFF]" : "text-red-600 dark:text-red-400"}`}
          >
            {status.text}
          </div>
        )}
        <button
          type="button"
          onClick={() => void send()}
          disabled={busy}
          className="h-11 rounded-full bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-[14px] font-semibold text-white shadow-[0_2px_10px_rgba(0,122,255,0.30)] disabled:opacity-50"
        >
          {busy ? "Sending..." : "Send to everyone"}
        </button>
      </div>
    </GlassModal>
  );
}
