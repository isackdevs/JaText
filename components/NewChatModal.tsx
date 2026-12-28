"use client";

import { useEffect, useRef, useState } from "react";
import { Search, X } from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import Avatar from "@/components/Avatar";
import { displayName } from "@/utils/format";
import type { Profile } from "@/types";

export default function NewChatModal({
  myId,
  onClose,
  onCreated,
}: {
  myId: string;
  onClose: () => void;
  onCreated: (id: string, profile: Profile) => void;
}) {
  const supabase = useRef(createClient()).current;
  const [query, setQuery] = useState("");
  const [results, setResults] = useState<Profile[]>([]);
  const [searching, setSearching] = useState(false);
  const [starting, setStarting] = useState<string | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    inputRef.current?.focus();
  }, []);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") onClose();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onClose]);

  // Find registered users by name or email.
  useEffect(() => {
    const q = query.trim();
    if (q.length === 0) {
      setResults([]);
      setSearching(false);
      return;
    }
    setSearching(true);
    const t = setTimeout(async () => {
      const { data } = await supabase
        .from("profiles")
        .select("id, full_name, email, avatar_url")
        .or(`full_name.ilike.%${q}%,email.ilike.%${q}%`)
        .neq("id", myId)
        .limit(12);
      setResults((data ?? []) as Profile[]);
      setSearching(false);
    }, 150);
    return () => clearTimeout(t);
  }, [query, supabase, myId]);

  const startChat = async (profile: Profile) => {
    setStarting(profile.id);
    const { data } = await supabase.rpc("get_or_create_conversation", {
      other_user: profile.id,
    });
    setStarting(null);
    if (!data) return;
    onCreated(String(data), profile);
    onClose();
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/20 px-4 backdrop-blur-sm"
      onClick={onClose}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        className="w-full max-w-[420px] overflow-hidden rounded-3xl border border-white/80 bg-white/80 shadow-[inset_0_1px_0_rgba(255,255,255,0.9),0_24px_64px_rgba(0,0,0,0.18)] backdrop-blur-2xl"
      >
        <div className="flex items-center justify-between px-5 pb-1 pt-4">
          <h2 className="text-[17px] font-semibold">New chat</h2>
          <button
            onClick={onClose}
            title="Close"
            className="flex h-8 w-8 items-center justify-center rounded-full text-black/45 transition-colors hover:bg-black/5"
          >
            <X size={17} />
          </button>
        </div>
        <p className="px-5 text-[13px] text-black/45">
          Search for someone by name or email to start texting.
        </p>

        <div className="px-5 pt-3">
          <div className="relative">
            <Search
              size={15}
              className="absolute left-3 top-1/2 -translate-y-1/2 text-black/35"
            />
            <input
              ref={inputRef}
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search people"
              className="h-10 w-full rounded-full bg-black/5 pl-9 pr-3 text-[14px] outline-none transition-colors placeholder:text-black/35 focus:bg-black/10"
            />
          </div>
        </div>

        <div className="max-h-[320px] overflow-y-auto px-2.5 py-2.5">
          {query.trim() === "" && (
            <div className="px-2.5 py-8 text-center text-[13px] text-black/35">
              Start typing to find people on JaText.
            </div>
          )}
          {searching && query.trim() !== "" && (
            <div className="px-2.5 py-8 text-center text-[13px] text-black/35">
              Searching...
            </div>
          )}
          {!searching && query.trim() !== "" && results.length === 0 && (
            <div className="px-2.5 py-8 text-center text-[13px] text-black/35">
              No people found for &ldquo;{query.trim()}&rdquo;
            </div>
          )}
          {results.map((p) => (
            <button
              key={p.id}
              onClick={() => startChat(p)}
              disabled={starting === p.id}
              className="flex w-full items-center gap-3 rounded-2xl px-2.5 py-2 text-left transition-colors hover:bg-black/5 disabled:opacity-60"
            >
              <Avatar src={p.avatar_url} name={displayName(p)} size={40} />
              <div className="min-w-0 flex-1">
                <div className="truncate text-[15px] font-semibold">
                  {displayName(p)}
                </div>
                <div className="truncate text-[13px] text-black/45">
                  {p.email || ""}
                </div>
              </div>
              {starting === p.id && (
                <span className="shrink-0 text-[12px] text-black/40">
                  Opening...
                </span>
              )}
            </button>
          ))}
        </div>
      </div>
    </div>
  );
}
