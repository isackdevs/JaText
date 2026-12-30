"use client";

import { useEffect, useState } from "react";

/** Themes are stored per chat as a key. "custom" uses an image from the person's album. */
export type ChatThemeKey =
  | "default"
  | "meadow"
  | "space"
  | "cat_collage"
  | "raining_cats"
  | "cotton_candy"
  | "custom";

export const CHAT_THEME_TITLE = "Choose your chat theme";
export const CHAT_THEME_NOTE =
  "All chat themes will be shown for both side, so choose wisely!";

/** Largest album image accepted as a chat theme. */
export const CHAT_THEME_IMAGE_MAX = 8 * 1024 * 1024;

export interface PresetTheme {
  key: Exclude<ChatThemeKey, "default" | "custom">;
  label: string;
  /** Used on phones and narrow windows. */
  mobile: string;
  /** Used on desktop-width windows. */
  desktop: string;
}

const ASSETS =
  "https://raw.githubusercontent.com/isackdevs/JaText-essential-stuffs/refs/heads/main/";

export const PRESET_THEMES: PresetTheme[] = [
  {
    key: "meadow",
    label: "Meadow Nap",
    mobile: `${ASSETS}meadownapmobile.jpg`,
    desktop: `${ASSETS}Sunlit%20Meadow%20Friends.png`,
  },
  {
    key: "space",
    label: "Space",
    mobile: `${ASSETS}spacemobile.jpg`,
    desktop: `${ASSETS}Diagonal%20Milky%20Way%20Starfield.png`,
  },
  {
    key: "cat_collage",
    label: "Cat Collage",
    mobile: `${ASSETS}download%20(3).jpg`,
    desktop: `${ASSETS}Kawaii%20Cat%20Scrapbook%20Moodboard.png`,
  },
  {
    key: "raining_cats",
    label: "Raining Cats",
    mobile: `${ASSETS}download%20(4).jpg`,
    desktop: `${ASSETS}Kawaii%20Cat%20Doodle%20Pattern%20Wallpaper.png`,
  },
  {
    key: "cotton_candy",
    label: "Cotton Candy",
    mobile: `${ASSETS}whatsapp-chat-pink-blue-clouds-wurebhpedbuq0uur.jpg`,
    desktop: `${ASSETS}Dreamy%20Pastel%20Cloudscape.png`,
  },
];

export function isChatThemeKey(v: string | null | undefined): v is ChatThemeKey {
  return (
    v === "default" ||
    v === "custom" ||
    PRESET_THEMES.some((p) => p.key === v)
  );
}

/** A theme being chosen. `preview` is a local blob URL for a picked album image. */
export interface ThemePick {
  key: ChatThemeKey;
  /** Saved image URL (album themes only). */
  url: string | null;
  /** Local preview of a picked album image, before it is saved. */
  preview?: string;
  /** The picked album file, uploaded on save. */
  file?: File;
}

/** Background image for a theme at the given width. Null means no background. */
export function themeBackground(
  key: ChatThemeKey | string | null | undefined,
  url: string | null | undefined,
  wide: boolean,
  preview?: string
): string | null {
  if (preview) return preview;
  if (!key || key === "default") return null;
  if (key === "custom") return url ?? null;
  const preset = PRESET_THEMES.find((p) => p.key === key);
  if (!preset) return null;
  return wide ? preset.desktop : preset.mobile;
}

/** True on desktop-width windows. Starts false so the first render matches the server. */
export function useIsWide(): boolean {
  const [wide, setWide] = useState(false);
  useEffect(() => {
    const mq = window.matchMedia("(min-width: 768px)");
    const update = () => setWide(mq.matches);
    update();
    mq.addEventListener("change", update);
    return () => mq.removeEventListener("change", update);
  }, []);
  return wide;
}
