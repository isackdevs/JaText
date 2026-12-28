export function displayName(p: {
  full_name?: string | null;
  email?: string | null;
}): string {
  if (p.full_name && p.full_name.trim().length > 0) return p.full_name.trim();
  if (p.email && p.email.includes("@")) return p.email.split("@")[0];
  return "Unnamed";
}

export function handle(p: {
  username?: string | null;
  email?: string | null;
}): string {
  if (p.username && p.username.length > 0) return `@${p.username}`;
  if (p.email && p.email.includes("@")) return `@${p.email.split("@")[0]}`;
  return "";
}

export function timeShort(iso: string): string {
  return new Date(iso).toLocaleTimeString("en-US", {
    hour: "numeric",
    minute: "2-digit",
  });
}

export function startOfLocal(d: Date): number {
  return new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime();
}

export function dayLabel(iso: string): string {
  const d = new Date(iso);
  const now = new Date();
  const days = Math.round((startOfLocal(now) - startOfLocal(d)) / 86400000);
  if (days === 0) return "Today";
  if (days === 1) return "Yesterday";
  if (days < 7) return d.toLocaleDateString("en-US", { weekday: "long" });
  return d.toLocaleDateString("en-US", {
    month: "numeric",
    day: "numeric",
    year: "numeric",
  });
}

export function sidebarStamp(iso: string): string {
  const d = new Date(iso);
  const now = new Date();
  const days = Math.round((startOfLocal(now) - startOfLocal(d)) / 86400000);
  if (days === 0) return timeShort(iso);
  if (days === 1) return "Yesterday";
  if (days < 7) return d.toLocaleDateString("en-US", { weekday: "long" });
  return d.toLocaleDateString("en-US", {
    month: "numeric",
    day: "numeric",
    year: "2-digit",
  });
}
