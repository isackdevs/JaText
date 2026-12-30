"use client";

/** Fired when a block or unblock changes, so open chats and Settings re-read. */
export const BLOCKS_CHANGED = "jatext:blocks-changed";
/** Fired when a chat is cleared or deleted, so the sidebar re-reads its list. */
export const CONVERSATIONS_CHANGED = "jatext:conversations-changed";

export function notifyBlocksChanged() {
  window.dispatchEvent(new Event(BLOCKS_CHANGED));
}

export function notifyConversationsChanged() {
  window.dispatchEvent(new Event(CONVERSATIONS_CHANGED));
}

/** A person report needs at least this many words. The database checks the same rule. */
export const MIN_REASON_WORDS = 10;

/** Largest image accepted as report evidence. */
export const REPORT_IMAGE_MAX = 5 * 1024 * 1024;

export function wordCount(text: string): number {
  return text.trim().split(/\s+/).filter(Boolean).length;
}
