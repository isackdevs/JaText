"use client";

import { createContext, useContext } from "react";

/**
 * Ids of users who are online right now, from Supabase realtime presence.
 * A user leaves the set when their socket closes, so closing the app or tab
 * (or backgrounding it on a phone) shows them offline.
 */
export const PresenceContext = createContext<ReadonlySet<string>>(new Set());

export function useIsOnline(userId: string | null | undefined): boolean {
  const online = useContext(PresenceContext);
  return !!userId && online.has(userId);
}
