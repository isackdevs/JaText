import type { CSSProperties } from "react";

/**
 * Chat bubble styles. Each one is a sticker-style picture drawn behind the text.
 * The chosen style is saved on the sender's profile and copied onto each new message,
 * so both people see it on that message. Null means the default blue bubble.
 * Keep this list in step with the Android copy (res/drawable-nodpi/bubble_*.png).
 */
export type BubbleStyle = { key: string; label: string; ink: string };

export const BUBBLE_STYLES: BubbleStyle[] = [
  { key: "heart_pepe", label: "Heart Pepe", ink: "#1D1D1F" },
  { key: "pig_shark", label: "Pig shark", ink: "#1D1D1F" },
  { key: "doge", label: "Doge", ink: "#1D1D1F" },
  { key: "frog_chick", label: "Frog chick", ink: "#1D1D1F" },
  { key: "hungry_dog", label: "Hungry dog", ink: "#1D1D1F" },
  { key: "dino", label: "Dino", ink: "#1D1D1F" },
  { key: "dachshund", label: "Dachshund", ink: "#FFFFFF" },
  { key: "hungry_frog", label: "Hungry frog", ink: "#1D1D1F" },
  { key: "screamer", label: "Screamer", ink: "#1D1D1F" },
  { key: "chimney_santa", label: "Chimney Santa", ink: "#1D1D1F" },
  { key: "spider", label: "Spider", ink: "#FFFFFF" },
  { key: "ghost", label: "Ghost", ink: "#1D1D1F" },
  { key: "pumpkin", label: "Pumpkin", ink: "#FFFFFF" },
  { key: "moon_2", label: "Moon_2", ink: "#1D1D1F" },
  { key: "moon_1", label: "Moon_1", ink: "#1D1D1F" },
];

export function findBubbleStyle(key: string | null | undefined): BubbleStyle | null {
  if (!key) return null;
  return BUBBLE_STYLES.find((s) => s.key === key) ?? null;
}

/** Inline look for a styled bubble. Returns null for the default blue bubble. */
export function bubbleLook(key: string | null | undefined): { className: string; style: CSSProperties } | null {
  const s = findBubbleStyle(key);
  if (!s) return null;
  return {
    className: "bg-no-repeat px-5 py-3.5 shadow-none",
    style: {
      backgroundImage: `url(/bubble-styles/${s.key}.png)`,
      backgroundSize: "100% 100%",
      color: s.ink,
      minWidth: 110,
      minHeight: 44,
    },
  };
}
