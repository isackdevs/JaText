import { useIsOnline } from "@/components/Presence";

interface AvatarProps {
  src?: string | null;
  name: string;
  size?: number;
  className?: string;
  /** When set, shows the online dot for this user id. */
  presenceId?: string | null;
}

export default function Avatar({
  src,
  name,
  size = 40,
  className = "",
  presenceId,
}: AvatarProps) {
  const online = useIsOnline(presenceId);
  const initials = name
    .trim()
    .split(/\s+/)
    .map((w) => w[0])
    .slice(0, 2)
    .join("")
    .toUpperCase();

  const avatar = src ? (
    // eslint-disable-next-line @next/next/no-img-element
    <img
      src={src}
      alt={name}
      referrerPolicy="no-referrer"
      className={`shrink-0 rounded-full object-cover ${className}`}
      style={{ width: size, height: size }}
    />
  ) : (
    <div
      className={`flex shrink-0 items-center justify-center rounded-full bg-gradient-to-br from-slate-400 to-slate-500 font-semibold text-white ${className}`}
      style={{ width: size, height: size, fontSize: Math.round(size * 0.38) }}
    >
      {initials || "?"}
    </div>
  );

  if (!presenceId) return avatar;

  // The dot sits at the bottom right, cut into the picture by a ring in the
  // surrounding background colour. Green is online; a hollow grey ring is offline.
  // Both states cross-fade and scale, so a change animates.
  const dot = Math.max(8, Math.round(size * 0.2));
  return (
    <span className="relative inline-flex shrink-0" style={{ width: size, height: size }}>
      {avatar}
      <span
        title={online ? "Online" : "Offline"}
        aria-label={online ? "Online" : "Offline"}
        className="pointer-events-none absolute bottom-0 right-0 translate-x-px translate-y-px rounded-full bg-white ring-[1.5px] ring-white dark:bg-[#101216] dark:ring-[#101216]"
        style={{ width: dot + 3, height: dot + 3 }}
      >
        <span
          className={`absolute left-[1.5px] top-[1.5px] rounded-full bg-[#31D158] transition-[opacity,transform] duration-300 ease-out ${
            online ? "scale-100 opacity-100" : "scale-50 opacity-0"
          }`}
          style={{ width: dot, height: dot }}
        />
        <span
          className={`absolute left-[1.5px] top-[1.5px] rounded-full border-[1.5px] border-[#8E8E93] bg-[#101216] transition-[opacity,transform] duration-300 ease-out ${
            online ? "scale-50 opacity-0" : "scale-100 opacity-100"
          }`}
          style={{ width: dot, height: dot }}
        />
      </span>
    </span>
  );
}
