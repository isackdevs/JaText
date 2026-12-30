import { createBrowserClient } from "@supabase/ssr";

// Fallbacks are the public project URL and anon key (safe to expose; RLS
// protects all data server-side). Setting the NEXT_PUBLIC_ env vars overrides
// them, which is the recommended way to configure deployments.
export const SUPABASE_URL =
  process.env.NEXT_PUBLIC_SUPABASE_URL ?? "https://nhkiigaccmglmhondghp.supabase.co";
export const SUPABASE_ANON_KEY =
  process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY ??
  "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Im5oa2lpZ2FjY21nbG1ob25kZ2hwIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTg0NTEwMjgsImV4cCI6MjExNDAyNzAyOH0.hs9R9-e4RNImrTwYys3wg7VlrJTsgBpeNGDnGoF8_3c";

export function createClient() {
  return createBrowserClient(SUPABASE_URL, SUPABASE_ANON_KEY);
}
