import type { Attachment } from "@/components/attachments";

export interface Profile {
  id: string;
  full_name: string | null;
  email: string | null;
  avatar_url: string | null;
  username?: string | null;
  bio?: string | null;
  pronouns?: string | null;
  banner_url?: string | null;
  bubble_style?: string | null;
}

export interface UserInfo {
  id: string;
  full_name: string;
  email: string;
  avatar_url: string | null;
  username: string | null;
  username_changed_at: string | null;
  bio: string | null;
  pronouns: string | null;
  banner_url: string | null;
  bubble_style: string | null;
}

export interface LastMessage {
  sender_id: string;
  content: string;
  created_at: string;
}

export interface Conversation {
  id: string;
  last_message_at: string;
  other: Profile;
  lastMessage: LastMessage | null;
  /** Chat theme shared by both people. Missing means the default theme. */
  theme_key?: string;
  theme_url?: string | null;
}

export interface ChatMessage {
  id: string;
  /** Database id, kept alongside the stable optimistic key. */
  real_id?: string;
  sender_id: string;
  content: string;
  created_at: string;
  conversation_id?: string;
  /** Message this one replies to (database id). */
  reply_to?: string | null;
  /** Set when the sender unsent the message for everyone. */
  unsent_at?: string | null;
  /** Forwarded copies show a "Forwarded" label. */
  is_forwarded?: boolean;
  /** Pictures, files and voice notes sent with the message. */
  attachments?: Attachment[] | null;
  /** Poll question and options; votes are in poll_votes. */
  poll?: { question: string; options: string[] } | null;
  bubble_style?: string | null;
  pending?: boolean;
  failed?: boolean;
}

export interface FriendRequest {
  id: string;
  sender_id: string;
  receiver_id: string;
  status: string;
  created_at: string;
  sender?: Profile;
  receiver?: Profile;
}

export type ThemePref = "light" | "dark" | "auto";
