// JaText push notifications.
//
// Called by the app right after a message is sent: { message_id }.
// The gateway checks the caller's JWT (verify_jwt). This function then:
//   1. confirms the caller sent that message,
//   2. skips anyone blocked in either direction,
//   3. sends a push to each recipient device:
//        web     -> Web Push (VAPID), empty payload; the service worker shows it
//        android -> Firebase Cloud Messaging (HTTP v1), using a service account
//
// Secrets (set with `supabase secrets set` or the dashboard):
//   VAPID_PUBLIC_KEY, VAPID_PRIVATE_KEY, VAPID_SUBJECT  (web push)
//   FCM_SERVICE_ACCOUNT                                  (android; the JSON key file's content)
import { createClient } from "jsr:@supabase/supabase-js@2";

const SUPABASE_URL = Deno.env.get("SUPABASE_URL") ?? "";
const SERVICE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const VAPID_PUBLIC = Deno.env.get("VAPID_PUBLIC_KEY") ?? "";
const VAPID_PRIVATE = Deno.env.get("VAPID_PRIVATE_KEY") ?? "";
const VAPID_SUBJECT = Deno.env.get("VAPID_SUBJECT") ?? "mailto:admin@jatext.app";
const FCM_SA_JSON = Deno.env.get("FCM_SERVICE_ACCOUNT") ?? "";

const admin = createClient(SUPABASE_URL, SERVICE_KEY, {
  auth: { persistSession: false, autoRefreshToken: false },
});

const enc = new TextEncoder();

function b64url(bytes: Uint8Array): string {
  let s = "";
  for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function b64urlDecode(s: string): Uint8Array {
  const pad = "=".repeat((4 - (s.length % 4)) % 4);
  const bin = atob(s.replace(/-/g, "+").replace(/_/g, "/") + pad);
  return Uint8Array.from(bin, (c) => c.charCodeAt(0));
}

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

// The gateway has already verified the signature (verify_jwt), so reading `sub` is enough.
function userIdFromAuth(header: string): string | null {
  const token = header.replace(/^Bearer\s+/i, "");
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  try {
    const claims = JSON.parse(new TextDecoder().decode(b64urlDecode(parts[1])));
    return typeof claims.sub === "string" ? claims.sub : null;
  } catch {
    return null;
  }
}

// ---- Web Push (VAPID) -------------------------------------------------------

async function vapidHeader(endpoint: string): Promise<string> {
  const aud = new URL(endpoint).origin;
  const header = b64url(enc.encode(JSON.stringify({ typ: "JWT", alg: "ES256" })));
  const payload = b64url(
    enc.encode(
      JSON.stringify({
        aud,
        exp: Math.floor(Date.now() / 1000) + 12 * 3600,
        sub: VAPID_SUBJECT,
      }),
    ),
  );
  const pub = b64urlDecode(VAPID_PUBLIC); // 65 bytes: 0x04 | x | y
  const key = await crypto.subtle.importKey(
    "jwk",
    {
      kty: "EC",
      crv: "P-256",
      d: VAPID_PRIVATE,
      x: b64url(pub.slice(1, 33)),
      y: b64url(pub.slice(33, 65)),
      ext: true,
    },
    { name: "ECDSA", namedCurve: "P-256" },
    false,
    ["sign"],
  );
  const sig = new Uint8Array(
    await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, key, enc.encode(`${header}.${payload}`)),
  );
  return `vapid t=${header}.${payload}.${b64url(sig)}, k=${VAPID_PUBLIC}`;
}

async function sendWebPush(endpoint: string): Promise<number> {
  const res = await fetch(endpoint, {
    method: "POST",
    headers: {
      Authorization: await vapidHeader(endpoint),
      TTL: "3600",
      Urgency: "normal",
      "Content-Length": "0",
    },
  });
  return res.status;
}

// ---- Firebase Cloud Messaging (HTTP v1) -------------------------------------

let fcmCache: { token: string; expires: number } | null = null;

function pemToDer(pem: string): ArrayBuffer {
  const b64 = pem.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "");
  return Uint8Array.from(atob(b64), (c) => c.charCodeAt(0)).buffer;
}

async function fcmAccessToken(sa: { client_email: string; private_key: string }): Promise<string> {
  if (fcmCache && fcmCache.expires > Date.now() + 60_000) return fcmCache.token;
  const now = Math.floor(Date.now() / 1000);
  const header = b64url(enc.encode(JSON.stringify({ alg: "RS256", typ: "JWT" })));
  const claims = b64url(
    enc.encode(
      JSON.stringify({
        iss: sa.client_email,
        scope: "https://www.googleapis.com/auth/firebase.messaging",
        aud: "https://oauth2.googleapis.com/token",
        iat: now,
        exp: now + 3600,
      }),
    ),
  );
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemToDer(sa.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const sig = new Uint8Array(
    await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, enc.encode(`${header}.${claims}`)),
  );
  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: `${header}.${claims}.${b64url(sig)}`,
    }),
  });
  const body = await res.json();
  if (!res.ok) throw new Error(`FCM auth failed: ${JSON.stringify(body)}`);
  fcmCache = { token: body.access_token, expires: Date.now() + body.expires_in * 1000 };
  return body.access_token;
}

async function sendFcm(token: string, title: string, body: string, conversationId: string): Promise<number> {
  const sa = JSON.parse(FCM_SA_JSON);
  const access = await fcmAccessToken(sa);
  const res = await fetch(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
    method: "POST",
    headers: { Authorization: `Bearer ${access}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      message: {
        token,
        notification: { title, body },
        data: { conversation_id: conversationId },
        android: {
          priority: "HIGH",
          notification: { channel_id: "messages", tag: conversationId },
        },
      },
    }),
  });
  return res.status;
}

// ---- Handler ----------------------------------------------------------------

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);

  const callerId = userIdFromAuth(req.headers.get("Authorization") ?? "");
  if (!callerId) return json({ error: "Not signed in" }, 401);

  const { message_id } = await req.json().catch(() => ({ message_id: null }));
  if (typeof message_id !== "string" || message_id.length === 0) {
    return json({ error: "message_id is required" }, 400);
  }

  const { data: msg } = await admin
    .from("messages")
    .select("id, conversation_id, sender_id, unsent_at")
    .eq("id", message_id)
    .maybeSingle();
  if (!msg || msg.sender_id !== callerId) return json({ error: "Not allowed" }, 403);
  if (msg.unsent_at) return json({ sent: 0 });

  const { data: parts } = await admin
    .from("conversation_participants")
    .select("user_id")
    .eq("conversation_id", msg.conversation_id)
    .neq("user_id", callerId);
  let recipients = (parts ?? []).map((p) => p.user_id as string);
  if (recipients.length === 0) return json({ sent: 0 });

  // Blocks in either direction mean no push.
  const list = recipients.join(",");
  const { data: blocks } = await admin
    .from("user_blocks")
    .select("blocker_id, blocked_id")
    .or(
      `and(blocker_id.eq.${callerId},blocked_id.in.(${list})),and(blocked_id.eq.${callerId},blocker_id.in.(${list}))`,
    );
  const blocked = new Set(
    (blocks ?? []).map((b) => (b.blocker_id === callerId ? b.blocked_id : b.blocker_id)),
  );
  recipients = recipients.filter((r) => !blocked.has(r));
  if (recipients.length === 0) return json({ sent: 0 });

  const { data: me } = await admin
    .from("profiles")
    .select("full_name, username")
    .eq("id", callerId)
    .maybeSingle();
  const title = me?.full_name || (me?.username ? `@${me.username}` : "JaText");
  const body = "New message";

  const { data: subs } = await admin
    .from("push_subscriptions")
    .select("id, platform, endpoint")
    .in("user_id", recipients);

  let sent = 0;
  await Promise.all(
    (subs ?? []).map(async (s) => {
      try {
        const status =
          s.platform === "android"
            ? await sendFcm(s.endpoint, title, body, msg.conversation_id)
            : await sendWebPush(s.endpoint);
        if (status === 404 || status === 410) {
          // The device unsubscribed or uninstalled the app: forget it.
          await admin.from("push_subscriptions").delete().eq("id", s.id);
        } else if (status >= 200 && status < 300) {
          sent++;
        } else {
          console.error(`push ${s.platform} failed with ${status}`);
        }
      } catch (err) {
        console.error("push error", String(err));
      }
    }),
  );

  return json({ sent });
});
