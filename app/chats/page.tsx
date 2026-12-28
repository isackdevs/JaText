import { redirect } from "next/navigation";
import { Suspense } from "react";
import { createClient } from "@/utils/supabase/server";
import ChatApp from "@/components/ChatApp";
import type { Conversation, UserInfo } from "@/types";

export const runtime = "edge";
export const dynamic = "force-dynamic";

export default async function ChatsPage() {
  const supabase = createClient();
  const {
    data: { user },
  } = await supabase.auth.getUser();

  if (!user) redirect("/login");

  // Own profile (with a fallback for users created before the trigger existed).
  let { data: profile } = await supabase
    .from("profiles")
    .select("id, full_name, email, avatar_url")
    .eq("id", user.id)
    .maybeSingle();

  if (!profile) {
    const meta = (user.user_metadata ?? {}) as Record<string, string>;
    const fallback = {
      id: user.id,
      full_name: meta.full_name ?? meta.name ?? "",
      email: user.email ?? "",
      avatar_url: meta.avatar_url ?? meta.picture ?? "",
    };
    await supabase.from("profiles").upsert(fallback);
    profile = fallback;
  }

  // Every participant row of conversations I belong to (RLS scopes this).
  const { data: participantRows } = await supabase
    .from("conversation_participants")
    .select("conversation_id, user_id");

  const rows = participantRows ?? [];
  const convIds = Array.from(
    new Set(rows.map((r) => r.conversation_id))
  );

  const conversations: Conversation[] = [];

  if (convIds.length > 0) {
    const [convRes, msgRes, profRes] = await Promise.all([
      supabase.from("conversations").select("id, last_message_at").in("id", convIds),
      supabase
        .from("messages")
        .select("conversation_id, sender_id, content, created_at")
        .in("conversation_id", convIds)
        .order("created_at", { ascending: false })
        .limit(500),
      supabase
        .from("profiles")
        .select("id, full_name, email, avatar_url")
        .in(
          "id",
          Array.from(
            new Set(
              rows.filter((r) => r.user_id !== user.id).map((r) => r.user_id)
            )
          )
        ),
    ]);

    const profMap = new Map(
      (profRes.data ?? []).map((p) => [p.id, p])
    );

    const lastMap = new Map<
      string,
      { sender_id: string; content: string; created_at: string }
    >();
    for (const m of msgRes.data ?? []) {
      if (!lastMap.has(m.conversation_id)) {
        lastMap.set(m.conversation_id, {
          sender_id: m.sender_id,
          content: m.content,
          created_at: m.created_at,
        });
      }
    }

    for (const id of convIds) {
      const otherRow = rows.find(
        (r) => r.conversation_id === id && r.user_id !== user.id
      );
      if (!otherRow) continue;
      const other = profMap.get(otherRow.user_id);
      const conv = (convRes.data ?? []).find((c) => c.id === id);
      const last = lastMap.get(id);
      conversations.push({
        id,
        last_message_at:
          conv?.last_message_at ??
          last?.created_at ??
          new Date().toISOString(),
        other: {
          id: otherRow.user_id,
          full_name: other?.full_name ?? null,
          email: other?.email ?? null,
          avatar_url: other?.avatar_url ?? null,
        },
        lastMessage: last ?? null,
      });
    }

    conversations.sort(
      (a, b) =>
        new Date(b.last_message_at).getTime() -
        new Date(a.last_message_at).getTime()
    );
  }

  const userInfo: UserInfo = {
    id: user.id,
    full_name:
      profile.full_name ||
      (user.email ? user.email.split("@")[0] : "") ||
      "Me",
    email: profile.email || user.email || "",
    avatar_url: profile.avatar_url,
  };

  return (
    <Suspense fallback={<div className="h-dvh" />}>
      <ChatApp user={userInfo} initialConversations={conversations} />
    </Suspense>
  );
}
