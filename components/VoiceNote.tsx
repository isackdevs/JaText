"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { Pause, Play } from "lucide-react";

const BARS = 26;
const BLUE = "#007AFF";

/** Dot sizes for the waveform. The same voice note always gets the same dots. */
function waveBars(seed: string): number[] {
  let h = 2166136261;
  for (let i = 0; i < seed.length; i++) h = Math.imul(h ^ seed.charCodeAt(i), 16777619) >>> 0;
  return Array.from({ length: BARS }, () => {
    h = (Math.imul(h, 1664525) + 1013904223) >>> 0;
    return 0.2 + 0.8 * (h / 4294967295);
  });
}

function clock(seconds: number): string {
  const s = Math.max(0, Math.floor(seconds));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}`;
}

/**
 * Voice note pill. Its colours come from the chat bubble it sits in: a tint of the
 * blue bubble for my notes, a tint of the grey bubble for theirs. Tap or drag the
 * dotted waveform to move through the note; progress glides while it plays.
 */
export default function VoiceNote({
  src,
  duration,
  mine,
}: {
  src: string;
  duration?: number;
  mine: boolean;
}) {
  const audio = useMemo(() => (typeof window === "undefined" ? null : new Audio(src)), [src]);
  const wave = useRef<HTMLDivElement>(null);
  const bars = useMemo(() => waveBars(src), [src]);
  const [playing, setPlaying] = useState(false);
  const [total, setTotal] = useState(duration ?? 0);
  const [pos, setPos] = useState(0);
  const [drag, setDrag] = useState<number | null>(null);
  const dragRef = useRef<number | null>(null);

  useEffect(() => {
    if (!audio) return;
    audio.preload = "metadata";
    const onMeta = () => {
      if (Number.isFinite(audio.duration)) setTotal(audio.duration);
    };
    const onEnd = () => {
      setPlaying(false);
      audio.currentTime = 0;
      setPos(0);
    };
    audio.addEventListener("loadedmetadata", onMeta);
    audio.addEventListener("ended", onEnd);
    return () => {
      audio.pause();
      audio.removeEventListener("loadedmetadata", onMeta);
      audio.removeEventListener("ended", onEnd);
    };
  }, [audio]);

  // Follow the audio while it plays, once per frame, so the progress glides.
  useEffect(() => {
    if (!audio || !playing) return;
    let frame = 0;
    const tick = () => {
      if (dragRef.current === null) setPos(audio.currentTime);
      frame = requestAnimationFrame(tick);
    };
    frame = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(frame);
  }, [audio, playing]);

  const fracAt = (clientX: number) => {
    const r = wave.current?.getBoundingClientRect();
    if (!r || r.width === 0) return 0;
    return Math.min(1, Math.max(0, (clientX - r.left) / r.width));
  };

  const seek = (frac: number) => {
    if (!audio || !total) return;
    audio.currentTime = frac * total;
    setPos(frac * total);
  };

  const toggle = () => {
    if (!audio) return;
    if (playing) {
      audio.pause();
      setPlaying(false);
    } else {
      void audio.play().catch(() => setPlaying(false));
      setPlaying(true);
    }
  };

  const shown = drag !== null ? drag * total : pos;
  const progress = total > 0 ? Math.min(1, shown / total) : 0;
  const label = playing || pos > 0 ? clock(shown) : clock(total);

  return (
    <div
      className={`flex h-11 w-[200px] max-w-full select-none items-center gap-2 overflow-hidden rounded-full pl-1.5 pr-3 ${
        mine
          ? "bg-white/15 text-white"
          : "bg-black/5 text-[#1D1D1F] dark:bg-white/10 dark:text-white"
      }`}
    >
      <button
        type="button"
        onClick={toggle}
        aria-label={playing ? "Pause" : "Play"}
        className={`flex h-8 w-8 shrink-0 items-center justify-center rounded-full transition-transform duration-150 hover:scale-105 active:scale-95 ${
          mine ? "bg-white" : "bg-[#007AFF]"
        }`}
      >
        {playing ? (
          <Pause size={15} fill={mine ? BLUE : "#fff"} stroke={mine ? BLUE : "#fff"} />
        ) : (
          <Play
            size={15}
            fill={mine ? BLUE : "#fff"}
            stroke={mine ? BLUE : "#fff"}
            className="translate-x-px"
          />
        )}
      </button>
      <div
        ref={wave}
        role="slider"
        aria-label="Seek"
        aria-valuemin={0}
        aria-valuemax={Math.round(total)}
        aria-valuenow={Math.round(shown)}
        tabIndex={0}
        className="flex h-8 min-w-0 flex-1 cursor-pointer touch-none items-center justify-between overflow-hidden"
        onPointerDown={(e) => {
          e.currentTarget.setPointerCapture(e.pointerId);
          const f = fracAt(e.clientX);
          dragRef.current = f;
          setDrag(f);
        }}
        onPointerMove={(e) => {
          if (dragRef.current === null) return;
          const f = fracAt(e.clientX);
          dragRef.current = f;
          setDrag(f);
        }}
        onPointerUp={() => {
          if (dragRef.current === null) return;
          seek(dragRef.current);
          dragRef.current = null;
          setDrag(null);
        }}
        onPointerCancel={() => {
          dragRef.current = null;
          setDrag(null);
        }}
      >
        {bars.map((b, i) => {
          const played = (i + 0.5) / BARS <= progress;
          const d = 2 + 2 * b;
          return (
            <span
              key={i}
              className="shrink-0 rounded-full bg-current transition-opacity duration-150"
              style={{ width: d, height: d, opacity: played ? 1 : 0.35 }}
            />
          );
        })}
      </div>
      <span className="w-9 shrink-0 text-right text-[12px] font-semibold tabular-nums">{label}</span>
    </div>
  );
}
