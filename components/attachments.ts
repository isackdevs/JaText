import type { SupabaseClient } from "@supabase/supabase-js";

/** One file in a chat message. Images and voice notes show inline; other files show as a download. */
export type Attachment = {
  kind: "image" | "file" | "audio";
  url: string;
  name: string;
  mime: string;
  size: number;
  /** Voice notes only: length in seconds. */
  duration?: number;
};

export const BUCKET = "chat-attachments";
export const MAX_IMAGES = 5;
/** Pictures and files together, per send. */
export const MAX_TOTAL_BYTES = 1024 * 1024 * 1024;

export function formatBytes(n: number): string {
  if (n < 1024) return `${n} B`;
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(0)} KB`;
  if (n < 1024 * 1024 * 1024) return `${(n / (1024 * 1024)).toFixed(1)} MB`;
  return `${(n / (1024 * 1024 * 1024)).toFixed(2)} GB`;
}

export function formatDuration(seconds: number): string {
  const s = Math.max(0, Math.round(seconds));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}`;
}

/** Checks a picked batch against the limits. Returns an error message, or null when it fits. */
export function checkLimits(files: { kind: Attachment["kind"]; size: number }[]): string | null {
  const images = files.filter((f) => f.kind === "image").length;
  if (images > MAX_IMAGES) return `You can send up to ${MAX_IMAGES} pictures at once.`;
  const total = files.reduce((n, f) => n + f.size, 0);
  if (total > MAX_TOTAL_BYTES) return "Attachments can be up to 1 GB combined.";
  return null;
}

export function kindOf(file: File): Attachment["kind"] {
  if (file.type.startsWith("image/")) return "image";
  if (file.type.startsWith("audio/")) return "audio";
  return "file";
}

function safeName(name: string): string {
  return name.replace(/[^\w.\-]+/g, "_").slice(0, 80) || "file";
}

/** Uploads one file to the user's own folder and returns its public address. */
export async function uploadAttachment(
  supabase: SupabaseClient,
  uid: string,
  file: File | Blob,
  name: string,
  kind: Attachment["kind"],
  duration?: number,
): Promise<Attachment> {
  const mime = file.type || "application/octet-stream";
  const path = `${uid}/${crypto.randomUUID()}-${safeName(name)}`;
  const { error } = await supabase.storage.from(BUCKET).upload(path, file, {
    contentType: mime,
    upsert: false,
  });
  if (error) throw new Error(error.message);
  const { data } = supabase.storage.from(BUCKET).getPublicUrl(path);
  return { kind, url: data.publicUrl, name, mime, size: file.size, duration };
}
