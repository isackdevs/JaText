"use client";

/**
 * Unsent message text per conversation, kept in this browser. The chat list shows it as
 * "Draft: ...". Changes dispatch DRAFT_EVENT so the list updates while you type.
 */
const PREFIX = "jatext-draft:";
export const DRAFT_EVENT = "jatext-draft";

export function getDraft(conversationId: string): string {
  if (typeof window === "undefined") return "";
  try {
    return window.localStorage.getItem(PREFIX + conversationId) ?? "";
  } catch {
    return "";
  }
}

export function setDraft(conversationId: string, text: string): void {
  if (typeof window === "undefined") return;
  try {
    if (text.trim()) window.localStorage.setItem(PREFIX + conversationId, text);
    else window.localStorage.removeItem(PREFIX + conversationId);
  } catch {
    // Storage full or blocked: drafts are best effort.
  }
  window.dispatchEvent(new Event(DRAFT_EVENT));
}
