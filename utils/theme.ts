import type { ThemePref } from "@/types";

export const THEME_KEY = "jatext-theme";

export function resolveDark(pref: ThemePref): boolean {
  if (pref === "dark") return true;
  if (pref === "light") return false;
  return (
    typeof window !== "undefined" &&
    window.matchMedia("(prefers-color-scheme: dark)").matches
  );
}

export function applyTheme(pref: ThemePref) {
  if (typeof document === "undefined") return;
  const dark = resolveDark(pref);
  document.documentElement.classList.toggle("dark", dark);
  document.documentElement.classList.toggle("light", !dark);
}

export function readThemePref(): ThemePref {
  if (typeof window === "undefined") return "auto";
  const v = window.localStorage.getItem(THEME_KEY);
  return v === "light" || v === "dark" || v === "auto" ? v : "auto";
}

// Inline script for the document head: applies the saved theme before paint
// so there is no flash of the wrong mode.
export const THEME_BOOT_SCRIPT = `(function(){try{var t=localStorage.getItem('jatext-theme')||'auto';var d=t==='dark'||(t==='auto'&&window.matchMedia('(prefers-color-scheme: dark)').matches);var c=document.documentElement.classList;c.remove('dark','light');c.add(d?'dark':'light');}catch(e){}})();`;
