"use client";

import { useEffect, useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import { MessageCircle } from "lucide-react";
import { createClient } from "@/utils/supabase/client";

function GoogleIcon() {
  return (
    <svg viewBox="0 0 24 24" className="h-4 w-4" aria-hidden="true">
      <path
        fill="#4285F4"
        d="M23.49 12.27c0-.79-.07-1.54-.19-2.27H12v4.51h6.47c-.29 1.48-1.14 2.73-2.4 3.58v3h3.86c2.26-2.09 3.56-5.17 3.56-8.82z"
      />
      <path
        fill="#34A853"
        d="M12 24c3.24 0 5.95-1.08 7.93-2.91l-3.86-3c-1.08.72-2.45 1.16-4.07 1.16-3.13 0-5.78-2.11-6.73-4.96H1.29v3.09C3.26 21.3 7.31 24 12 24z"
      />
      <path
        fill="#FBBC05"
        d="M5.27 14.29c-.25-.72-.38-1.49-.38-2.29s.14-1.57.38-2.29V6.62H1.29C.47 8.24 0 10.06 0 12s.47 3.76 1.29 5.38l3.98-3.09z"
      />
      <path
        fill="#EA4335"
        d="M12 4.75c1.77 0 3.35.61 4.6 1.8l3.42-3.42C17.95 1.19 15.24 0 12 0 7.31 0 3.26 2.7 1.29 6.62l3.98 3.09C6.22 6.86 8.87 4.75 12 4.75z"
      />
    </svg>
  );
}

export default function LoginForm() {
  const supabase = useMemo(() => createClient(), []);
  const router = useRouter();
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // Already signed in? Skip straight to the chats.
  useEffect(() => {
    supabase.auth.getUser().then(({ data }) => {
      if (data.user) router.replace("/chats");
    });
  }, [supabase, router]);

  const signIn = async () => {
    setLoading(true);
    setError(null);
    const { error } = await supabase.auth.signInWithOAuth({
      provider: "google",
      options: {
        redirectTo: `${window.location.origin}/auth/callback`,
      },
    });
    if (error) {
      setError(error.message);
      setLoading(false);
    }
  };

  return (
    <div className="relative flex min-h-dvh items-center justify-center overflow-hidden px-4">
      <div className="pointer-events-none absolute inset-0">
        <div className="absolute -left-24 -top-24 h-96 w-96 rounded-full bg-blue-300/30 blur-3xl dark:bg-blue-500/10" />
        <div className="absolute bottom-0 right-0 h-[28rem] w-[28rem] rounded-full bg-cyan-200/40 blur-3xl dark:bg-cyan-400/10" />
        <div className="absolute -bottom-24 left-1/3 h-80 w-80 rounded-full bg-sky-200/30 blur-3xl dark:bg-sky-400/10" />
      </div>

      <div className="relative z-10 w-full max-w-[380px] rounded-3xl border border-white/80 bg-white/65 px-8 py-10 text-center shadow-[inset_0_1px_0_rgba(255,255,255,0.9),0_8px_32px_rgba(0,0,0,0.06)] backdrop-blur-2xl dark:border-white/10 dark:bg-white/[0.08] dark:shadow-[inset_0_1px_0_rgba(255,255,255,0.06),0_8px_32px_rgba(0,0,0,0.5)]">
        <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-2xl bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-white shadow-[0_2px_10px_rgba(0,122,255,0.35)]">
          <MessageCircle size={26} />
        </div>

        <h1 className="mt-4 text-2xl font-bold tracking-tight dark:text-white">
          JaText
        </h1>
        <p className="mt-1 text-sm text-black/50 dark:text-white/50">
          Minimal real-time texting.
        </p>

        <button
          onClick={signIn}
          disabled={loading}
          className="mt-8 flex h-11 w-full items-center justify-center gap-2.5 rounded-full border border-white/80 bg-white/80 text-[15px] font-medium text-[#1D1D1F] shadow-sm transition-colors hover:bg-white disabled:opacity-60 dark:border-white/10 dark:bg-white/10 dark:text-white dark:hover:bg-white/15"
        >
          <GoogleIcon />
          {loading ? "Connecting..." : "Continue with Google"}
        </button>

        {error && <p className="mt-3 text-xs text-red-500">{error}</p>}

        <p className="mt-6 text-[11px] text-black/35 dark:text-white/35">
          Sign in with your Google account to continue.
        </p>
      </div>
    </div>
  );
}
