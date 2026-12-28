export interface Profile {
  id: string;
  full_name: string | null;
  email: string | null;
  avatar_url: string | null;
}

export interface UserInfo {
  id: string;
  full_name: string;
  email: string;
  avatar_url: string | null;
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
}

export interface ChatMessage {
  id: string;
  sender_id: string;
  content: string;
  created_at: string;
  conversation_id?: string;
  pending?: boolean;
}
