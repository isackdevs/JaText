"use client";

import { Suspense, useEffect, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { createClient } from "@/utils/supabase/client";

function CallbackInner() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const code = searchParams.get("code");
    if (!code) {
      router.replace("/login");
      return;
    }
    const supabase = createClient();
    supabase.auth
      .exchangeCodeForSession(code)
      .then(() => router.replace("/chats"))
      .catch((e: Error) => {
        setError(e.message);
        setTimeout(() => router.replace("/login"), 2000);
      });
  }, [searchParams, router]);

  return (
    <div className="flex h-dvh items-center justify-center">
      <p className="text-sm text-black/50">
        {error ? `Sign-in failed: ${error}` : "Signing you in..."}
      </p>
    </div>
  );
}

export default function CallbackPage() {
  return (
    <Suspense fallback={null}>
      <CallbackInner />
    </Suspense>
  );
}
