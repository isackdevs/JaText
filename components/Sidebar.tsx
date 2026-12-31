"use client";

import { useEffect, useMemo, useState, type ReactNode } from "react";
import { DRAFT_EVENT, getDraft } from "@/components/drafts";
import {
  Image as ImageIcon,
  MessageSquareText,
  Phone,
  Search,
  SquarePen,
  Users,
} from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import Avatar from "@/components/Avatar";
import PeopleModal from "@/components/PeopleModal";
import { useInboxUnread } from "@/utils/inbox";
import { displayName, handle, sidebarStamp } from "@/utils/format";
import type { Conversation, Profile, UserInfo } from "@/types";

export default function Sidebar({
  user,
  conversations,
  activeId,
  mobileVisible,
  requestCount,
  onSelect,
  onCreate,
  onProfileUpdated,
  onOpenSettings,
}: {
  user: UserInfo;
  conversations: Conversation[];
  activeId: string | null;
  mobileVisible: boolean;
  requestCount: number;
  onSelect: (id: string) => void;
  onCreate: (id: string, profile: Profile) => void;
  onProfileUpdated: (u: UserInfo) => void;
  onOpenSettings: () => void;
}) {
  const supabase = useMemo(() => createClient(), []);
  // Re-render when a draft changes, so the list shows the latest "Draft: ..." line.
  const [, setDraftTick] = useState(0);
  useEffect(() => {
    const bump = () => setDraftTick((n) => n + 1);
    window.addEventListener(DRAFT_EVENT, bump);
    return () => window.removeEventListener(DRAFT_EVENT, bump);
  }, []);
  const [query, setQuery] = useState("");
  const [showPeople, setShowPeople] = useState(false);
  const inboxUnread = useInboxUnread(user.id);

  const q = query.trim().toLowerCase();
  const filteredConversations = q
    ? conversations.filter(
        (c) =>
          displayName(c.other).toLowerCase().includes(q) ||
          (c.other.username ?? "").toLowerCase().includes(q)
      )
    : conversations;

  return (
    <>
    {/* Desktop icon rail, left of the chat list. Chats is live; the rest are placeholders. */}
    <nav className="hidden w-[68px] shrink-0 flex-col items-center gap-2 border-r border-white/70 bg-white/65 pb-[max(1.25rem,env(safe-area-inset-bottom))] pt-[max(2.75rem,env(safe-area-inset-top))] shadow-[inset_0_1px_0_rgba(255,255,255,0.9),0_8px_32px_rgba(0,0,0,0.06)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#101216]/75 dark:shadow-[inset_0_1px_0_rgba(255,255,255,0.05),0_8px_32px_rgba(0,0,0,0.45)] md:flex">
      <RailButton label="Chats" icon={<MessageSquareText size={20} />} active />
      <RailButton label="Calls" icon={<Phone size={20} />} soon />
      <RailButton label="Communities" icon={<StatusIcon size={20} />} soon />
      <RailButton label="People" icon={<Users size={20} />} soon />
      <div className="my-1.5 h-px w-7 bg-black/10 dark:bg-white/10" />
      <div className="mt-auto" />
      <RailButton label="Media" icon={<ImageIcon size={20} />} soon />
      {/* Profile picture: opens Settings. Carries the unread glow from the old footer. */}
      <button
        type="button"
        onClick={onOpenSettings}
        title="Settings"
        className="relative flex h-11 w-11 items-center justify-center rounded-full transition-transform duration-150 active:scale-95"
      >
        <Avatar src={user.avatar_url} name={user.full_name} size={36} />
        <span
          aria-hidden
          className={`pointer-events-none absolute right-0.5 top-0.5 h-2.5 w-2.5 rounded-full bg-red-500 shadow-[0_0_0_2px_rgba(255,255,255,0.9),0_0_8px_3px_rgba(239,68,68,0.65)] transition-[transform,opacity] duration-200 ease-out dark:shadow-[0_0_0_2px_#101216,0_0_8px_3px_rgba(239,68,68,0.65)] ${
            inboxUnread > 0 ? "scale-100 opacity-100" : "scale-0 opacity-0"
          }`}
        />
      </button>
    </nav>

    <aside
      className={`${mobileVisible ? "flex" : "hidden md:flex"} w-full shrink-0 flex-col border-r border-white/70 bg-white/65 shadow-[inset_0_1px_0_rgba(255,255,255,0.9),0_8px_32px_rgba(0,0,0,0.06)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#101216]/75 dark:shadow-[inset_0_1px_0_rgba(255,255,255,0.05),0_8px_32px_rgba(0,0,0,0.45)] md:w-[360px]`}
    >
      <h2 className="hidden h-11 items-center px-5 text-[30px] font-semibold leading-9 tracking-tight text-[#1D1D1F] md:mt-[2.75rem] md:flex dark:text-white">
        Chats
      </h2>

      <div className="flex items-center gap-2 px-3.5 pb-2 pt-[max(2.75rem,env(safe-area-inset-top))] md:pt-2">
        <div className="relative flex-1">
          <Search
            size={15}
            className="absolute left-3 top-1/2 -translate-y-1/2 text-black/35 dark:text-white/35"
          />
          <input
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search"
            className="h-9 w-full rounded-full bg-black/5 pl-9 pr-3 text-[14px] text-[#1D1D1F] outline-none backdrop-blur-md transition-colors placeholder:text-black/35 focus:bg-black/10 dark:bg-white/10 dark:text-white dark:placeholder:text-white/30 dark:focus:bg-white/15"
          />
        </div>
        <button
          onClick={() => setShowPeople(true)}
          title="People: friends, add, requests"
          className="relative flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-black/5 text-black/60 transition-colors hover:bg-black/10 dark:bg-white/10 dark:text-white/70 dark:hover:bg-white/20"
        >
          <SquarePen size={17} />
          {requestCount > 0 && (
            <span className="absolute -right-0.5 -top-0.5 flex h-4 min-w-4 items-center justify-center rounded-full bg-red-500 px-1 text-[10px] font-bold text-white">
              {requestCount}
            </span>
          )}
        </button>
      </div>

      <div className="flex-1 overscroll-contain space-y-0.5 overflow-y-auto px-2.5 py-2">
        {filteredConversations.map((c) => {
          const active = c.id === activeId;
          return (
            <button
              key={c.id}
              onClick={() => onSelect(c.id)}
              className={`flex w-full items-center gap-3 rounded-2xl px-2.5 py-2 text-left transition-all duration-200 ${
                active
                  ? "bg-[#007AFF] shadow-sm"
                  : "text-[#1D1D1F] hover:bg-black/5 dark:text-white dark:hover:bg-white/10"
              }`}
            >
              <Avatar
                src={c.other.avatar_url}
                name={displayName(c.other)}
                size={40}
                presenceId={c.other.id}
                className={active ? "ring-2 ring-white/60" : ""}
              />
              <div className="min-w-0 flex-1">
                <div
                  className={`truncate text-[15px] font-semibold ${
                    active ? "text-white" : ""
                  }`}
                >
                  {displayName(c.other)}
                </div>
                <div
                  className={`truncate text-[13px] ${
                    active ? "text-white/85" : "text-black/45 dark:text-white/45"
                  }`}
                >
                  {(() => {
                    const draft = getDraft(c.id);
                    if (draft) {
                      return (
                        <>
                          <span className="font-medium text-red-500">Draft: </span>
                          {draft}
                        </>
                      );
                    }
                    return c.lastMessage ? c.lastMessage.content : "No messages yet";
                  })()}
                </div>
              </div>
              <div
                suppressHydrationWarning
                className={`shrink-0 text-[11px] ${
                  active ? "text-white/80" : "text-black/35 dark:text-white/35"
                }`}
              >
                {c.lastMessage ? sidebarStamp(c.lastMessage.created_at) : ""}
              </div>
            </button>
          );
        })}

        {q && filteredConversations.length === 0 && (
          <div className="px-3 py-6 text-center text-[13px] text-black/35 dark:text-white/35">
            No chats match &ldquo;{query.trim()}&rdquo;. Use the pencil button
            above to find people.
          </div>
        )}
      </div>

      {showPeople && (
        <PeopleModal
          myId={user.id}
          onClose={() => setShowPeople(false)}
          onOpenChat={onCreate}
        />
      )}

    </aside>
    </>
  );
}

/**
 * Status icon for the rail: an outer ring broken into three arcs, around a small inner ring.
 * Drawn to match the reference icon. Uses currentColor, so it follows the rail colors.
 */
function StatusIcon({ size = 20 }: { size?: number }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={1.8}
      strokeLinecap="round"
      aria-hidden
    >
      <circle cx="12" cy="12" r="8.6" strokeDasharray="14 3.5" transform="rotate(-60 12 12)" />
      <circle cx="12" cy="12" r="3.4" />
    </svg>
  );
}

/** One icon in the desktop rail. Placeholders show "coming soon" and do nothing yet. */
function RailButton({
  label,
  icon,
  active = false,
  soon = false,
}: {
  label: string;
  icon: ReactNode;
  active?: boolean;
  soon?: boolean;
}) {
  return (
    <button
      type="button"
      title={soon ? `${label} (coming soon)` : label}
      aria-label={label}
      aria-current={active ? "page" : undefined}
      className={`flex h-11 w-11 items-center justify-center rounded-full transition-[transform,background-color,color] duration-150 active:scale-95 ${
        active
          ? "bg-black/5 text-[#1D1D1F] dark:bg-white/10 dark:text-white"
          : soon
            ? "text-black/30 dark:text-white/30"
            : "text-black/60 hover:bg-black/5 dark:text-white/60 dark:hover:bg-white/10"
      }`}
    >
      {icon}
    </button>
  );
}
