"use client";

import { useState } from "react";
import { MessageCircle } from "lucide-react";
import Avatar from "@/components/Avatar";
import GlassModal from "@/components/GlassModal";
import { displayName, handle } from "@/utils/format";
import type { Profile } from "@/types";

export default function ProfileModal({
  profile,
  canMessage,
  onMessage,
  onClose,
}: {
  profile: Profile;
  canMessage: boolean;
  onMessage?: (p: Profile) => void;
  onClose: () => void;
}) {
  const [busy, setBusy] = useState(false);
  const name = displayName(profile);

  return (
    <GlassModal title="Profile" onClose={onClose} width={380}>
      {(close) => (
        <div className="max-h-[70vh] overflow-y-auto">
          <div className="relative">
            <div className="h-28 w-full bg-gradient-to-br from-[#1A88FF] to-[#0055CC]">
              {profile.banner_url && (
                // eslint-disable-next-line @next/next/no-img-element
                <img
                  src={profile.banner_url}
                  alt=""
                  referrerPolicy="no-referrer"
                  className="h-28 w-full animate-[jatext-fade-in_0.3s_ease-out] object-cover"
                />
              )}
            </div>
            <div className="absolute inset-x-0 -top-10 flex justify-center">
              <Avatar
                src={profile.avatar_url}
                name={name}
                size={84}
                className="ring-4 ring-white dark:ring-[#16181d]"
              />
            </div>
          </div>

          <div className="flex flex-col items-center px-5 pb-2 pt-11 text-center">
            <div className="text-[19px] font-bold">{name}</div>
            <div className="mt-0.5 text-[14px] font-medium text-[#007AFF] dark:text-[#6EB8FF]">
              {handle(profile) || "\u00A0"}
            </div>
            {profile.pronouns && (
              <div className="mt-2 rounded-full bg-black/5 px-3 py-1 text-[12px] font-medium text-black/55 dark:bg-white/10 dark:text-white/55">
                {profile.pronouns}
              </div>
            )}
            {profile.bio && (
              <p className="mt-3 whitespace-pre-wrap break-words text-[14px] leading-relaxed text-black/65 dark:text-white/65">
                {profile.bio}
              </p>
            )}
            {!profile.bio && (
              <p className="mt-3 text-[13px] italic text-black/30 dark:text-white/30">
                No bio yet
              </p>
            )}
          </div>

          {canMessage && onMessage && (
            <div className="border-t border-black/5 px-5 py-4 dark:border-white/10">
              <button
                onClick={() => {
                  setBusy(true);
                  onMessage(profile);
                  close();
                }}
                disabled={busy}
                className="flex h-11 w-full items-center justify-center gap-2 rounded-full bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-[14px] font-medium text-white shadow-[0_2px_10px_rgba(0,122,255,0.30)] transition-transform duration-150 hover:scale-[1.02] active:scale-95 disabled:opacity-60"
              >
                <MessageCircle size={16} />
                Message
              </button>
            </div>
          )}
        </div>
      )}
    </GlassModal>
  );
}
