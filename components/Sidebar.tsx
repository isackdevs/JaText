"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { LogOut, Search, SquarePen } from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import Avatar from "@/components/Avatar";
import { displayName, sidebarStamp } from "@/utils/format";
import type { Conversation, Profile, UserInfo } from "@/types";

export default function Sidebar({
  user,
  conversations,
  activeId,
  mobileVisible,
  onSelect,
  onCreate,
}: {
  user: UserInfo;
  conversations: Conversation[];
  activeId: string | null;
  mobileVisible: boolean;
  onSelect: (id: string) => void;
  onCreate: (id: string, profile: Profile) => void;
}) {
  const supabase = useMemo(() => createClient(), []);
  const router = useRouter();
  const [query, setQuery] = useState("");
  const [results, setResults] = useState<Profile[]>([]);
  const searchRef = useRef<HTMLInputElement>(null);

  // Search registered users by name or email to start a new chat.
  useEffect(() => {
    const q = query.trim();
    if (q.length === 0) {
      setResults([]);
      return;
    }
    let cancelled = false;
    const t = setTimeout(async () => {
      const { data } = await supabase
        .from("profiles")
        .select("id, full_name, email, avatar_url")
        .or(`full_name.ilike.%${q}%,email.ilike.%${q}%`)
        .neq("id", user.id)
        .limit(8);
      if (!cancelled) setResults((data ?? []) as Profile[]);
    }, 150);
    return () => {
      cancelled = true;
      clearTimeout(t);
    };
  }, [query, supabase, user.id]);

  const q = query.trim().toLowerCase();
  const filteredConversations = q
    ? conversations.filter((c) =>
        displayName(c.other).toLowerCase().includes(q)
      )
    : conversations;

  const startChat = async (profile: Profile) => {
    const { data } = await supabase.rpc("get_or_create_conversation", {
      other_user: profile.id,
    });
    if (!data) return;
    setQuery("");
    setResults([]);
    onCreate(String(data), profile);
  };

  const signOut = async () => {
    await supabase.auth.signOut();
    router.replace("/login");
    router.refresh();
  };

  return (
    <aside
      className={`${mobileVisible ? "flex" : "hidden md:flex"} w-full shrink-0 flex-col border-r border-white/70 bg-white/65 shadow-[inset_0_1px_0_rgba(255,255,255,0.9),0_8px_32px_rgba(0,0,0,0.06)] backdrop-blur-2xl md:w-[330px]`}
    >
      <div className="flex items-center gap-2 px-3.5 pb-2 pt-4">
        <div className="relative flex-1">
          <Search
            size={15}
            className="absolute left-3 top-1/2 -translate-y-1/2 text-black/35"
          />
          <input
            ref={searchRef}
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search"
            className="h-9 w-full rounded-full bg-black/5 pl-9 pr-3 text-[14px] text-[#1D1D1F] outline-none backdrop-blur-md transition-colors placeholder:text-black/35 focus:bg-black/10"
          />
        </div>
        <button
          onClick={() => searchRef.current?.focus()}
          title="New chat"
          className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-black/5 text-black/60 transition-colors hover:bg-black/10"
        >
          <SquarePen size={17} />
        </button>
      </div>

      <div className="flex-1 space-y-0.5 overflow-y-auto px-2.5 py-2">
        {filteredConversations.map((c) => {
          const active = c.id === activeId;
          return (
            <button
              key={c.id}
              onClick={() => onSelect(c.id)}
              className={`flex w-full items-center gap-3 rounded-2xl px-2.5 py-2 text-left transition-colors ${
                active
                  ? "bg-[#007AFF] shadow-sm"
                  : "text-[#1D1D1F] hover:bg-black/5"
              }`}
            >
              <Avatar
                src={c.other.avatar_url}
                name={displayName(c.other)}
                size={40}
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
                    active ? "text-white/85" : "text-black/45"
                  }`}
                >
                  {c.lastMessage ? c.lastMessage.content : "No messages yet"}
                </div>
              </div>
              <div
                suppressHydrationWarning
                className={`shrink-0 text-[11px] ${
                  active ? "text-white/80" : "text-black/35"
                }`}
              >
                {c.lastMessage ? sidebarStamp(c.lastMessage.created_at) : ""}
              </div>
            </button>
          );
        })}

        {q && results.length > 0 && (
          <div className="pt-2">
            <div className="px-2.5 pb-1 text-[11px] font-semibold uppercase tracking-wide text-black/35">
              Start new chat
            </div>
            {results.map((p) => (
              <button
                key={p.id}
                onClick={() => startChat(p)}
                className="flex w-full items-center gap-3 rounded-2xl px-2.5 py-2 text-left transition-colors hover:bg-black/5"
              >
                <Avatar
                  src={p.avatar_url}
                  name={displayName(p)}
                  size={40}
                />
                <div className="min-w-0 flex-1">
                  <div className="truncate text-[15px] font-semibold">
                    {displayName(p)}
                  </div>
                  <div className="truncate text-[13px] text-black/45">
                    {p.email || ""}
                  </div>
                </div>
              </button>
            ))}
          </div>
        )}

        {q && results.length === 0 && filteredConversations.length === 0 && (
          <div className="px-3 py-6 text-center text-[13px] text-black/35">
            No matches for &ldquo;{query.trim()}&rdquo;
          </div>
        )}
      </div>

      <div className="flex items-center gap-2.5 border-t border-black/5 px-3.5 py-2.5">
        <Avatar src={user.avatar_url} name={user.full_name} size={30} />
        <div className="min-w-0 flex-1">
          <div className="truncate text-[13px] font-medium">
            {user.full_name}
          </div>
          <div className="truncate text-[11px] text-black/40">{user.email}</div>
        </div>
        <button
          onClick={signOut}
          title="Sign out"
          className="flex h-8 w-8 items-center justify-center rounded-full text-black/50 transition-colors hover:bg-black/5"
        >
          <LogOut size={15} />
        </button>
      </div>
    </aside>
  );
}
