"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { Camera, LogOut } from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import Avatar from "@/components/Avatar";
import GlassModal from "@/components/GlassModal";
import {
  applyTheme,
  readThemePref,
  THEME_KEY,
} from "@/utils/theme";
import type { ThemePref, UserInfo } from "@/types";

const FIVE_DAYS_MS = 5 * 24 * 60 * 60 * 1000;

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
  const supabase = useMemo(() => createClient(), []);
  const [name, setName] = useState(user.full_name);
  const [usernameInput, setUsernameInput] = useState(user.username ?? "");
  const [savingName, setSavingName] = useState(false);
  const [nameSaved, setNameSaved] = useState(false);
  const [savingUsername, setSavingUsername] = useState(false);
  const [usernameError, setUsernameError] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);
  const [signingOut, setSigningOut] = useState(false);
  const [pref, setPref] = useState<ThemePref>("auto");
  const fileRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    setPref(readThemePref());
  }, []);

  // Follow the OS while in auto mode.
  useEffect(() => {
    if (pref !== "auto") return;
    const mq = window.matchMedia("(prefers-color-scheme: dark)");
    const onChange = () => applyTheme("auto");
    mq.addEventListener("change", onChange);
    return () => mq.removeEventListener("change", onChange);
  }, [pref]);

  const dirtyName =
    name.trim() !== user.full_name && name.trim().length > 0;

  const changedAt = user.username_changed_at
    ? new Date(user.username_changed_at).getTime()
    : null;
  const remainingMs = changedAt ? changedAt + FIVE_DAYS_MS - Date.now() : null;
  const onCooldown = remainingMs !== null && remainingMs > 0;
  const cooldownLabel = (() => {
    if (remainingMs === null || remainingMs <= 0) return "";
    const days = Math.ceil(remainingMs / 86400000);
    const hours = Math.ceil(remainingMs / 3600000);
    return days >= 1
      ? `You can change your username again in ${days} day${days === 1 ? "" : "s"}.`
      : `You can change your username again in ${hours} hour${hours === 1 ? "" : "s"}.`;
  })();

  const saveName = async () => {
    if (!dirtyName) return;
    setSavingName(true);
    await supabase
      .from("profiles")
      .update({ full_name: name.trim() })
      .eq("id", user.id);
    setSavingName(false);
    setNameSaved(true);
    onUpdated({ ...user, full_name: name.trim() });
    setTimeout(() => setNameSaved(false), 1500);
  };

  const saveUsername = async () => {
    const clean = usernameInput.trim().toLowerCase();
    if (!clean || clean === (user.username ?? "")) return;
    setSavingUsername(true);
    setUsernameError(null);
    const { error } = await supabase.rpc("set_username", {
      p_username: clean,
    });
    setSavingUsername(false);
    if (error) {
      setUsernameError(error.message);
      return;
    }
    onUpdated({
      ...user,
      username: clean,
      username_changed_at: new Date().toISOString(),
    });
    setUsernameError(null);
  };

  const uploadAvatar = async (file: File) => {
    if (!file.type.startsWith("image/")) {
      setUsernameError("Choose an image file for your avatar.");
      return;
    }
    if (file.size > 4 * 1024 * 1024) {
      setUsernameError("Avatar must be smaller than 4 MB.");
      return;
    }
    setUploading(true);
    setUsernameError(null);
    const path = `${user.id}/avatar`;
    const { error } = await supabase.storage
      .from("avatars")
      .upload(path, file, { upsert: true, contentType: file.type });
    if (error) {
      setUploading(false);
      setUsernameError(error.message);
      return;
    }
    const { data } = supabase.storage.from("avatars").getPublicUrl(path);
    const freshUrl = `${data.publicUrl}?v=${Date.now()}`;
    await supabase
      .from("profiles")
      .update({ avatar_url: freshUrl })
      .eq("id", user.id);
    setUploading(false);
    onUpdated({ ...user, avatar_url: freshUrl });
  };

  const pickTheme = (next: ThemePref) => {
    setPref(next);
    window.localStorage.setItem(THEME_KEY, next);
    applyTheme(next);
  };

  const signOut = async () => {
    setSigningOut(true);
    await supabase.auth.signOut();
    onSignedOut();
  };

  const themeBtn = (id: ThemePref, label: string) => (
    <button
      key={id}
      onClick={() => pickTheme(id)}
      className={`flex-1 rounded-full px-3 py-1.5 text-[13px] font-medium transition-all duration-200 ${
        pref === id
          ? "bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-white shadow-[0_2px_8px_rgba(0,122,255,0.30)]"
          : "text-black/60 hover:bg-black/5 dark:text-white/60 dark:hover:bg-white/10"
      }`}
    >
      {label}
    </button>
  );

  return (
    <GlassModal title="Settings" onClose={onClose} width={380}>
      <div className="max-h-[70vh] overflow-y-auto">
        <div className="flex flex-col items-center px-5 pb-4 pt-2">
          <div className="relative">
            <Avatar src={user.avatar_url} name={user.full_name} size={72} />
            <button
              onClick={() => fileRef.current?.click()}
              disabled={uploading}
              title="Change profile photo"
              className="absolute -bottom-1 -right-1 flex h-8 w-8 items-center justify-center rounded-full bg-[#007AFF] text-white shadow-[0_2px_8px_rgba(0,122,255,0.35)] transition-opacity hover:opacity-90 disabled:opacity-60"
            >
              <Camera size={14} />
            </button>
            <input
              ref={fileRef}
              type="file"
              accept="image/*"
              className="hidden"
              onChange={(e) => {
                const f = e.target.files?.[0];
                if (f) void uploadAvatar(f);
                e.target.value = "";
              }}
            />
          </div>
          <div className="mt-2.5 truncate text-[15px] font-semibold">
            {uploading ? "Uploading..." : user.email}
          </div>
        </div>

        {usernameError && (
          <div className="mx-5 mb-2 rounded-2xl bg-red-500/10 px-3.5 py-2 text-[12px] font-medium text-red-600 dark:text-red-400">
            {usernameError}
          </div>
        )}

        <div className="px-5 pb-1">
          <label className="mb-1.5 block text-[12px] font-medium text-black/50 dark:text-white/50">
            Display name
          </label>
          <input
            value={name}
            onChange={(e) => {
              setName(e.target.value);
              setNameSaved(false);
            }}
            placeholder="Your name"
            className="h-10 w-full rounded-2xl border border-black/5 bg-white/70 px-3.5 text-[14px] text-[#1D1D1F] outline-none transition-colors placeholder:text-black/30 focus:border-[#007AFF]/40 dark:border-white/10 dark:bg-white/10 dark:text-white dark:placeholder:text-white/30"
          />
          <button
            onClick={saveName}
            disabled={!dirtyName || savingName}
            className="mt-2 h-10 w-full rounded-full bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-[14px] font-medium text-white shadow-[0_2px_10px_rgba(0,122,255,0.30)] transition-opacity disabled:opacity-40"
          >
            {savingName
              ? "Saving..."
              : nameSaved
                ? "Saved"
                : "Save name"}
          </button>
        </div>

        <div className="px-5 pb-1 pt-3">
          <label className="mb-1.5 block text-[12px] font-medium text-black/50 dark:text-white/50">
            Username {user.username ? "(current: @" + user.username + ")" : "(not set yet)"}
          </label>
          <div className="flex items-center gap-1.5">
            <span className="text-[14px] text-black/40 dark:text-white/40">@</span>
            <input
              value={usernameInput}
              onChange={(e) =>
                setUsernameInput(e.target.value.toLowerCase().replace(/[^a-z0-9_]/g, ""))
              }
              placeholder="lowercase_letters_123"
              disabled={onCooldown}
              className="h-10 w-full rounded-2xl border border-black/5 bg-white/70 px-3.5 text-[14px] text-[#1D1D1F] outline-none transition-colors placeholder:text-black/30 focus:border-[#007AFF]/40 disabled:opacity-50 dark:border-white/10 dark:bg-white/10 dark:text-white dark:placeholder:text-white/30"
            />
          </div>
          {onCooldown ? (
            <p className="mt-1.5 text-[12px] text-black/45 dark:text-white/45">
              {cooldownLabel}
            </p>
          ) : (
            <button
              onClick={saveUsername}
              disabled={
                savingUsername ||
                usernameInput.trim().length === 0 ||
                usernameInput.trim() === (user.username ?? "")
              }
              className="mt-2 h-10 w-full rounded-full bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-[14px] font-medium text-white shadow-[0_2px_10px_rgba(0,122,255,0.30)] transition-opacity disabled:opacity-40"
            >
              {savingUsername
                ? "Saving..."
                : user.username
                  ? "Change username"
                  : "Set username"}
            </button>
          )}
        </div>

        <div className="px-5 pb-1 pt-3">
          <label className="mb-1.5 block text-[12px] font-medium text-black/50 dark:text-white/50">
            Appearance
          </label>
          <div className="flex gap-1 rounded-full bg-black/5 p-1 dark:bg-white/10">
            {themeBtn("light", "Light")}
            {themeBtn("dark", "Dark")}
            {themeBtn("auto", "Auto")}
          </div>
        </div>

        <div className="border-t border-black/5 px-5 py-4 dark:border-white/10">
          <button
            onClick={signOut}
            disabled={signingOut}
            className="flex h-11 w-full items-center justify-center gap-2 rounded-full border border-red-500/20 bg-red-500/10 text-[14px] font-medium text-red-600 transition-colors hover:bg-red-500/15 disabled:opacity-60 dark:text-red-400"
          >
            <LogOut size={16} />
            {signingOut ? "Signing out..." : "Sign out"}
          </button>
        </div>
      </div>
    </GlassModal>
  );
}
