import { redirect } from "next/navigation";
import { createClient } from "@/utils/supabase/server";

export const runtime = "edge";
export const dynamic = "force-dynamic";

export default async function Home() {
  const supabase = createClient();
  const {
    data: { user },
  } = await supabase.auth.getUser();

  redirect(user ? "/chats" : "/login");
}
