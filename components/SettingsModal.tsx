"use client";

import { useEffect, useRef, useState } from "react";
import { LogOut, X } from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import Avatar from "@/components/Avatar";
import type { UserInfo } from "@/types";

export default function SettingsModal({
  user,
  onClose,
  onUpdated,
  onSignedOut,
}: {
  user: UserInfo;
  onClose: () => void;
  onUpdated: (u: UserInfo) => void;
  onSignedOut: () => void;
}) {
  const supabase = useRef(createClient()).current;
  const [name, setName] = useState(user.full_name);
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);
  const [signingOut, setSigningOut] = useState(false);
  const nameRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") onClose();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onClose]);

  const dirty = name.trim() !== user.full_name && name.trim().length > 0;

  const save = async () => {
    if (!dirty) return;
    setSaving(true);
    await supabase
      .from("profiles")
      .update({ full_name: name.trim() })
      .eq("id", user.id);
    setSaving(false);
    setSaved(true);
    onUpdated({ ...user, full_name: name.trim() });
    setTimeout(() => setSaved(false), 1500);
  };

  const signOut = async () => {
    setSigningOut(true);
    await supabase.auth.signOut();
    onSignedOut();
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/20 px-4 backdrop-blur-sm"
      onClick={onClose}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        className="w-full max-w-[380px] overflow-hidden rounded-3xl border border-white/80 bg-white/80 shadow-[inset_0_1px_0_rgba(255,255,255,0.9),0_24px_64px_rgba(0,0,0,0.18)] backdrop-blur-2xl"
      >
        <div className="flex items-center justify-between px-5 pb-1 pt-4">
          <h2 className="text-[17px] font-semibold">Settings</h2>
          <button
            onClick={onClose}
            title="Close"
            className="flex h-8 w-8 items-center justify-center rounded-full text-black/45 transition-colors hover:bg-black/5"
          >
            <X size={17} />
          </button>
        </div>

        <div className="flex flex-col items-center px-5 pb-4 pt-2">
          <Avatar src={user.avatar_url} name={user.full_name} size={72} />
          <div className="mt-2.5 truncate text-[15px] font-semibold">
            {user.email}
          </div>
        </div>

        <div className="px-5 pb-2">
          <label className="mb-1.5 block text-[12px] font-medium text-black/50">
            Display name
          </label>
          <input
            ref={nameRef}
            value={name}
            onChange={(e) => {
              setName(e.target.value);
              setSaved(false);
            }}
            placeholder="Your name"
            className="h-10 w-full rounded-2xl border border-black/5 bg-white/70 px-3.5 text-[14px] outline-none transition-colors placeholder:text-black/30 focus:border-[#007AFF]/40"
          />
          <button
            onClick={save}
            disabled={!dirty || saving}
            className="mt-2.5 h-10 w-full rounded-full bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-[14px] font-medium text-white shadow-[0_2px_10px_rgba(0,122,255,0.30)] transition-opacity disabled:opacity-40"
          >
            {saving ? "Saving..." : saved ? "Saved" : "Save"}
          </button>
        </div>

        <div className="border-t border-black/5 px-5 py-4">
          <button
            onClick={signOut}
            disabled={signingOut}
            className="flex h-11 w-full items-center justify-center gap-2 rounded-full border border-red-500/20 bg-red-500/10 text-[14px] font-medium text-red-600 transition-colors hover:bg-red-500/15 disabled:opacity-60"
          >
            <LogOut size={16} />
            {signingOut ? "Signing out..." : "Sign out"}
          </button>
        </div>
      </div>
    </div>
  );
}
