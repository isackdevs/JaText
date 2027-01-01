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
    <GlassModal title="Profile" onClose={onClose} width={480}>
      {(close) => (
        <div className="max-h-[76vh] overscroll-contain overflow-y-auto">
          {/* Banner */}
          <div className="h-32 w-full bg-gradient-to-br from-[#1A88FF] to-[#0055CC]">
            {profile.banner_url && (
              // eslint-disable-next-line @next/next/no-img-element
              <img
                src={profile.banner_url}
                alt=""
                referrerPolicy="no-referrer"
                className="h-32 w-full animate-[jatext-fade-in_0.3s_ease-out] object-cover"
              />
            )}
          </div>

          {/* Avatar overlaps the banner bottom edge, always centered */}
          <div className="-mt-12 flex flex-col items-center px-7 pb-6">
            <Avatar
              src={profile.avatar_url}
              name={name}
              size={96}
              presenceId={profile.id}
              className="ring-4 ring-white dark:ring-[#16181d]"
            />

            <h3 className="mt-3 text-center text-[21px] font-bold leading-tight">
              {name}
            </h3>

            {handle(profile) && (
              <div className="mt-1.5 rounded-full bg-[#007AFF]/10 px-3.5 py-1 text-[14px] font-semibold text-[#007AFF] dark:bg-[#007AFF]/25 dark:text-[#6EB8FF]">
                {handle(profile)}
              </div>
            )}

            {profile.pronouns && (
              <div className="mt-2 rounded-full bg-black/5 px-3.5 py-1 text-[12px] font-medium text-black/55 dark:bg-white/10 dark:text-white/55">
                {profile.pronouns}
              </div>
            )}

            <p
              className={`mt-3 w-full text-center text-[14px] leading-relaxed ${
                profile.bio
                  ? "whitespace-pre-wrap break-words text-black/70 dark:text-white/70"
                  : "italic text-black/30 dark:text-white/30"
              }`}
            >
              {profile.bio || "No bio yet"}
            </p>

            {canMessage && onMessage && (
              <button
                onClick={() => {
                  setBusy(true);
                  onMessage(profile);
                  close();
                }}
                disabled={busy}
                className="mt-5 flex h-11 w-full items-center justify-center gap-2 rounded-full bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-[14px] font-medium text-white shadow-[0_2px_10px_rgba(0,122,255,0.30)] transition-transform duration-150 hover:scale-[1.02] active:scale-95 disabled:opacity-60"
              >
                <MessageCircle size={16} />
                Message
              </button>
            )}
          </div>
        </div>
      )}
    </GlassModal>
  );
}
