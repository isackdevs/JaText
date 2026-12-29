import type { createClient } from "@/utils/supabase/client";

export interface StarredItem {
  id: string;
  conversation_id: string;
  sender_id: string;
  content: string;
  created_at: string;
  starred_at: string;
}

type Supabase = ReturnType<typeof createClient>;

/**
 * My starred messages, newest star first. A message that was unsent for everyone
 * is gone from the database (its star goes with it), and one I unsent for myself
 * is dropped here, so neither shows up.
 */
export async function loadStarred(
  supabase: Supabase,
  userId: string
): Promise<StarredItem[]> {
  const { data: stars } = await supabase
    .from("message_stars")
    .select("message_id, created_at")
    .eq("user_id", userId)
    .order("created_at", { ascending: false });
  const starRows = (stars ?? []) as { message_id: string; created_at: string }[];
  if (starRows.length === 0) return [];

  const ids = starRows.map((s) => s.message_id);
  const [{ data: msgs }, { data: hides }] = await Promise.all([
    supabase
      .from("messages")
      .select("id, conversation_id, sender_id, content, created_at")
      .in("id", ids),
    supabase.from("message_hides").select("message_id").in("message_id", ids),
  ]);

  const hidden = new Set((hides ?? []).map((h) => h.message_id as string));
  const byId = new Map(
    (msgs ?? []).map((m) => [m.id as string, m as Omit<StarredItem, "starred_at">])
  );

  return starRows.flatMap((s) => {
    const m = byId.get(s.message_id);
    if (!m || hidden.has(s.message_id)) return [];
    return [{ ...m, starred_at: s.created_at }];
  });
}
