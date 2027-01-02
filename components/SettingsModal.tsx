"use client";

import { useEffect, useMemo, useRef, useState, type ReactNode } from "react";
import { useRouter } from "next/navigation";
import { Ban, Bell, Camera, ChevronRight, Flag, Image as ImageIcon, Inbox, LogOut, Megaphone, Star, X } from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import Avatar from "@/components/Avatar";
import GlassModal from "@/components/GlassModal";
import StarredModal from "@/components/StarredModal";
import InboxModal from "@/components/InboxModal";
import ReportsModal from "@/components/ReportsModal";
import AnnouncementModal from "@/components/AnnouncementModal";
import BlockedUsersModal from "@/components/BlockedUsersModal";
import { callNotify, disablePush, enablePush, ensurePush, pushSupported, unregisterPush } from "@/components/push";
import { applyTheme, readThemePref, THEME_KEY } from "@/utils/theme";
import BubbleStyleModal from "@/components/BubbleStyleModal";
import { findBubbleStyle } from "@/utils/bubbleStyles";
import { loadStarred } from "@/utils/starred";
import type { Conversation, ThemePref, UserInfo } from "@/types";

const FIVE_DAYS_MS = 5 * 24 * 60 * 60 * 1000;

export default function SettingsModal({
  user,
  conversations,
  onClose,
  onUpdated,
  onSignedOut,
  variant = "modal",
}: {
  user: UserInfo;
  conversations: Conversation[];
  onClose: () => void;
  onUpdated: (u: UserInfo) => void;
  onSignedOut: () => void;
  /** "modal" opens as a popup; "page" fills the main pane (desktop Settings). */
  variant?: "modal" | "page";
}) {
  const supabase = useMemo(() => createClient(), []);
  const router = useRouter();
  // Starred messages: the entry only shows when at least one still exists.
  const [starredCount, setStarredCount] = useState(0);
  const [showStarred, setShowStarred] = useState(false);
  // Inbox is for everyone. Reports and announcements are for the moderator only.
  const [isMod, setIsMod] = useState(false);
  const [showInbox, setShowInbox] = useState(false);
  const [showReports, setShowReports] = useState(false);
  const [showAnnounce, setShowAnnounce] = useState(false);
  const [showBlocked, setShowBlocked] = useState(false);
  useEffect(() => {
    supabase.rpc("is_moderator").then(({ data }) => setIsMod(data === true));
  }, [supabase]);
  useEffect(() => {
    let cancelled = false;
    loadStarred(supabase, user.id).then((rows) => {
      if (!cancelled) setStarredCount(rows.length);
    });
    return () => {
      cancelled = true;
    };
  }, [supabase, user.id]);
  const [name, setName] = useState(user.full_name);
  const [bio, setBio] = useState(user.bio ?? "");
  const [pronouns, setPronouns] = useState(user.pronouns ?? "");
  const [usernameInput, setUsernameInput] = useState(user.username ?? "");
  const [savingProfile, setSavingProfile] = useState(false);
  const [profileSaved, setProfileSaved] = useState(false);
  const [savingUsername, setSavingUsername] = useState(false);
  const [usernameError, setUsernameError] = useState<string | null>(null);
  const [uploading, setUploading] = useState<"avatar" | "banner" | null>(null);
  const [signingOut, setSigningOut] = useState(false);
  const [pref, setPref] = useState<ThemePref>("auto");
  const [bubbleOpen, setBubbleOpen] = useState(false);
  const avatarFileRef = useRef<HTMLInputElement>(null);
  const bannerFileRef = useRef<HTMLInputElement>(null);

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

  const dirty =
    (name.trim() !== user.full_name && name.trim().length > 0) ||
    bio.trim() !== (user.bio ?? "") ||
    pronouns.trim() !== (user.pronouns ?? "");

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

  const saveProfile = async () => {
    if (!dirty) return;
    setSavingProfile(true);
    await supabase
      .from("profiles")
      .update({
        full_name: name.trim(),
        bio: bio.trim() || null,
        pronouns: pronouns.trim() || null,
      })
      .eq("id", user.id);
    setSavingProfile(false);
    setProfileSaved(true);
    onUpdated({
      ...user,
      full_name: name.trim(),
      bio: bio.trim() || null,
      pronouns: pronouns.trim() || null,
    });
    setTimeout(() => setProfileSaved(false), 1500);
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

  const uploadImage = async (
    file: File,
    kind: "avatar" | "banner",
    column: "avatar_url" | "banner_url"
  ) => {
    if (!file.type.startsWith("image/")) {
      setUsernameError("Choose an image file.");
      return;
    }
    if (file.size > 4 * 1024 * 1024) {
      setUsernameError("Image must be smaller than 4 MB.");
      return;
    }
    setUploading(kind);
    setUsernameError(null);
    const path = `${user.id}/${kind}`;
    const { error } = await supabase.storage
      .from("avatars")
      .upload(path, file, { upsert: true, contentType: file.type });
    if (error) {
      setUploading(null);
      setUsernameError(error.message);
      return;
    }
    const { data } = supabase.storage.from("avatars").getPublicUrl(path);
    const freshUrl = `${data.publicUrl}?v=${Date.now()}`;
    await supabase
      .from("profiles")
      .update({ [column]: freshUrl })
      .eq("id", user.id);
    setUploading(null);
    onUpdated({ ...user, [column]: freshUrl });
  };

  const pickTheme = (next: ThemePref) => {
    setPref(next);
    window.localStorage.setItem(THEME_KEY, next);
    applyTheme(next);
  };

  const signOut = async () => {
    setSigningOut(true);
    // This browser must stop getting the account's notifications. Capped so sign-out never hangs.
    await Promise.race([
      unregisterPush(supabase).catch(() => {}),
      new Promise((resolve) => setTimeout(resolve, 4000)),
    ]);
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

  const body = (
    <>
      <div className={variant === "modal" ? "max-h-[70vh] overscroll-contain overflow-y-auto" : "grid items-start gap-x-24 md:grid-cols-[minmax(0,1fr)_minmax(0,1fr)]"}>
        <div className="min-w-0">
        {/* Banner + avatar */}
        <div className="relative">
          <button
            onClick={() => bannerFileRef.current?.click()}
            disabled={uploading !== null}
            title="Change banner"
            className={`group relative block ${variant === "page" ? "h-44" : "h-24"} w-full overflow-hidden bg-gradient-to-br from-[#1A88FF] to-[#0055CC]`}
          >
            {user.banner_url && (
              // eslint-disable-next-line @next/next/no-img-element
              <img
                src={user.banner_url}
                alt=""
                referrerPolicy="no-referrer"
                className="h-24 w-full object-cover"
              />
            )}
            <span className="absolute inset-0 flex items-center justify-center gap-1.5 bg-black/0 text-[12px] font-medium text-white/0 transition-all duration-200 group-hover:bg-black/25 group-hover:text-white">
              <ImageIcon size={14} />
              {uploading === "banner" ? "Uploading..." : "Change banner"}
            </span>
          </button>
          <input
            ref={bannerFileRef}
            type="file"
            accept="image/*"
            className="hidden"
            onChange={(e) => {
              const f = e.target.files?.[0];
              if (f) void uploadImage(f, "banner", "banner_url");
              e.target.value = "";
            }}
          />
        </div>

        {/* Avatar overlaps the banner bottom edge, always centered */}
        <div className="relative -mt-9 flex justify-center">
          <div className="relative">
            <Avatar
              src={user.avatar_url}
              name={user.full_name}
              size={76}
              className="ring-4 ring-white dark:ring-[#16181d]"
            />
            <button
              onClick={() => avatarFileRef.current?.click()}
              disabled={uploading !== null}
              title="Change profile photo"
              className="absolute -bottom-1 -right-1 flex h-8 w-8 items-center justify-center rounded-full bg-[#007AFF] text-white shadow-[0_2px_8px_rgba(0,122,255,0.35)] transition-transform duration-150 hover:scale-110 active:scale-90 disabled:opacity-60"
            >
              <Camera size={14} />
            </button>
          </div>
          <input
            ref={avatarFileRef}
            type="file"
            accept="image/*"
            className="hidden"
            onChange={(e) => {
              const f = e.target.files?.[0];
              if (f) void uploadImage(f, "avatar", "avatar_url");
              e.target.value = "";
            }}
          />
        </div>

        <div className="flex flex-col items-center px-5 pb-2 pt-2.5">
          <div className="truncate text-[15px] font-semibold">
            {uploading === "avatar" ? "Uploading..." : user.email}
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
              setProfileSaved(false);
            }}
            placeholder="Your name"
            className="h-10 w-full rounded-2xl border border-black/5 bg-white/70 px-3.5 text-[14px] text-[#1D1D1F] outline-none transition-colors placeholder:text-black/30 focus:border-[#007AFF]/40 dark:border-white/10 dark:bg-white/10 dark:text-white dark:placeholder:text-white/30"
          />

          <label className="mb-1.5 mt-3 block text-[12px] font-medium text-black/50 dark:text-white/50">
            Pronouns
          </label>
          <input
            value={pronouns}
            onChange={(e) => {
              setPronouns(e.target.value);
              setProfileSaved(false);
            }}
            placeholder="they / them, she / her, he / him..."
            maxLength={40}
            className="h-10 w-full rounded-2xl border border-black/5 bg-white/70 px-3.5 text-[14px] text-[#1D1D1F] outline-none transition-colors placeholder:text-black/30 focus:border-[#007AFF]/40 dark:border-white/10 dark:bg-white/10 dark:text-white dark:placeholder:text-white/30"
          />

          <label className="mb-1.5 mt-3 block text-[12px] font-medium text-black/50 dark:text-white/50">
            Bio
          </label>
          <textarea
            value={bio}
            onChange={(e) => {
              setBio(e.target.value);
              setProfileSaved(false);
            }}
            placeholder="A little about you"
            rows={3}
            maxLength={200}
            className="w-full resize-none rounded-2xl border border-black/5 bg-white/70 px-3.5 py-2.5 text-[14px] text-[#1D1D1F] outline-none transition-colors placeholder:text-black/30 focus:border-[#007AFF]/40 dark:border-white/10 dark:bg-white/10 dark:text-white dark:placeholder:text-white/30"
          />
          <div className="mt-0.5 text-right text-[11px] text-black/30 dark:text-white/30">
            {bio.length}/200
          </div>

          <button
            onClick={saveProfile}
            disabled={!dirty || savingProfile}
            className="mt-1.5 h-10 w-full rounded-full bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-[14px] font-medium text-white shadow-[0_2px_10px_rgba(0,122,255,0.30)] transition-all duration-150 hover:scale-[1.01] active:scale-95 disabled:opacity-40"
          >
            {savingProfile ? "Saving..." : profileSaved ? "Saved" : "Save profile"}
          </button>
        </div>

        <div className="px-5 pb-1 pt-3">
          <label className="mb-1.5 block text-[12px] font-medium text-black/50 dark:text-white/50">
            Username{" "}
            {user.username
              ? "(current: @" + user.username + ")"
              : "(not set yet)"}
          </label>
          <div className="flex items-center gap-1.5">
            <span className="text-[14px] text-black/40 dark:text-white/40">@</span>
            <input
              value={usernameInput}
              onChange={(e) =>
                setUsernameInput(
                  e.target.value.toLowerCase().replace(/[^a-z0-9_]/g, "")
                )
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
              className="mt-2 h-10 w-full rounded-full bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-[14px] font-medium text-white shadow-[0_2px_10px_rgba(0,122,255,0.30)] transition-all duration-150 hover:scale-[1.01] active:scale-95 disabled:opacity-40"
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

        <div className="px-5 pb-1 pt-3">
          <button
            type="button"
            onClick={() => setBubbleOpen(true)}
            className="flex h-11 w-full items-center justify-between rounded-full bg-black/5 px-4 text-[14px] font-medium text-[#1D1D1F] transition-all duration-150 hover:scale-[1.01] active:scale-95 dark:bg-white/10 dark:text-white"
          >
            <span>Chat bubble style</span>
            <span className="text-[13px] font-normal text-black/50 dark:text-white/50">
              {findBubbleStyle(user.bubble_style)?.label ?? "Default"}
            </span>
          </button>
        </div>
        {bubbleOpen && (
          <BubbleStyleModal
            userId={user.id}
            current={user.bubble_style ?? null}
            onClose={() => setBubbleOpen(false)}
            onSaved={(key) => onUpdated({ ...user, bubble_style: key })}
          />
        )}
        </div>

        <div className="min-w-0">
        {starredCount > 0 && (
          <div className="px-5 pb-1 pt-4">
            <button
              onClick={() => setShowStarred(true)}
              className="flex h-11 w-full items-center justify-between rounded-full bg-black/5 px-4 text-[14px] font-medium text-[#1D1D1F] transition-all duration-150 hover:scale-[1.01] active:scale-95 dark:bg-white/10 dark:text-white"
            >
              <span className="flex items-center gap-2">
                <Star size={15} className="text-[#007AFF]" />
                Starred messages
              </span>
              <span className="flex items-center gap-1 text-black/45 dark:text-white/45">
                {starredCount}
                <ChevronRight size={15} />
              </span>
            </button>
          </div>
        )}

        <div className="px-5 pb-1 pt-4">
          <div className="flex flex-col gap-2">
            <SettingsRow icon={<Inbox size={15} className="text-[#007AFF]" />} label="Inbox" onClick={() => setShowInbox(true)} />
            <SettingsRow icon={<Ban size={15} className="text-[#007AFF]" />} label="Blocked users" onClick={() => setShowBlocked(true)} />
            <PushRow />
            {isMod && (
              <>
                <SettingsRow icon={<Flag size={15} className="text-[#007AFF]" />} label="Reports" onClick={() => setShowReports(true)} />
                <SettingsRow icon={<Megaphone size={15} className="text-[#007AFF]" />} label="Send announcement" onClick={() => setShowAnnounce(true)} />
              </>
            )}
          </div>
        </div>

        <div className="border-t border-black/5 px-5 py-4 dark:border-white/10">
          <button
            onClick={signOut}
            disabled={signingOut}
            className="flex h-11 w-full items-center justify-center gap-2 rounded-full border border-red-500/20 bg-red-500/10 text-[14px] font-medium text-red-600 transition-all duration-150 hover:scale-[1.01] active:scale-95 disabled:opacity-60 dark:text-red-400"
          >
            <LogOut size={16} />
            {signingOut ? "Signing out..." : "Sign out"}
          </button>
        </div>
        </div>
      </div>
      {showStarred && (
        <StarredModal
          userId={user.id}
          me={user}
          conversations={conversations}
          onClose={() => setShowStarred(false)}
          onOpen={(conversationId, messageId) => {
            setShowStarred(false);
            onClose();
            router.push(
              `/chats?c=${conversationId}&m=${messageId}&t=${Date.now()}`,
              { scroll: false }
            );
          }}
        />
      )}
      {showInbox && <InboxModal userId={user.id} onClose={() => setShowInbox(false)} />}
      {showBlocked && <BlockedUsersModal onClose={() => setShowBlocked(false)} />}
      {showReports && isMod && <ReportsModal onClose={() => setShowReports(false)} />}
      {showAnnounce && isMod && <AnnouncementModal onClose={() => setShowAnnounce(false)} />}
    </>
  );

  if (variant === "page") {
    return (
      <div className="flex h-full min-h-0 w-full animate-[jatext-fade-in_0.2s_ease-out] flex-col">
        <div className="flex w-full items-center justify-between px-12 pb-2 pt-8">
          <h2 className="text-[22px] font-semibold tracking-tight text-[#1D1D1F] dark:text-white">Settings</h2>
          <button
            onClick={onClose}
            title="Close"
            className="flex h-8 w-8 items-center justify-center rounded-full text-black/45 transition-all duration-150 hover:bg-black/5 active:scale-90 dark:text-white/50 dark:hover:bg-white/10"
          >
            <X size={17} />
          </button>
        </div>
        <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain">
          <div className="w-full px-12 pb-12">{body}</div>
        </div>
      </div>
    );
  }

  return (
    <GlassModal title="Settings" onClose={onClose} width={380}>
      {body}
    </GlassModal>
  );
}

// Turns this browser's push notifications on or off. Hidden where the browser can't do push (e.g. iOS Safari outside an installed app).
function PushRow() {
  const supabase = useMemo(() => createClient(), []);
  const [supported, setSupported] = useState(false);
  const [checking, setChecking] = useState(true);
  const [on, setOn] = useState(false);
  const [busy, setBusy] = useState(false);
  const [pushError, setPushError] = useState<string | null>(null);
  const [testing, setTesting] = useState(false);
  const [testMsg, setTestMsg] = useState<string | null>(null);

  // The row shows what is really true in this browser. If permission was granted earlier and the
  // user has not turned notifications off, the subscription is restored here.
  useEffect(() => {
    const supportedNow = pushSupported();
    setSupported(supportedNow);
    if (!supportedNow) return;
    let alive = true;
    void ensurePush(supabase).then((r) => {
      if (!alive) return;
      setOn(r.on);
      setPushError(r.error ?? null);
      setChecking(false);
    });
    return () => {
      alive = false;
    };
  }, [supabase]);

  if (!supported) return null;

  // Pushes to my own devices and reports what each push service answered.
  const sendTest = async () => {
    setTesting(true);
    setTestMsg(null);
    const res = await callNotify(supabase, { test: true });
    setTesting(false);
    if (!res.ok) {
      setTestMsg(`Failed: ${res.error}`);
      return;
    }
    const r = res.data as {
      sent: number;
      devices: number;
      results: { platform: string; status: number; detail: string }[];
    };
    if (r.devices === 0) {
      setTestMsg("No devices registered. Switch Notifications off and on.");
    } else if (r.sent === r.devices) {
      setTestMsg(`Sent to ${r.sent} device${r.sent === 1 ? "" : "s"}. Check your notifications.`);
    } else {
      const reasons = r.results
        .filter((x) => x.status < 200 || x.status >= 300)
        .map((x) => `${x.platform} ${x.status} ${x.detail}`)
        .join(" | ");
      setTestMsg(`Failed: ${reasons}`.slice(0, 220));
    }
  };

  const toggle = async () => {
    if (busy || checking) return;
    setBusy(true);
    setPushError(null);
    try {
      if (on) {
        await disablePush(supabase);
        setOn(false);
      } else {
        const r = await enablePush(supabase, true);
        setOn(r.on);
        setPushError(r.error ?? null);
      }
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <button
        onClick={toggle}
        disabled={busy || checking}
        className="flex h-11 w-full items-center justify-between rounded-full bg-black/5 px-4 text-[14px] font-medium text-[#1D1D1F] transition-all duration-150 hover:scale-[1.01] active:scale-95 disabled:opacity-60 dark:bg-white/10 dark:text-white"
      >
        <span className="flex items-center gap-2">
          <Bell size={15} className="text-[#007AFF]" />
          Notifications
        </span>
        <span className={`text-[13px] ${on ? "text-[#31D158]" : "text-black/45 dark:text-white/45"}`}>
          {checking ? "Checking…" : busy ? "Working…" : on ? "On" : "Off"}
        </span>
      </button>
      {pushError && (
        <p className="px-4 text-[12px] text-[#FF3B30]">{pushError}</p>
      )}
      {on && (
        <button
          onClick={sendTest}
          disabled={testing}
          className="flex min-h-11 w-full items-center justify-between rounded-full bg-black/5 px-4 py-2 text-left text-[13px] font-medium text-[#1D1D1F] transition-all duration-150 hover:scale-[1.01] active:scale-95 disabled:opacity-60 dark:bg-white/10 dark:text-white"
        >
          <span>{testing ? "Sending test…" : "Send test notification"}</span>
          {testMsg && <span className="ml-3 max-w-[60%] text-right text-[12px] text-black/55 dark:text-white/60">{testMsg}</span>}
        </button>
      )}
    </>
  );
}

function SettingsRow({ icon, label, onClick }: { icon: ReactNode; label: string; onClick: () => void }) {
  return (
    <button
      onClick={onClick}
      className="flex h-11 w-full items-center justify-between rounded-full bg-black/5 px-4 text-[14px] font-medium text-[#1D1D1F] transition-all duration-150 hover:scale-[1.01] active:scale-95 dark:bg-white/10 dark:text-white"
    >
      <span className="flex items-center gap-2">
        {icon}
        {label}
      </span>
      <ChevronRight size={15} className="text-black/45 dark:text-white/45" />
    </button>
  );
}
