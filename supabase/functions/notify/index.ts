// JaText push notifications.
//
// Called by the app right after a message is sent: { message_id }.
// Test mode: { test: true } pushes to the caller's own devices only.
// The caller's access token is checked with Supabase Auth. This function then:
//   1. confirms the caller sent that message,
//   2. skips anyone blocked in either direction,
//   3. sends a push to each recipient device:
//        web     -> Web Push (VAPID), empty payload; the service worker shows it
//        android -> Firebase Cloud Messaging (HTTP v1), data-only; the app builds the notification
//   4. returns what each push service answered, so failures are visible to the caller.
//
// No imports: the function talks to Supabase's REST and Auth endpoints with fetch. An import
// from jsr: or npm: must be fetched when the function boots, and this runtime blocks remote
// fetches at boot, so the function never started.
//
// Secrets: SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY (provided by Supabase)
//          VAPID_PUBLIC_KEY, VAPID_PRIVATE_KEY, VAPID_SUBJECT (web push)
//          FCM_SERVICE_ACCOUNT (android: the service account JSON)

const SUPABASE_URL = Deno.env.get("SUPABASE_URL") ?? "";
const SERVICE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const VAPID_PUBLIC = Deno.env.get("VAPID_PUBLIC_KEY") ?? "";
const VAPID_PRIVATE = Deno.env.get("VAPID_PRIVATE_KEY") ?? "";
const VAPID_SUBJECT = Deno.env.get("VAPID_SUBJECT") ?? "mailto:admin@jatext.app";
const FCM_SA_JSON = Deno.env.get("FCM_SERVICE_ACCOUNT") ?? "";

const enc = new TextEncoder();
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

type SendResult = { status: number; detail: string };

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

// The browser sends the request as a simple POST (no preflight), but answer preflights too.
const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type, x-jatext-cron",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...CORS_HEADERS, "Content-Type": "application/json" },
  });
}

// ---- Supabase REST and Auth (service role) ---------------------------------

function serviceHeaders(): Record<string, string> {
  return { apikey: SERVICE_KEY, Authorization: `Bearer ${SERVICE_KEY}` };
}

async function dbSelect<T>(path: string): Promise<T[]> {
  const res = await fetch(`${SUPABASE_URL}/rest/v1/${path}`, { headers: serviceHeaders() });
  if (!res.ok) throw new Error(`select ${path.split("?")[0]} failed: ${res.status} ${await res.text()}`);
  return (await res.json()) as T[];
}

// True when the header is the scheduler's secret. The database holds it in vault and only
// service_role may ask (check_cron_secret), so no secret lives in this function's env.
async function isCronSecret(value: string): Promise<boolean> {
  const res = await fetch(`${SUPABASE_URL}/rest/v1/rpc/check_cron_secret`, {
    method: "POST",
    headers: { ...serviceHeaders(), "Content-Type": "application/json" },
    body: JSON.stringify({ p: value }),
  });
  if (!res.ok) return false;
  return (await res.json()) === true;
}

async function dbDelete(path: string): Promise<void> {
  await fetch(`${SUPABASE_URL}/rest/v1/${path}`, { method: "DELETE", headers: serviceHeaders() });
}

// Returns the user id for a valid access token, or null.
async function userIdFromToken(token: string): Promise<string | null> {
  if (!token) return null;
  const res = await fetch(`${SUPABASE_URL}/auth/v1/user`, {
    headers: { apikey: SERVICE_KEY, Authorization: `Bearer ${token}` },
  });
  if (!res.ok) return null;
  const user = (await res.json()) as { id?: string };
  return typeof user.id === "string" ? user.id : null;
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

function concatBytes(...parts: Uint8Array[]): Uint8Array {
  const total = parts.reduce((n, p) => n + p.length, 0);
  const out = new Uint8Array(total);
  let off = 0;
  for (const p of parts) {
    out.set(p, off);
    off += p.length;
  }
  return out;
}

// Encrypts the payload for one browser subscription (RFC 8291, aes128gcm / RFC 8188).
// The browser decrypts it in the service worker, so the text never leaves the encrypted body.
async function encryptForBrowser(p256dh: string, auth: string, plaintext: Uint8Array): Promise<Uint8Array> {
  const uaPublic = b64urlDecode(p256dh); // 65 bytes: 0x04 | x | y
  const authSecret = b64urlDecode(auth); // 16 bytes
  const uaKey = await crypto.subtle.importKey("raw", uaPublic, { name: "ECDH", namedCurve: "P-256" }, false, []);
  const asPair = await crypto.subtle.generateKey({ name: "ECDH", namedCurve: "P-256" }, true, ["deriveBits"]);
  const asPublic = new Uint8Array(await crypto.subtle.exportKey("raw", asPair.publicKey!));
  const ecdh = new Uint8Array(
    await crypto.subtle.deriveBits({ name: "ECDH", public: uaKey }, asPair.privateKey!, 256),
  );
  const ikmBase = await crypto.subtle.importKey("raw", ecdh, "HKDF", false, ["deriveBits"]);
  const keyInfo = concatBytes(enc.encode("WebPush: info\0"), uaPublic, asPublic);
  const ikm = new Uint8Array(
    await crypto.subtle.deriveBits({ name: "HKDF", hash: "SHA-256", salt: authSecret, info: keyInfo }, ikmBase, 256),
  );
  const salt = crypto.getRandomValues(new Uint8Array(16));
  const prk = await crypto.subtle.importKey("raw", ikm, "HKDF", false, ["deriveBits"]);
  const cek = new Uint8Array(
    await crypto.subtle.deriveBits(
      { name: "HKDF", hash: "SHA-256", salt, info: enc.encode("Content-Encoding: aes128gcm\0") },
      prk,
      128,
    ),
  );
  const nonce = new Uint8Array(
    await crypto.subtle.deriveBits(
      { name: "HKDF", hash: "SHA-256", salt, info: enc.encode("Content-Encoding: nonce\0") },
      prk,
      96,
    ),
  );
  const aesKey = await crypto.subtle.importKey("raw", cek, { name: "AES-GCM" }, false, ["encrypt"]);
  // One record. 0x02 marks the last record.
  const padded = concatBytes(plaintext, new Uint8Array([2]));
  const ciphertext = new Uint8Array(
    await crypto.subtle.encrypt({ name: "AES-GCM", iv: nonce }, aesKey, padded),
  );
  const recordSize = new Uint8Array([0, 0, 16, 0]); // 4096, big-endian
  return concatBytes(salt, recordSize, new Uint8Array([asPublic.length]), asPublic, ciphertext);
}

// Sends a JSON payload (title, body, icon, url, tag) encrypted for this browser.
async function sendWebPush(
  endpoint: string,
  p256dh: string | null,
  auth: string | null,
  payload: Record<string, string>,
): Promise<SendResult> {
  const headers: Record<string, string> = {
    Authorization: await vapidHeader(endpoint),
    TTL: "3600",
    Urgency: "normal",
  };
  let body: Uint8Array | undefined;
  if (p256dh && auth) {
    body = await encryptForBrowser(p256dh, auth, enc.encode(JSON.stringify(payload)));
    headers["Content-Encoding"] = "aes128gcm";
    headers["Content-Type"] = "application/octet-stream";
  } else {
    headers["Content-Length"] = "0";
  }
  const res = await fetch(endpoint, { method: "POST", headers, body });
  const detail = res.ok ? "" : (await res.text()).slice(0, 300);
  return { status: res.status, detail };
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

// Data-only message: the app builds the notification itself (sender name, tap to open)
// and marks the message Delivered as soon as it arrives, even when the app is closed.
async function sendFcm(
  token: string,
  title: string,
  body: string,
  conversationId: string,
  icon: string,
): Promise<SendResult> {
  if (!FCM_SA_JSON) return { status: 0, detail: "FCM_SERVICE_ACCOUNT secret is not set" };
  const sa = JSON.parse(FCM_SA_JSON);
  const access = await fcmAccessToken(sa);
  const res = await fetch(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
    method: "POST",
    headers: { Authorization: `Bearer ${access}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      message: {
        token,
        // icon is the sender's avatar URL (may be empty). The app loads it into the notification.
        data: { title, body, conversation_id: conversationId, ...(icon ? { icon } : {}) },
        android: { priority: "HIGH" },
      },
    }),
  });
  const detail = res.ok ? "" : (await res.text()).slice(0, 300);
  return { status: res.status, detail };
}

// ---- Handler ----------------------------------------------------------------

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS_HEADERS });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);

  try {
    const payload = await req.json().catch(() => ({}));
    const bearer = (req.headers.get("Authorization") ?? "").replace(/^Bearer\s+/i, "");
    // Scheduled messages: the database calls us with the scheduler secret and no user token.
    // The message's own sender is then the person we notify for.
    const cronHeader = req.headers.get("x-jatext-cron") ?? "";
    const trustedCron = cronHeader.length >= 32 && (await isCronSecret(cronHeader));
    let callerId: string | null = null;
    if (trustedCron) {
      const sid = typeof payload.message_id === "string" ? payload.message_id : "";
      if (!UUID.test(sid)) return json({ error: "message_id is required" }, 400);
      const senderRows = await dbSelect<{ sender_id: string }>(`messages?select=sender_id&id=eq.${sid}`);
      callerId = senderRows[0]?.sender_id ?? null;
      if (!callerId) return json({ error: "Not found" }, 404);
    } else {
      callerId = await userIdFromToken(
        typeof payload.access_token === "string" ? payload.access_token : bearer,
      );
      if (!callerId) return json({ error: "Not signed in" }, 401);
    }

    const me = await dbSelect<{ full_name: string | null; username: string | null; avatar_url: string | null }>(
      `profiles?select=full_name,username,avatar_url&id=eq.${callerId}`,
    );
    const profile = me[0];
    const senderName = profile?.full_name || (profile?.username ? `@${profile.username}` : "JaText");
    const senderIcon = profile?.avatar_url || "";

    let recipients: string[] = [];
    let conversationId = "";
    let title = senderName;
    let body = "New message";
    let url = "/";

    if (payload.test === true) {
      // Test mode: my own devices only, so the user can check delivery.
      recipients = [callerId];
      title = "JaText";
      body = "Test notification";
    } else {
      const messageId = payload.message_id;
      if (typeof messageId !== "string" || !UUID.test(messageId)) {
        return json({ error: "message_id is required" }, 400);
      }
      const rows = await dbSelect<{
        id: string;
        conversation_id: string;
        sender_id: string;
        unsent_at: string | null;
        content: string | null;
      }>(`messages?select=id,conversation_id,sender_id,unsent_at,content&id=eq.${messageId}`);
      const msg = rows[0];
      if (!msg || msg.sender_id !== callerId) return json({ error: "Not allowed" }, 403);
      if (msg.unsent_at) return json({ sent: 0, devices: 0, results: [] });
      conversationId = msg.conversation_id;
      // The message text is the notification body. Long messages are cut for the notification.
      const text = (msg.content ?? "").replace(/\s+/g, " ").trim();
      body = text.length > 0 ? (text.length > 140 ? `${text.slice(0, 139)}…` : text) : "New message";
      url = `/?c=${msg.conversation_id}`;

      const parts = await dbSelect<{ user_id: string }>(
        `conversation_participants?select=user_id&conversation_id=eq.${msg.conversation_id}&user_id=neq.${callerId}`,
      );
      recipients = parts.map((p) => p.user_id);

      // Blocks in either direction mean no push.
      if (recipients.length > 0) {
        const list = recipients.join(",");
        const [outgoing, incoming] = await Promise.all([
          dbSelect<{ blocked_id: string }>(
            `user_blocks?select=blocked_id&blocker_id=eq.${callerId}&blocked_id=in.(${list})`,
          ),
          dbSelect<{ blocker_id: string }>(
            `user_blocks?select=blocker_id&blocked_id=eq.${callerId}&blocker_id=in.(${list})`,
          ),
        ]);
        const blocked = new Set([
          ...outgoing.map((b) => b.blocked_id),
          ...incoming.map((b) => b.blocker_id),
        ]);
        recipients = recipients.filter((r) => !blocked.has(r));
      }
    }
    if (recipients.length === 0) return json({ sent: 0, devices: 0, results: [] });

    const subs = await dbSelect<{ id: string; platform: string; endpoint: string; p256dh: string | null; auth: string | null }>(
      `push_subscriptions?select=id,platform,endpoint,p256dh,auth&user_id=in.(${recipients.join(",")})`,
    );
    // The web payload is what the service worker shows: sender, text, avatar and the chat to open.
    const webPayload: Record<string, string> = { title, body, url, tag: `jatext-${conversationId || "test"}` };
    if (senderIcon) webPayload.icon = senderIcon;

    const results: { platform: string; status: number; detail: string }[] = [];
    await Promise.all(
      subs.map(async (s) => {
        try {
          const r =
            s.platform === "android"
              ? await sendFcm(s.endpoint, title, body, conversationId, senderIcon)
              : await sendWebPush(s.endpoint, s.p256dh, s.auth, webPayload);
          results.push({ platform: s.platform, status: r.status, detail: r.detail });
          if (r.status === 404 || r.status === 410) {
            // The device unsubscribed or the app was uninstalled: forget it.
            await dbDelete(`push_subscriptions?id=eq.${s.id}`);
          } else if (r.status < 200 || r.status >= 300) {
            console.error(`push ${s.platform} failed ${r.status}: ${r.detail}`);
          }
        } catch (err) {
          results.push({ platform: s.platform, status: 0, detail: String(err).slice(0, 300) });
          console.error("push error", String(err));
        }
      }),
    );

    const sent = results.filter((r) => r.status >= 200 && r.status < 300).length;
    return json({ sent, devices: subs.length, results });
  } catch (err) {
    console.error("notify failed", String(err));
    return json({ error: `Server error: ${String(err).slice(0, 200)}` }, 500);
  }
});
