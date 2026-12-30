import { createClient, SUPABASE_ANON_KEY, SUPABASE_URL } from "@/utils/supabase/client";

// Public half of the VAPID key pair. The private half lives only in the
// `notify` edge function's secrets. Changing this key invalidates every
// existing browser subscription, so keep it stable.
export const VAPID_PUBLIC_KEY =
  "BKIrioUrLaEG6Hq_5qfFQyGJOt58t3IOMqPcL0l6nkikKSHXl5E9rvAbsR2kSUneXDx8lRVCv5UgKJ9UtIv7rWs";

type Client = ReturnType<typeof createClient>;

export function pushSupported(): boolean {
  return (
    typeof window !== "undefined" &&
    "serviceWorker" in navigator &&
    "PushManager" in window &&
    "Notification" in window
  );
}

function urlBase64ToBytes(base64: string): Uint8Array<ArrayBuffer> {
  const padding = "=".repeat((4 - (base64.length % 4)) % 4);
  const raw = atob((base64 + padding).replace(/-/g, "+").replace(/_/g, "/"));
  const out = new Uint8Array(new ArrayBuffer(raw.length));
  for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i);
  return out;
}

function toBase64Url(buf: ArrayBuffer | null): string | null {
  if (!buf) return null;
  let s = "";
  for (const b of new Uint8Array(buf)) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

/** Subscribes this browser and stores the endpoint for the signed-in user. */
export async function enablePush(supabase: Client): Promise<boolean> {
  if (!pushSupported()) return false;
  const permission =
    Notification.permission === "granted"
      ? "granted"
      : await Notification.requestPermission();
  if (permission !== "granted") return false;

  const reg = await navigator.serviceWorker.ready;
  let sub = await reg.pushManager.getSubscription();
  if (!sub) {
    sub = await reg.pushManager.subscribe({
      userVisibleOnly: true,
      applicationServerKey: urlBase64ToBytes(VAPID_PUBLIC_KEY),
    });
  }
  const { error } = await supabase.rpc("register_push_endpoint", {
    p_platform: "web",
    p_endpoint: sub.endpoint,
    p_p256dh: toBase64Url(sub.getKey("p256dh")),
    p_auth: toBase64Url(sub.getKey("auth")),
  });
  if (error) {
    console.error("Push register failed:", error.message);
    return false;
  }
  return true;
}

/**
 * Removes this browser's endpoint from the signed-in account on sign-out. The browser keeps its
 * subscription, so the next sign-in on this browser re-registers it (see ChatApp).
 */
export async function unregisterPush(supabase: Client): Promise<void> {
  if (!pushSupported()) return;
  const reg = await navigator.serviceWorker.ready;
  const sub = await reg.pushManager.getSubscription();
  if (!sub) return;
  await supabase.rpc("unregister_push_endpoint", { p_endpoint: sub.endpoint });
}

/** Removes this browser's subscription from the server and the browser. */
export async function disablePush(supabase: Client): Promise<void> {
  if (!pushSupported()) return;
  const reg = await navigator.serviceWorker.ready;
  const sub = await reg.pushManager.getSubscription();
  if (!sub) return;
  await supabase.rpc("unregister_push_endpoint", { p_endpoint: sub.endpoint });
  await sub.unsubscribe();
}

/** True when this browser already has a live subscription. */
export async function pushActive(): Promise<boolean> {
  if (!pushSupported() || Notification.permission !== "granted") return false;
  const reg = await navigator.serviceWorker.ready;
  return !!(await reg.pushManager.getSubscription());
}

/**
 * Calls the notify function. A plain POST (text/plain, no custom headers) so the browser
 * sends no CORS preflight. The caller's token travels in the body; the function checks it.
 */
export async function callNotify(
  supabase: Client,
  body: Record<string, unknown>,
): Promise<{ ok: true; data: unknown } | { ok: false; error: string }> {
  const { data: session } = await supabase.auth.getSession();
  const token = session.session?.access_token;
  if (!token) return { ok: false, error: "Sign in again" };
  try {
    const res = await fetch(
      `${SUPABASE_URL}/functions/v1/notify?apikey=${encodeURIComponent(SUPABASE_ANON_KEY)}`,
      {
        method: "POST",
        headers: { "Content-Type": "text/plain;charset=UTF-8" },
        body: JSON.stringify({ ...body, access_token: token }),
      },
    );
    const data = await res.json().catch(() => ({}));
    if (!res.ok) return { ok: false, error: data?.error ?? `HTTP ${res.status}` };
    return { ok: true, data };
  } catch (err) {
    return { ok: false, error: `Could not reach the server: ${String(err)}` };
  }
}

/** Asks the server to push the new message to the other participants. Fire and forget. */
export function notifyMessage(supabase: Client, messageId: string): void {
  void callNotify(supabase, { message_id: messageId }).then((r) => {
    if (!r.ok) console.error("Notify failed:", r.error);
  });
}
