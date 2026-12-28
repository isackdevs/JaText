"use client";

import { useEffect } from "react";

/**
 * Registers the service worker and keeps the installed PWA/TWA up to date:
 * - checks for a new service worker whenever the app becomes visible,
 * - reloads once when a freshly waiting worker takes control, so new
 *   Cloudflare deployments appear automatically in the same installed APK.
 */
export default function PWA() {
  useEffect(() => {
    if (!("serviceWorker" in navigator)) return;

    let refreshing = false;
    // On the very first visit there is no controller yet; the claim that
    // follows registration should not trigger a reload.
    let claimed = !!navigator.serviceWorker.controller;

    const onControllerChange = () => {
      if (!claimed) {
        claimed = true;
        return;
      }
      if (refreshing) return;
      refreshing = true;
      window.location.reload();
    };
    navigator.serviceWorker.addEventListener(
      "controllerchange",
      onControllerChange
    );

    let registration: ServiceWorkerRegistration | null = null;
    navigator.serviceWorker
      .register("/sw.js", { scope: "/" })
      .then((r) => {
        registration = r;
      })
      .catch(() => {});

    const onVisible = () => {
      if (document.visibilityState !== "visible") return;
      void registration?.update().catch(() => {});
    };
    document.addEventListener("visibilitychange", onVisible);

    return () => {
      navigator.serviceWorker.removeEventListener(
        "controllerchange",
        onControllerChange
      );
      document.removeEventListener("visibilitychange", onVisible);
    };
  }, []);

  return null;
}
