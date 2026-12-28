"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { MessageCircle } from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import Sidebar from "@/components/Sidebar";
import ChatWindow from "@/components/ChatWindow";
import type { ChatMessage, Conversation, Profile, UserInfo } from "@/types";

function EmptyState() {
  return (
    <div className="hidden h-full w-full items-center justify-center md:flex">
      <div className="text-center">
        <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-2xl bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-white shadow-[0_2px_10px_rgba(0,122,255,0.35)]">
          <MessageCircle size={26} />
        </div>
        <div className="mt-4 text-[15px] font-semibold text-black/60">
          Your conversations
        </div>
        <div className="mt-1 max-w-[240px] text-[13px] text-black/40">
          Pick a chat on the left, or search for someone to start texting.
        </div>
      </div>
    </div>
  );
}

export default function ChatApp({
  user,
  initialConversations,
}: {
  user: UserInfo;
  initialConversations: Conversation[];
}) {
  const supabase = useMemo(() => createClient(), []);
  const router = useRouter();
  const searchParams = useSearchParams();
  const activeId = searchParams.get("c");
  const [conversations, setConversations] =
    useState<Conversation[]>(initialConversations);

  // Sidebar previews stay live: any new message updates the row and re-sorts.
  useEffect(() => {
    const channel = supabase
      .channel("sidebar-messages")
      .on(
        "postgres_changes",
        { event: "INSERT", schema: "public", table: "messages" },
        (payload) => {
          const m = payload.new as ChatMessage;
          setConversations((prev) => {
            const next = prev.map((c) =>
              c.id === m.conversation_id
                ? {
                    ...c,
                    last_message_at: m.created_at,
                    lastMessage: {
                      sender_id: m.sender_id,
                      content: m.content,
                      created_at: m.created_at,
                    },
                  }
                : c
            );
            next.sort(
              (a, b) =>
                new Date(b.last_message_at).getTime() -
                new Date(a.last_message_at).getTime()
            );
            return next;
          });
        }
      )
      .subscribe();

    return () => {
      supabase.removeChannel(channel);
    };
  }, [supabase]);

  const select = useCallback(
    (id: string | null) => {
      router.push(id ? `/chats?c=${id}` : "/chats", { scroll: false });
    },
    [router]
  );

  const onCreate = useCallback(
    (id: string, profile: Profile) => {
      setConversations((prev) => {
        if (prev.some((c) => c.id === id)) return prev;
        const next = [
          {
            id,
            last_message_at: new Date().toISOString(),
            other: profile,
            lastMessage: null,
          },
          ...prev,
        ];
        return next;
      });
      select(id);
    },
    [select]
  );

  const activeConversation = conversations.find((c) => c.id === activeId);

  return (
    <div className="flex h-dvh overflow-hidden">
      <div className="pointer-events-none fixed inset-0">
        <div className="absolute -left-32 -top-32 h-96 w-96 rounded-full bg-blue-300/25 blur-3xl" />
        <div className="absolute right-0 top-1/3 h-[26rem] w-[26rem] rounded-full bg-cyan-200/25 blur-3xl" />
        <div className="absolute -bottom-24 left-1/3 h-80 w-80 rounded-full bg-sky-200/25 blur-3xl" />
      </div>

      <Sidebar
        user={user}
        conversations={conversations}
        activeId={activeId}
        mobileVisible={!activeId}
        onSelect={(id) => select(id)}
        onCreate={onCreate}
      />

      <section
        className={`relative min-w-0 flex-1 ${activeId ? "flex" : "hidden md:flex"}`}
      >
        {activeConversation ? (
          <ChatWindow
            key={activeConversation.id}
            user={user}
            conversation={activeConversation}
            onBack={() => select(null)}
          />
        ) : (
          <EmptyState />
        )}
      </section>
    </div>
  );
}
