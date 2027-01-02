"use client";

import { useMemo, useState, type ReactNode } from "react";
import { Check } from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import { BUBBLE_STYLES, bubbleLook } from "@/utils/bubbleStyles";

const PREVIEW_TEXT =
  "Did you know you can change your bubble style and all your chats get the new look? So cool!";

const btnPlain =
  "flex h-11 flex-1 items-center justify-center rounded-full bg-black/5 text-[15px] font-medium text-[#1D1D1F] transition-transform active:scale-95 dark:bg-white/10 dark:text-white";
const btnPrimary =
  "flex h-11 flex-1 items-center justify-center rounded-full bg-[#007AFF] text-[15px] font-semibold text-white transition-transform active:scale-95 disabled:opacity-40";

/**
 * Pick a chat bubble style. The choice is saved on your profile and copied onto each
 * message you send, so people see it on the messages sent from now on.
 */
export default function BubbleStyleModal({
  userId,
  current,
  onClose,
  onSaved,
}: {
  userId: string;
  current: string | null;
  onClose: () => void;
  onSaved: (key: string | null) => void;
}) {
  const supabase = useMemo(() => createClient(), []);
  const [pick, setPick] = useState<string | null>(current);
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const canSave = pick !== current;

  const save = async () => {
    if (!canSave || busy) return;
    setBusy(true);
    setErr(null);
    const { error } = await supabase
      .from("profiles")
      .update({ bubble_style: pick })
      .eq("id", userId);
    setBusy(false);
    if (error) {
      setErr("Could not save. Try again.");
      return;
    }
    onSaved(pick);
    onClose();
  };

  const previewLook = bubbleLook(pick);

  const tile = (key: string | null, label: string, preview: ReactNode) => {
    const on = pick === key;
    return (
      <button
        key={key ?? "default"}
        type="button"
        onClick={() => setPick(key)}
        className={`flex flex-col items-center gap-1.5 rounded-2xl p-1.5 transition-transform active:scale-95 ${
          on ? "ring-2 ring-[#007AFF]" : ""
        }`}
      >
        <span className="relative flex h-[64px] w-full items-center justify-center overflow-hidden rounded-xl bg-black/5 dark:bg-white/10">
          {preview}
          {on && (
            <span className="absolute right-1 top-1 flex h-4 w-4 items-center justify-center rounded-full bg-[#007AFF] text-white">
              <Check size={11} strokeWidth={3} />
            </span>
          )}
        </span>
        <span className="text-[12px] font-medium text-[#1D1D1F] dark:text-white">{label}</span>
      </button>
    );
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4">
      <div className="flex max-h-[90vh] w-full max-w-md flex-col rounded-3xl bg-white p-5 shadow-xl dark:bg-[#1c1f24]">
        <h2 className="text-center text-[17px] font-semibold text-[#1D1D1F] dark:text-white">
          Select bubble style
        </h2>

        {/* Live preview of the chosen style, shown as a message you sent. */}
        <div className="mt-4 flex justify-end rounded-2xl bg-black/[0.03] p-3 dark:bg-white/[0.04]">
          <div
            className={`max-w-[85%] whitespace-pre-wrap break-words rounded-2xl px-3.5 py-2 text-[15px] leading-snug ${
              previewLook
                ? previewLook.className
                : "bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-white shadow-[0_2px_10px_rgba(0,122,255,0.30)]"
            }`}
            style={previewLook?.style}
          >
            {PREVIEW_TEXT}
          </div>
        </div>

        <p className="mt-4 text-[13px] font-semibold text-[#1D1D1F] dark:text-white">Suggested</p>
        <div className="mt-2 grid flex-1 grid-cols-3 gap-1 overflow-y-auto">
          {tile(
            null,
            "Default",
            <span className="rounded-2xl bg-gradient-to-b from-[#1A88FF] to-[#007AFF] px-4 py-1.5 text-[12px] text-white">
              Blue
            </span>
          )}
          {BUBBLE_STYLES.map((s) =>
            tile(
              s.key,
              s.label,
              // eslint-disable-next-line @next/next/no-img-element
              <img
                src={`/bubble-styles/${s.key}.png`}
                alt=""
                loading="lazy"
                className="h-[52px] w-[90%] object-contain"
              />
            )
          )}
        </div>

        {err && <p className="mt-3 text-center text-[13px] text-[#FF3B30]">{err}</p>}

        <div className="mt-5 flex gap-2.5">
          <button type="button" className={btnPlain} onClick={onClose} disabled={busy}>
            Cancel
          </button>
          <button type="button" className={btnPrimary} onClick={() => void save()} disabled={!canSave || busy}>
            {busy ? "Saving…" : "Save"}
          </button>
        </div>
      </div>
    </div>
  );
}
