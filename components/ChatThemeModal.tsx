"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { Check, ImagePlus } from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import {
  CHAT_THEME_IMAGE_MAX,
  CHAT_THEME_NOTE,
  CHAT_THEME_TITLE,
  PRESET_THEMES,
  type ChatThemeKey,
  type ThemePick,
} from "@/utils/chatThemes";

const btnPlain =
  "flex h-11 flex-1 items-center justify-center rounded-full bg-black/5 text-[15px] font-medium text-[#1D1D1F] transition-transform active:scale-95 dark:bg-white/10 dark:text-white";
const btnPrimary =
  "flex h-11 flex-1 items-center justify-center rounded-full bg-[#007AFF] text-[15px] font-semibold text-white transition-transform active:scale-95 disabled:opacity-40";

/**
 * Pop-up to pick a chat theme. The theme is shared by both people in the chat.
 * The selection lives in the parent, so the chat behind previews it.
 */
export default function ChatThemeModal({
  conversationId,
  userId,
  current,
  pick,
  onPick,
  onSaved,
  onClose,
}: {
  conversationId: string;
  userId: string;
  /** Theme saved on the chat right now. */
  current: ThemePick;
  /** Theme currently selected in the picker. */
  pick: ThemePick;
  onPick: (p: ThemePick) => void;
  onSaved: (key: ChatThemeKey, url: string | null) => void;
  onClose: () => void;
}) {
  const supabase = useMemo(() => createClient(), []);
  const fileRef = useRef<HTMLInputElement>(null);
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [leaving, setLeaving] = useState(false);

  // Free the local preview of a picked image if the pop-up closes without saving.
  const pickRef = useRef(pick);
  pickRef.current = pick;
  useEffect(() => {
    return () => {
      if (pickRef.current.preview) URL.revokeObjectURL(pickRef.current.preview);
    };
  }, []);

  const leave = () => {
    if (leaving || busy) return;
    setLeaving(true);
    window.setTimeout(onClose, 160);
  };

  const choose = (next: ThemePick) => {
    if (pick.preview && pick.preview !== next.preview) URL.revokeObjectURL(pick.preview);
    setErr(null);
    onPick(next);
  };

  const pickAlbum = (f: File | undefined) => {
    if (!f) return;
    if (!f.type.startsWith("image/")) {
      setErr("Pick an image file.");
      return;
    }
    if (f.size > CHAT_THEME_IMAGE_MAX) {
      setErr("The image must be smaller than 8 MB.");
      return;
    }
    choose({ key: "custom", url: null, file: f, preview: URL.createObjectURL(f) });
  };

  const canSave = pick.key === "custom" ? !!pick.file : pick.key !== current.key;

  const save = async () => {
    if (!canSave || busy) return;
    setBusy(true);
    setErr(null);
    try {
      if (pick.key === "custom" && pick.file) {
        const ext = (pick.file.type.split("/")[1] || "jpg").replace(/[^a-z0-9]/gi, "") || "jpg";
        const path = `${userId}/${crypto.randomUUID()}.${ext}`;
        const { error: upErr } = await supabase.storage
          .from("chat-themes")
          .upload(path, pick.file, { contentType: pick.file.type });
        if (upErr) throw upErr;
        const url = supabase.storage.from("chat-themes").getPublicUrl(path).data.publicUrl;
        const { error } = await supabase.rpc("set_chat_theme", {
          p_conv: conversationId,
          p_key: "custom",
          p_url: url,
        });
        if (error) throw error;
        onSaved("custom", url);
      } else {
        const { error } = await supabase.rpc("set_chat_theme", {
          p_conv: conversationId,
          p_key: pick.key,
          p_url: null,
        });
        if (error) throw error;
        onSaved(pick.key, null);
      }
      setBusy(false);
      leave();
    } catch (e) {
      setBusy(false);
      setErr(e instanceof Error ? e.message : "Could not set the chat theme.");
    }
  };

  const tile = (
    key: string,
    label: string,
    selected: boolean,
    body: React.ReactNode,
    onTap: () => void
  ) => (
    <div className="flex min-w-0 flex-col items-center gap-1.5">
      <button
        type="button"
        onClick={onTap}
        aria-pressed={selected}
        title={label}
        data-theme={key}
        className={`relative aspect-[3/4] w-full overflow-hidden rounded-2xl transition-transform duration-150 active:scale-95 ${
          selected ? "ring-2 ring-[#007AFF] ring-offset-2 ring-offset-white dark:ring-offset-[#1c1f24]" : ""
        }`}
      >
        {body}
        {selected && (
          <span className="absolute bottom-1.5 right-1.5 flex h-5 w-5 animate-[jatext-pop-in_0.18s_ease-out] items-center justify-center rounded-full bg-[#007AFF] text-white shadow">
            <Check size={12} strokeWidth={3} />
          </span>
        )}
      </button>
      <span className="text-center text-[12px] leading-tight text-[#1D1D1F] dark:text-white">{label}</span>
    </div>
  );

  const albumSrc = pick.key === "custom" ? (pick.preview ?? pick.url) : null;
  const albumBody = albumSrc ? (
    // eslint-disable-next-line @next/next/no-img-element
    <img src={albumSrc} alt="" className="h-full w-full object-cover" />
  ) : (
    <div className="flex h-full w-full items-center justify-center bg-[#3A3A3C] text-white">
      <ImagePlus size={28} />
    </div>
  );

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
          leaving
            ? "animate-[jatext-modal-out_0.16s_ease-in_forwards]"
            : "animate-[jatext-modal-in_0.22s_cubic-bezier(0.22,1,0.36,1)]"
        }`}
      >
        <div className="text-center text-[17px] font-semibold text-[#1D1D1F] dark:text-white">
          {CHAT_THEME_TITLE}
        </div>
        <p className="mt-1 text-center text-[13px] leading-relaxed text-black/55 dark:text-white/55">
          {CHAT_THEME_NOTE}
        </p>

        <input
          ref={fileRef}
          type="file"
          accept="image/*"
          className="hidden"
          onChange={(e) => {
            pickAlbum(e.target.files?.[0]);
            e.target.value = "";
          }}
        />

        <div className="mt-4 grid grid-cols-3 gap-3">
          {tile(
            "album",
            "Album",
            pick.key === "custom",
            albumBody,
            () => fileRef.current?.click()
          )}
          {tile(
            "default",
            "Default",
            pick.key === "default",
            <div className="h-full w-full bg-black" />,
            () => choose({ key: "default", url: null })
          )}
          {PRESET_THEMES.map((p) =>
            tile(
              p.key,
              p.label,
              pick.key === p.key,
              // eslint-disable-next-line @next/next/no-img-element
              <img src={p.mobile} alt="" loading="lazy" className="h-full w-full object-cover" />,
              () => choose({ key: p.key, url: null })
            )
          )}
        </div>

        {err && (
          <p className="mt-3 animate-[jatext-fade-in_0.15s_ease-out] text-center text-[13px] text-[#FF3B30]">
            {err}
          </p>
        )}

        <div className="mt-5 flex gap-2.5">
          <button type="button" className={btnPlain} onClick={leave} disabled={busy}>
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
