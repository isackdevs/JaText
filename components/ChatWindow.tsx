"use client";

import {
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import {
  ArrowLeft,
  ArrowUp,
  Check,
  ChevronRight,
  CircleAlert,
  Copy,
  Flag,
  Forward,
  Pin,
  Reply,
  Star,
  Trash2,
  X,
  CheckSquare,
  EllipsisVertical,
  UserRound,
  Search,
  Ban,
  Eraser,
  FileText,
  Mic,
} from "lucide-react";
import { createClient } from "@/utils/supabase/client";
import {
  checkLimits,
  formatBytes,
  formatDuration,
  kindOf,
  uploadAttachment,
  type Attachment,
} from "@/components/attachments";
import ChatThemeModal from "@/components/ChatThemeModal";
import BubbleStyleModal from "@/components/BubbleStyleModal";
import { transcribeVoiceNote } from "@/components/transcribe";
import { isChatThemeKey, themeBackground, useIsWide, type ChatThemeKey, type ThemePick } from "@/utils/chatThemes";
import Avatar from "@/components/Avatar";
import { PlusMenu, ScheduleModal, ScheduledList, type PlusChoice } from "@/components/Scheduling";
import { PollBlock, PollModal, usePollVotes } from "@/components/Polls";
import VoiceNote from "@/components/VoiceNote";
import { getDraft, setDraft } from "@/components/drafts";
import ProfileModal from "@/components/ProfileModal";
import ReportUserModal from "@/components/ReportUserModal";
import {
  BLOCKS_CHANGED,
  notifyBlocksChanged,
  notifyConversationsChanged,
} from "@/utils/chatActions";
import { dayLabel, handle, startOfLocal, timeShort } from "@/utils/format";
import { notifyMessage } from "@/components/push";
import { bubbleLook } from "@/utils/bubbleStyles";
import type { ChatMessage, Conversation, UserInfo } from "@/types";

const THIRTY_MIN = 30 * 60 * 1000;
const TYPING_INTERVAL_MS = 1800;
const TYPING_VISIBLE_MS = 2600;
const UNDO_MS = 5000;
const LONG_PRESS_MS = 450;
const MENU_OUT_MS = 160;
const MSG_COLS = "id, sender_id, content, created_at, reply_to, unsent_at, is_forwarded, attachments, poll, bubble_style";
const UNSENT_TEXT = "This message was unsended.";

/** Database id of a message (optimistic copies keep the real id in real_id). */
const dbId = (m: ChatMessage) => m.real_id ?? m.id;
// Timestamp in ms; 0 when missing. Used for delivered and read comparisons.
const ms = (iso: string | null | undefined) => (iso ? new Date(iso).getTime() : 0);

/** A file picked for the next message, shown in the tray above the composer. */
type PickedFile = {
  id: string;
  file: File;
  kind: Attachment["kind"];
  preview: string | null;
};

/** One file going into a message. */
type OutgoingPart = {
  file: Blob;
  name: string;
  kind: Attachment["kind"];
  duration?: number;
  preview: string | null;
};

type Pending = {
  ids: string[];
  mode: "everyone" | "me";
  /** Original text for "everyone", so undo can restore it. */
  contents: Record<string, string>;
};
type MenuState = { msg: ChatMessage; x: number; y: number };
type UnsendFlow =
  | { ids: string[]; step: "choose"; scope: "menu" }
  | {
      ids: string[];
      step: "confirm";
      mode: "everyone" | "me";
      scope: "menu" | "select";
    };

function nameOf(p: { full_name?: string | null; email?: string | null }) {
  if (p.full_name && p.full_name.trim().length > 0) return p.full_name.trim();
  if (p.email && p.email.includes("@")) return p.email.split("@")[0];
  return "Unnamed";
}

const sideBtn =
  "flex h-10 w-10 shrink-0 items-center justify-center rounded-full border border-black/5 bg-white/70 text-black/60 shadow-[0_4px_16px_rgba(0,0,0,0.08)] backdrop-blur-xl transition-transform duration-150 hover:scale-105 active:scale-95 dark:border-white/10 dark:bg-white/10 dark:text-white/70";

const btnPrimary =
  "w-full rounded-2xl bg-gradient-to-b from-[#1A88FF] to-[#007AFF] py-2.5 text-[15px] font-semibold text-white shadow-[0_2px_10px_rgba(0,122,255,0.30)] transition-transform active:scale-[0.98]";
const btnDanger =
  "w-full rounded-2xl bg-red-500 py-2.5 text-[15px] font-semibold text-white shadow-[0_2px_10px_rgba(239,68,68,0.30)] transition-transform active:scale-[0.98]";
const btnPlain =
  "w-full rounded-2xl bg-black/5 py-2.5 text-[15px] font-semibold text-[#1D1D1F] transition-transform active:scale-[0.98] dark:bg-white/10 dark:text-white";

export default function ChatWindow({
  user,
  conversation,
  conversations,
  jumpTo,
  onBack,
  onOpenChat,
  onRemoved,
  onThemeChanged,
  onBubbleSaved,
}: {
  user: UserInfo;
  conversation: Conversation;
  conversations: Conversation[];
  /** Message to scroll to (from Starred messages). The nonce makes repeat jumps fire. */
  jumpTo?: { id: string; nonce: string } | null;
  onBack: () => void;
  onOpenChat: (id: string, profile: Conversation["other"]) => void;
  /** Called after this chat is deleted, so the parent can leave it. */
  onRemoved: (id: string) => void;
  /** Called after this chat's theme is saved, so the list and the chat stay in step. */
  onThemeChanged: (id: string, key: ChatThemeKey, url: string | null) => void;
  /** Called after my chat bubble style is saved, so the sent messages use it. */
  onBubbleSaved?: (key: string | null) => void;
}) {
  const supabase = useMemo(() => createClient(), []);
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [loaded, setLoaded] = useState(false);
  // The unsent text is kept per conversation, so leaving and coming back keeps it.
  const [text, setText] = useState(() => getDraft(conversation.id));
  useEffect(() => {
    setDraft(conversation.id, text);
  }, [text, conversation.id]);
  const [otherTyping, setOtherTyping] = useState(false);
  const [showSchedule, setShowSchedule] = useState(false);
  const [showPoll, setShowPoll] = useState(false);
  // Poll votes for the polls in this chat, kept live.
  const pollIds = useMemo(
    () => messages.filter((m) => m.poll && !m.unsent_at).map((m) => m.id),
    [messages]
  );
  const polls = usePollVotes(conversation.id, pollIds, user.id);
  // The sender ends a poll now: the end time is set to now, for everyone, over realtime.
  const endPoll = useCallback(
    async (id: string) => {
      const { error: err } = await supabase.rpc("end_poll", { p_message: id });
      if (err) {
        setNotice(err.message);
        return;
      }
      const at = new Date().toISOString();
      setMessages((prev) =>
        prev.map((x) =>
          (x.id === id || x.real_id === id) && x.poll ? { ...x, poll: { ...x.poll, ends_at: at } } : x
        )
      );
    },
    [supabase]
  );
  const [scheduleRefresh, setScheduleRefresh] = useState(0);
  const [picked, setPicked] = useState<PickedFile[]>([]);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [rec, setRec] = useState<{ startedAt: number } | null>(null);
  const [, setRecTick] = useState(0);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const recChunksRef = useRef<Blob[]>([]);
  const recCancelRef = useRef(false);
  const recStartRef = useRef(0);
  const [showProfile, setShowProfile] = useState(false);
  const [closing, setClosing] = useState(false);

  // Message actions.
  const [hidden, setHidden] = useState<Set<string>>(new Set());
  const [menu, setMenu] = useState<MenuState | null>(null);
  const [replyTo, setReplyTo] = useState<ChatMessage | null>(null);
  const [selectMode, setSelectMode] = useState(false);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [unsend, setUnsend] = useState<UnsendFlow | null>(null);
  const [pending, setPending] = useState<Pending | null>(null);
  const [forwardText, setForwardText] = useState<string | null>(null);
  const [pins, setPins] = useState<{ message_id: string; created_at: string }[]>([]);
  const [starredIds, setStarredIds] = useState<Set<string>>(new Set());
  // The other person's receipt marks for this chat (ms). Drives Delivered and Read.
  const [otherMarks, setOtherMarks] = useState({ delivered: 0, read: 0 });
  const [pinIndex, setPinIndex] = useState(0);
  const [flashId, setFlashId] = useState<string | null>(null);
  // My active timeout or ban (only one shows). Enforced in the database too.
  const [sanction, setSanction] = useState<{ kind: string; expires_at: string } | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  // Voice-note transcripts, saved on this device only.
  const [transcripts, setTranscripts] = useState<Record<string, string>>({});
  const [transcribing, setTranscribing] = useState<Record<string, boolean>>({});
  useEffect(() => {
    try {
      setTranscripts(JSON.parse(window.localStorage.getItem("jatext-transcripts") ?? "{}"));
    } catch {
      /* unreadable storage: start empty */
    }
  }, []);
  // Chat actions menu (top right), search, report, confirmations, and blocks.
  const [actionsOpen, setActionsOpen] = useState(false);
  // Where the ⋮ button sits on screen, so the menu opens right under it.
  const [actionsPos, setActionsPos] = useState<{ top: number; right: number } | null>(null);
  const moreRef = useRef<HTMLButtonElement>(null);
  const [actionsLeaving, setActionsLeaving] = useState(false);
  const [searchOpen, setSearchOpen] = useState(false);
  // Chat theme pop-up. themePick is the selection while it is open (null = saved theme).
  const [themeOpen, setThemeOpen] = useState(false);
  const [bubbleOpen, setBubbleOpen] = useState(false);
  const [themePick, setThemePick] = useState<ThemePick | null>(null);
  const wide = useIsWide();
  const savedKey = isChatThemeKey(conversation.theme_key) ? conversation.theme_key : "default";
  const savedTheme: ThemePick = { key: savedKey, url: conversation.theme_url ?? null };
  const shownTheme = themePick ?? savedTheme;
  const chatBg = themeBackground(shownTheme.key, shownTheme.url, wide, shownTheme.preview);
  const [reportOpen, setReportOpen] = useState(false);
  const [confirmAct, setConfirmAct] = useState<{ kind: "clear" | "delete"; stage: 1 | 2 } | null>(null);
  const [blockedByMe, setBlockedByMe] = useState(false);
  // Bumped to re-read this chat (after unblocking, or a block change elsewhere).
  const [reloadKey, setReloadKey] = useState(0);

  useEffect(() => {
    if (!notice) return;
    const t = window.setTimeout(() => setNotice(null), 3000);
    return () => window.clearTimeout(t);
  }, [notice]);

  const scrollRef = useRef<HTMLDivElement>(null);
  // The bottom stack (reply bar, notices, input) grows as bars appear. The message
  // list's bottom padding follows its measured height so the last bubble stays clear.
  const [composerEl, setComposerEl] = useState<HTMLElement | null>(null);
  const [composerPad, setComposerPad] = useState(128);
  const taRef = useRef<HTMLTextAreaElement>(null);
  const channelRef = useRef<ReturnType<typeof supabase.channel> | null>(null);
  const typingSentAt = useRef(0);
  const typingHideTimer = useRef<number | null>(null);
  const pendingRef = useRef<Pending | null>(null);
  const undoTimer = useRef<number | null>(null);
  const touchTimer = useRef<number | null>(null);
  const menuTimer = useRef<number | null>(null);
  const [menuLeaving, setMenuLeaving] = useState(false);
  // Message under a finger during a long press (drives the press animation).
  const [pressId, setPressId] = useState<string | null>(null);

  // Reading: while this chat is on screen and the tab is visible, mark it read.
  // Runs on load, on each new message in view, and when the tab comes back.
  useEffect(() => {
    if (!loaded) return;
    const markRead = () => {
      if (document.visibilityState === "visible") {
        // .then() is required: supabase-js builders only send when awaited.
        supabase.rpc("mark_read", { p_conv: conversation.id }).then(() => {});
      }
    };
    markRead();
    document.addEventListener("visibilitychange", markRead);
    return () => document.removeEventListener("visibilitychange", markRead);
  }, [loaded, messages.length, conversation.id, supabase]);

  // Load history once per conversation, then stream new messages live.
  useEffect(() => {
    let cancelled = false;
    setLoaded(false);
    setMessages([]);
    setOtherTyping(false);

    const load = async () => {
      // Newest 500, then shown oldest first. (Ascending + limit gave the oldest 500.)
      const { data: newest } = await supabase
        .from("messages")
        .select(MSG_COLS)
        .eq("conversation_id", conversation.id)
        .order("created_at", { ascending: false })
        .limit(500);
      const data = newest ? [...newest].reverse() : null;
      const { data: hideRows } = await supabase
        .from("message_hides")
        .select("message_id");
      const { data: pinRows } = await supabase
        .from("message_pins")
        .select("message_id, created_at")
        .order("created_at", { ascending: false });
      const { data: starRows } = await supabase
        .from("message_stars")
        .select("message_id");
      const { data: sanctionRows } = await supabase
        .from("user_sanctions")
        .select("kind, expires_at")
        .gt("expires_at", new Date().toISOString())
        .order("expires_at", { ascending: false })
        .limit(1);
      const { data: blockRow } = await supabase
        .from("user_blocks")
        .select("blocked_id")
        .eq("blocked_id", conversation.other.id)
        .maybeSingle();
      const { data: markRow } = await supabase
        .from("conversation_participants")
        .select("last_delivered_at, last_read_at")
        .eq("conversation_id", conversation.id)
        .neq("user_id", user.id)
        .maybeSingle();
      if (!cancelled) {
        setOtherMarks({
          delivered: ms(markRow?.last_delivered_at as string | null),
          read: ms(markRow?.last_read_at as string | null),
        });
        setBlockedByMe(!!blockRow);
        setSanction(
          (sanctionRows?.[0] as { kind: string; expires_at: string } | undefined) ?? null
        );
        setMessages((data ?? []) as ChatMessage[]);
        setHidden(
          new Set((hideRows ?? []).map((r) => r.message_id as string))
        );
        setPins((pinRows ?? []) as { message_id: string; created_at: string }[]);
        setStarredIds(
          new Set((starRows ?? []).map((r) => r.message_id as string))
        );
        setLoaded(true);
      }
    };
    load();

    const channel = supabase
      .channel(`room:${conversation.id}`)
      .on(
        "postgres_changes",
        {
          event: "INSERT",
          schema: "public",
          table: "messages",
          filter: `conversation_id=eq.${conversation.id}`,
        },
        (payload) => {
          const m = payload.new as ChatMessage;
          setMessages((prev) => {
            // Strict id-based reconciliation: identical consecutive texts
            // are separate rows and must all show.
            const idx = prev.findIndex(
              (x) => x.id === m.id || x.real_id === m.id
            );
            if (idx === -1) return [...prev, { ...m, real_id: m.id }];
            // Confirm the matching optimistic bubble without changing its
            // React key (a key change would remount and replay the pop-in).
            return prev.map((x) =>
              x.id === m.id || x.real_id === m.id ? { ...x, pending: false } : x
            );
          });
        }
      )
      // Unsends from either side. Delete events only carry the id.
      .on(
        "postgres_changes",
        { event: "DELETE", schema: "public", table: "messages" },
        (payload) => {
          const old = payload.old as { id?: string };
          if (!old?.id) return;
          setMessages((prev) =>
            prev.filter((x) => x.id !== old.id && x.real_id !== old.id)
          );
        }
      )
      // Unsends and restores arrive as updates; apply the new content and flag.
      .on(
        "postgres_changes",
        {
          event: "UPDATE",
          schema: "public",
          table: "messages",
          filter: `conversation_id=eq.${conversation.id}`,
        },
        (payload) => {
          const m = payload.new as ChatMessage;
          setMessages((prev) =>
            prev.map((x) =>
              x.id === m.id || x.real_id === m.id
                ? {
                    ...x,
                    content: m.content,
                    unsent_at: m.unsent_at ?? null,
                    is_forwarded: m.is_forwarded ?? x.is_forwarded,
                    // Ending a poll early arrives as an update to its poll body.
                    poll: m.poll ?? x.poll,
                  }
                : x
            )
          );
        }
      )
      // The other person's delivered and read marks arrive as participant updates.
      .on(
        "postgres_changes",
        {
          event: "UPDATE",
          schema: "public",
          table: "conversation_participants",
          filter: `conversation_id=eq.${conversation.id}`,
        },
        (payload) => {
          const r = payload.new as {
            user_id?: string;
            last_delivered_at?: string | null;
            last_read_at?: string | null;
          };
          if (!r || r.user_id === user.id) return;
          setOtherMarks((prev) => ({
            delivered: Math.max(prev.delivered, ms(r.last_delivered_at)),
            read: Math.max(prev.read, ms(r.last_read_at)),
          }));
        }
      )
      // Typing indicator over realtime broadcast: no database writes.

      .on("broadcast", { event: "typing" }, ({ payload }) => {
        const p = payload as { user_id?: string };
        if (!p || p.user_id === user.id) return;
        setOtherTyping(true);
        if (typingHideTimer.current) {
          window.clearTimeout(typingHideTimer.current);
        }
        typingHideTimer.current = window.setTimeout(
          () => setOtherTyping(false),
          TYPING_VISIBLE_MS
        );
      })
      .subscribe((status) => {
        if (status === "SUBSCRIBED") {
          channelRef.current = channel;
        }
      });

    return () => {
      cancelled = true;
      channelRef.current = null;
      if (typingHideTimer.current) {
        window.clearTimeout(typingHideTimer.current);
      }
      supabase.removeChannel(channel);
    };
  }, [supabase, conversation.id, user.id, reloadKey]);

  // Blocks changed here or in Settings: re-read so hidden messages update.
  useEffect(() => {
    const onChange = () => setReloadKey((k) => k + 1);
    window.addEventListener(BLOCKS_CHANGED, onChange);
    return () => window.removeEventListener(BLOCKS_CHANGED, onChange);
  }, []);

  // Resync messages when returning from the background (PWA/TWA); keeps any
  // in-flight optimistic bubbles that have not been confirmed yet.
  useEffect(() => {
    const onVis = async () => {
      if (document.visibilityState !== "visible") return;
      const { data: newest } = await supabase
        .from("messages")
        .select(MSG_COLS)
        .eq("conversation_id", conversation.id)
        .order("created_at", { ascending: false })
        .limit(500);
      if (!newest) return;
      const rows = [...newest].reverse() as ChatMessage[];
      const oldestRow = rows.length > 0 ? new Date(rows[0].created_at).getTime() : Infinity;
      setMessages((prev) => {
        // Older messages outside the newest-500 window stay as they were.
        const older = prev.filter(
          (m) => !m.pending && new Date(m.created_at).getTime() < oldestRow
        );
        const keep = prev.filter(
          (m) =>
            m.pending &&
            !m.failed &&
            !rows.some(
              (r) =>
                r.sender_id === m.sender_id &&
                r.content === m.content &&
                Math.abs(
                  new Date(r.created_at).getTime() -
                    new Date(m.created_at).getTime()
                ) < 15000
            )
        );
        return [...older, ...rows, ...keep];
      });
    };
    document.addEventListener("visibilitychange", onVis);
    return () => document.removeEventListener("visibilitychange", onVis);
  }, [supabase, conversation.id]);

  useEffect(() => {
    const el = scrollRef.current;
    if (el) el.scrollTop = el.scrollHeight;
  }, [messages, loaded, otherTyping]);

  // Close the context menu with an exit animation, then unmount it.
  const closeMenu = useCallback(() => {
    setMenuLeaving(true);
    if (menuTimer.current) window.clearTimeout(menuTimer.current);
    menuTimer.current = window.setTimeout(() => {
      setMenu(null);
      setMenuLeaving(false);
      menuTimer.current = null;
    }, MENU_OUT_MS);
  }, []);

  // Escape closes the menu and any sheet.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== "Escape") return;
      closeMenu();
      setUnsend(null);
      setForwardText(null);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [closeMenu]);

  const jumpToMessage = useCallback((id: string) => {
    const el = document.getElementById(`msg-${id}`);
    if (!el) return;
    el.scrollIntoView({ behavior: "smooth", block: "center" });
    setFlashId(id);
    window.setTimeout(
      () => setFlashId((cur) => (cur === id ? null : cur)),
      1500
    );
  }, []);

  // Scroll to a message after arriving from Starred messages.
  const jumpId = jumpTo?.id ?? null;
  const jumpNonce = jumpTo?.nonce ?? "";
  useEffect(() => {
    if (!jumpId || !loaded) return;
    const t = window.setTimeout(() => jumpToMessage(jumpId), 80);
    return () => window.clearTimeout(t);
  }, [jumpId, jumpNonce, loaded, jumpToMessage]);

  const togglePin = async (m: ChatMessage) => {
    const id = dbId(m);
    const isPinned = pins.some((p) => p.message_id === id);
    closeMenu();
    if (isPinned) {
      setPins((prev) => prev.filter((p) => p.message_id !== id));
      const { error } = await supabase
        .from("message_pins")
        .delete()
        .eq("user_id", user.id)
        .eq("message_id", id);
      if (error) {
        console.error("Unpin failed:", error.message);
        setPins((prev) => [{ message_id: id, created_at: new Date().toISOString() }, ...prev]);
      }
    } else {
      setPins((prev) => [{ message_id: id, created_at: new Date().toISOString() }, ...prev]);
      const { error } = await supabase
        .from("message_pins")
        .insert({ user_id: user.id, message_id: id });
      if (error) {
        console.error("Pin failed:", error.message);
        setPins((prev) => prev.filter((p) => p.message_id !== id));
      }
    }
  };

  const toggleStar = async (m: ChatMessage) => {
    const id = dbId(m);
    const isStarred = starredIds.has(id);
    closeMenu();
    setStarredIds((prev) => {
      const next = new Set(prev);
      if (isStarred) next.delete(id);
      else next.add(id);
      return next;
    });
    const { error } = isStarred
      ? await supabase
          .from("message_stars")
          .delete()
          .eq("user_id", user.id)
          .eq("message_id", id)
      : await supabase
          .from("message_stars")
          .insert({ user_id: user.id, message_id: id });
    if (error) {
      console.error("Star failed:", error.message);
      // Roll back the optimistic change.
      setStarredIds((prev) => {
        const next = new Set(prev);
        if (isStarred) next.add(id);
        else next.delete(id);
        return next;
      });
    }
  };

  // Hide-for-me waits out the undo window, then commits to the database.
  const commitHide = useCallback(async () => {
    const p = pendingRef.current;
    if (!p || p.mode !== "me") return;
    pendingRef.current = null;
    if (undoTimer.current) {
      window.clearTimeout(undoTimer.current);
      undoTimer.current = null;
    }
    setPending(null);
    const rows = p.ids.map((message_id) => ({
      user_id: user.id,
      message_id,
    }));
    const { error } = await supabase
      .from("message_hides")
      .upsert(rows, { onConflict: "user_id,message_id", ignoreDuplicates: true });
    if (error) console.error("Hide failed:", error.message);
    setHidden((prev) => new Set([...prev, ...p.ids]));
  }, [supabase, user.id]);

  // Unsend for everyone takes effect at once for every user. The text stays
  // in this tab so Undo can put it back.
  const scheduleUnsend = useCallback(
    (ids: string[], mode: "everyone" | "me") => {
      if (pendingRef.current?.mode === "me") void commitHide();
      else if (undoTimer.current) {
        window.clearTimeout(undoTimer.current);
        undoTimer.current = null;
      }
      pendingRef.current = null;

      const contents: Record<string, string> = {};
      const nowIso = new Date().toISOString();
      if (mode === "everyone") {
        setMessages((prev) =>
          prev.map((m) => {
            const id = dbId(m);
            if (!ids.includes(id)) return m;
            contents[id] = m.content;
            return { ...m, content: "", unsent_at: nowIso };
          })
        );
        ids.forEach((id) => {
          supabase
            .rpc("unsend_message", { p_message: id })
            .then(({ error }) => {
              if (error) {
                console.error("Unsend failed:", error.message);
                setNotice("Could not unsend. Try again.");
              }
            });
        });
      }

      const p: Pending = { ids, mode, contents };
      pendingRef.current = p;
      setPending(p);
      undoTimer.current = window.setTimeout(() => {
        // Hide-for-me commits now; unsend-for-everyone is already done.
        if (pendingRef.current?.mode === "me") void commitHide();
        else {
          pendingRef.current = null;
          setPending(null);
        }
        undoTimer.current = null;
      }, UNDO_MS);
    },
    [commitHide, supabase]
  );

  const undoUnsend = () => {
    const p = pendingRef.current;
    if (undoTimer.current) window.clearTimeout(undoTimer.current);
    undoTimer.current = null;
    pendingRef.current = null;
    setPending(null);
    if (!p || p.mode !== "everyone") return;
    // Restore locally at once, then write the text back.
    setMessages((prev) =>
      prev.map((m) => {
        const id = dbId(m);
        if (!p.ids.includes(id) || !(id in p.contents)) return m;
        return { ...m, content: p.contents[id], unsent_at: null };
      })
    );
    p.ids.forEach((id) => {
      if (!(id in p.contents)) return;
      supabase
        .rpc("restore_message", { p_message: id, p_content: p.contents[id] })
        .then(({ error }) => {
          if (error) {
            console.error("Undo failed:", error.message);
            setNotice("Undo is no longer available.");
          }
        });
    });
  };

  // Leaving the chat finishes a pending hide-for-me.
  useEffect(() => {
    return () => {
      void commitHide();
    };
  }, [commitHide]);

  // Redraw the recording timer while a voice note is being recorded.
  useEffect(() => {
    if (!rec) return;
    const t = window.setInterval(() => setRecTick((n) => n + 1), 250);
    return () => window.clearInterval(t);
  }, [rec]);

  const addPicked = (files: File[]) => {
    if (files.length === 0) return;
    const next: PickedFile[] = files.map((file) => {
      const kind = kindOf(file);
      return {
        id: crypto.randomUUID(),
        file,
        kind,
        preview: kind === "image" ? URL.createObjectURL(file) : null,
      };
    });
    const all = [...picked, ...next];
    const err = checkLimits(all.map((p) => ({ kind: p.kind, size: p.file.size })));
    if (err) {
      next.forEach((p) => p.preview && URL.revokeObjectURL(p.preview));
      setNotice(err);
      return;
    }
    setPicked(all);
  };

  const removePicked = (id: string) => {
    setPicked((list) => {
      const gone = list.find((p) => p.id === id);
      if (gone?.preview) URL.revokeObjectURL(gone.preview);
      return list.filter((p) => p.id !== id);
    });
  };

  /** Posts one message holding the text and the given files. Shows at once, then confirms. */
  const postMessage = async (caption: string, parts: OutgoingPart[]) => {
    const parent = replyTo ? dbId(replyTo) : null;
    const tempId = crypto.randomUUID();
    const temp: ChatMessage = {
      id: tempId,
      sender_id: user.id,
      content: caption,
      created_at: new Date().toISOString(),
      reply_to: parent,
      pending: true,
      bubble_style: user.bubble_style ?? null,
      attachments: parts.map((p) => ({
        kind: p.kind,
        url: p.preview ?? "",
        name: p.name,
        mime: p.file.type || "application/octet-stream",
        size: p.file.size,
        duration: p.duration,
      })),
    };
    setMessages((prev) => [...prev, temp]);
    try {
      const uploaded: Attachment[] = [];
      for (const part of parts) {
        uploaded.push(await uploadAttachment(supabase, user.id, part.file, part.name, part.kind, part.duration));
      }
      const { data, error } = await supabase
        .from("messages")
        .insert({
          conversation_id: conversation.id,
          sender_id: user.id,
          bubble_style: user.bubble_style ?? null,
          content: caption,
          reply_to: parent,
          attachments: uploaded,
        })
        .select(MSG_COLS)
        .single();
      if (error) throw error;
      const row = data as ChatMessage;
      notifyMessage(supabase, row.id);
      setMessages((prev) => {
        const echoLanded = prev.some((x) => x.id === row.id || x.real_id === row.id);
        if (echoLanded) return prev.filter((x) => x.id !== tempId);
        return prev.map((x) =>
          x.id === tempId
            ? {
                ...x,
                real_id: row.id,
                created_at: row.created_at,
                pending: false,
                attachments: row.attachments ?? uploaded,
              }
            : x
        );
      });
    } catch (err) {
      console.error("Send failed:", err);
      setMessages((prev) =>
        prev.map((m) => (m.id === tempId ? { ...m, pending: false, failed: true } : m))
      );
    }
  };

  /** Sends the tray: the typed text plus every picked file, as one message. */
  const sendPicked = async () => {
    if (picked.length === 0) return;
    const caption = text.trim();
    const batch = picked;
    setPicked([]);
    setText("");
    setReplyTo(null);
    if (taRef.current) taRef.current.style.height = "auto";
    await postMessage(
      caption,
      batch.map((p) => ({ file: p.file, name: p.file.name, kind: p.kind, preview: p.preview }))
    );
    batch.forEach((p) => p.preview && URL.revokeObjectURL(p.preview));
  };

  const stopRecording = (cancel: boolean) => {
    recCancelRef.current = cancel;
    const r = recorderRef.current;
    if (r && r.state !== "inactive") r.stop();
  };

  const startRecording = async () => {
    if (rec) return;
    if (typeof MediaRecorder === "undefined" || !navigator.mediaDevices?.getUserMedia) {
      setNotice("Voice notes are not supported in this browser.");
      return;
    }
    let stream: MediaStream;
    try {
      // The browser asks for microphone permission here.
      stream = await navigator.mediaDevices.getUserMedia({ audio: true });
    } catch {
      setNotice("Allow microphone access to record a voice note.");
      return;
    }
    const mime = MediaRecorder.isTypeSupported("audio/webm;codecs=opus")
      ? "audio/webm;codecs=opus"
      : MediaRecorder.isTypeSupported("audio/mp4")
        ? "audio/mp4"
        : "";
    const recorder = new MediaRecorder(stream, mime ? { mimeType: mime } : undefined);
    recChunksRef.current = [];
    recCancelRef.current = false;
    recorder.ondataavailable = (e) => {
      if (e.data.size > 0) recChunksRef.current.push(e.data);
    };
    recorder.onstop = () => {
      stream.getTracks().forEach((t) => t.stop());
      const type = recorder.mimeType || mime || "audio/webm";
      const blob = new Blob(recChunksRef.current, { type });
      const duration = (Date.now() - recStartRef.current) / 1000;
      setRec(null);
      if (!recCancelRef.current && blob.size > 0) {
        const ext = type.includes("mp4") ? "m4a" : "webm";
        const preview = URL.createObjectURL(blob);
        void postMessage("", [{ file: blob, name: `voice-note.${ext}`, kind: "audio", duration, preview }]).finally(
          () => URL.revokeObjectURL(preview)
        );
      }
    };
    recorderRef.current = recorder;
    recStartRef.current = Date.now();
    recorder.start();
    setRec({ startedAt: recStartRef.current });
  };

  const send = useCallback(
    async (contentOverride?: string, replyOverride?: string | null) => {
      const content = (contentOverride ?? text).trim();
      if (!content) return;
      if (sanction && new Date(sanction.expires_at).getTime() > Date.now()) return;
      const parent =
        contentOverride === undefined
          ? replyTo
            ? dbId(replyTo)
            : null
          : (replyOverride ?? null);
      if (contentOverride === undefined) {
        setText("");
        setReplyTo(null);
        if (taRef.current) taRef.current.style.height = "auto";
      }

      const tempId = crypto.randomUUID();
      const temp: ChatMessage = {
        id: tempId,
        sender_id: user.id,
        content,
        created_at: new Date().toISOString(),
        reply_to: parent,
        pending: true,
        bubble_style: user.bubble_style ?? null,
      };
      setMessages((prev) => [...prev, temp]);

      const { data, error } = await supabase
        .from("messages")
        .insert({
          conversation_id: conversation.id,
          sender_id: user.id,
          bubble_style: user.bubble_style ?? null,
          content,
          reply_to: parent,
        })
        .select(MSG_COLS)
        .single();

      if (error) {
        console.error("Send failed:", error.message);
        setMessages((prev) =>
          prev.map((m) =>
            m.id === tempId ? { ...m, pending: false, failed: true } : m
          )
        );
        return;
      }

      const row = data as ChatMessage;
      notifyMessage(supabase, row.id);
      setMessages((prev) => {
        // The realtime echo may have landed before the REST response. If so,
        // drop the optimistic copy and keep the echo.
        const echoLanded = prev.some(
          (x) => x.id === row.id || x.real_id === row.id
        );
        if (echoLanded) {
          return prev.filter((x) => x.id !== tempId);
        }
        // Otherwise confirm in place: same React key, no remount, no flicker.
        return prev.map((x) =>
          x.id === tempId
            ? {
                ...x,
                real_id: row.id,
                created_at: row.created_at,
                pending: false,
              }
            : x
        );
      });
    },
    [text, replyTo, conversation.id, user.id, supabase, sanction]
  );

  const retry = (failed: ChatMessage) => {
    setMessages((prev) => prev.filter((m) => m.id !== failed.id));
    void send(failed.content, failed.reply_to ?? null);
  };

  const forwardTo = async (convId: string, content: string) => {
    const { data, error } = await supabase
      .from("messages")
      .insert({
        conversation_id: convId,
        sender_id: user.id,
        bubble_style: user.bubble_style ?? null,
        content,
        is_forwarded: true,
      })
      .select("id")
      .single();
    if (error) {
      console.error("Forward failed:", error.message);
      return;
    }
    notifyMessage(supabase, (data as { id: string }).id);
  };

  const onKeyDown = (e: React.KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === "Enter" && !e.shiftKey) {
      e.preventDefault();
      if (picked.length > 0) void sendPicked();
      else void send();
    }
  };

  const onChange = (e: React.ChangeEvent<HTMLTextAreaElement>) => {
    setText(e.target.value);
    const el = e.target;
    el.style.height = "auto";
    el.style.height = `${Math.min(el.scrollHeight, 160)}px`;
    // Throttled typing broadcast.
    const now = Date.now();
    if (channelRef.current && now - typingSentAt.current > TYPING_INTERVAL_MS) {
      typingSentAt.current = now;
      void channelRef.current.send({
        type: "broadcast",
        event: "typing",
        payload: { user_id: user.id },
      });
    }
  };

  const dividerLabel = (prev: ChatMessage | undefined, cur: ChatMessage) => {
    const cd = new Date(cur.created_at);
    if (!prev)
      return `${dayLabel(cur.created_at)} ${timeShort(cur.created_at)}`;
    const pd = new Date(prev.created_at);
    const sameDay = startOfLocal(pd) === startOfLocal(cd);
    if (!sameDay)
      return `${dayLabel(cur.created_at)} ${timeShort(cur.created_at)}`;
    if (cd.getTime() - pd.getTime() > THIRTY_MIN)
      return timeShort(cur.created_at);
    return null;
  };

  const goBack = () => {
    if (closing) return;
    setClosing(true);
    window.setTimeout(onBack, 240);
  };

  const other = conversation.other;

  // Messages shown in the list: not unsent-for-me, not waiting on undo.
  const visible = messages.filter((m) => {
    const id = dbId(m);
    return (
      !hidden.has(id) &&
      // Someone I blocked: I do not see their messages.
      !(blockedByMe && m.sender_id === other.id) &&
      !(pending && pending.mode === "me" && pending.ids.includes(id))
    );
  });
  const visibleIds = new Set(visible.map(dbId));
  // The newest message of mine that was actually sent carries the Delivered or Read line.
  let statusId: string | null = null;
  for (let i = visible.length - 1; i >= 0; i--) {
    const x = visible[i];
    if (x.sender_id === user.id && !x.pending && !x.failed && !x.unsent_at) {
      statusId = dbId(x);
      break;
    }
  }
  const byId = new Map(messages.map((m) => [dbId(m), m]));
  const pinned = pins.filter((p) => visibleIds.has(p.message_id));
  const pinCur = pinned.length > 0 ? pinned[pinIndex % pinned.length] : null;
  const pinMsg = pinCur ? byId.get(pinCur.message_id) : undefined;
  const pinContent = pinMsg?.unsent_at ? UNSENT_TEXT : pinMsg?.content ?? "";

  const openMenu = (m: ChatMessage, x: number, y: number) => {
    if (m.pending || m.failed || m.unsent_at || selectMode) return;
    if (menuTimer.current) window.clearTimeout(menuTimer.current);
    menuTimer.current = null;
    setMenuLeaving(false);
    setMenu({ msg: m, x, y });
  };

  const cancelTouch = () => {
    if (touchTimer.current) window.clearTimeout(touchTimer.current);
    touchTimer.current = null;
    setPressId(null);
  };

  const toggleSelect = (m: ChatMessage) => {
    const id = dbId(m);
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const startSelect = (m: ChatMessage) => {
    closeMenu();
    setSelectMode(true);
    setSelected(new Set([dbId(m)]));
  };

  const exitSelect = () => {
    setSelectMode(false);
    setSelected(new Set());
  };

  useEffect(() => {
    const parent = scrollRef.current?.parentElement;
    if (!composerEl || !parent) return;
    const measure = () => {
      const space =
        parent.getBoundingClientRect().bottom - composerEl.getBoundingClientRect().top;
      setComposerPad(Math.ceil(space) + 24);
    };
    measure();
    const ro = new ResizeObserver(measure);
    ro.observe(composerEl);
    return () => ro.disconnect();
  }, [composerEl, selectMode, pending]);

  const sanctionActive =
    sanction !== null && new Date(sanction.expires_at).getTime() > Date.now();
  const sanctionUntil = sanction
    ? new Date(sanction.expires_at).toLocaleString("en-MY", {
        timeZone: "Asia/Kuala_Lumpur",
        dateStyle: "medium",
        timeStyle: "short",
      })
    : "";

  // Report another person's message. The database records it and notifies the reporter.
  const reportMessage = async (m: ChatMessage) => {
    const { error } = await supabase.rpc("report_message", { p_message: dbId(m) });
    if (error) {
      setNotice(error.message.includes("already") ? "You already reported this message." : "Could not send the report.");
      return;
    }
    setNotice("Report sent. Check your inbox in Settings.");
  };

  // Transcribe a voice note on this device.
  const transcribeVoice = async (m: ChatMessage, url: string) => {
    const id = dbId(m);
    if (transcribing[id]) return;
    setTranscribing((t) => ({ ...t, [id]: true }));
    try {
      const blob = await (await fetch(url)).blob();
      const text = await transcribeVoiceNote(blob);
      setTranscripts((prev) => {
        const next = { ...prev, [id]: text };
        try {
          window.localStorage.setItem("jatext-transcripts", JSON.stringify(next));
        } catch {
          /* storage full or blocked: keep it for this session only */
        }
        return next;
      });
    } catch {
      setNotice("Could not transcribe this voice note.");
    } finally {
      setTranscribing((t) => {
        const next = { ...t };
        delete next[id];
        return next;
      });
    }
  };

  // Menu actions for one message.
  const menuItems = (m: ChatMessage) => {
    const mine = m.sender_id === user.id;
    const item = (
      label: string,
      icon: ReactNode,
      run: () => void,
      danger = false
    ) => ({ key: label, label, icon, soon: false, danger, run });

    const voice = m.attachments?.find((a) => a.kind === "audio" && a.url);
    const common = [
      ...(voice && !m.unsent_at
        ? [
            item("Transcribe", <FileText key="tr" size={16} />, () => {
              closeMenu();
              void transcribeVoice(m, voice.url);
            }),
          ]
        : []),
      item("Reply", <Reply key="r" size={16} />, () => {
        closeMenu();
        setReplyTo(m);
        taRef.current?.focus();
      }),
      item("Copy", <Copy key="c" size={16} />, () => {
        closeMenu();
        void navigator.clipboard?.writeText(m.content);
      }),
      item("Forward", <Forward key="f" size={16} />, () => {
        closeMenu();
        setForwardText(m.content);
      }),
      item(
        pins.some((p) => p.message_id === dbId(m)) ? "Unpin" : "Pin",
        <Pin key="p" size={16} />,
        () => void togglePin(m)
      ),
      item(
        starredIds.has(dbId(m)) ? "Unstar" : "Star",
        <Star key="s" size={16} />,
        () => void toggleStar(m)
      ),
      item("Select", <CheckSquare key="sel" size={16} />, () => startSelect(m)),
    ];

    if (mine) {
      return [
        ...common,
        item(
          "Unsend...",
          <Trash2 key="u" size={16} />,
          () => {
            closeMenu();
            setUnsend({ ids: [dbId(m)], step: "choose", scope: "menu" });
          },
          true
        ),
      ];
    }
    return [
      ...common,
      item("Report", <Flag key="rp" size={16} />, () => {
        closeMenu();
        void reportMessage(m);
      }),
      item(
        "Unsend for me",
        <Trash2 key="ufm" size={16} />,
        () => {
          closeMenu();
          scheduleUnsend([dbId(m)], "me");
        },
        true
      ),
    ];
  };

  // Unsend flow from select mode: own-only means "for everyone".
  const startSelectUnsend = () => {
    const ids = Array.from(selected);
    if (ids.length === 0) return;
    const chosen = messages.filter((m) => selected.has(dbId(m)));
    const allMine = chosen.length > 0 && chosen.every((m) => m.sender_id === user.id);
    setUnsend({
      ids,
      step: "confirm",
      mode: allMine ? "everyone" : "me",
      scope: "select",
    });
  };

  const confirmUnsend = () => {
    if (!unsend || unsend.step !== "confirm") return;
    const { ids, mode, scope } = unsend;
    setUnsend(null);
    if (scope === "select") exitSelect();
    scheduleUnsend(ids, mode);
  };

  // Chat actions menu: animates out, then unmounts.
  const closeActions = () => {
    if (!actionsOpen || actionsLeaving) return;
    setActionsLeaving(true);
    window.setTimeout(() => {
      setActionsOpen(false);
      setActionsLeaving(false);
    }, MENU_OUT_MS);
  };

  // Block or unblock. Blocking hides their messages here and locks sending.
  const toggleBlock = async () => {
    const unblocking = blockedByMe;
    const { error } = await supabase.rpc(unblocking ? "unblock_user" : "block_user", {
      p_user: other.id,
    });
    if (error) {
      setNotice(error.message);
      return;
    }
    setBlockedByMe(!unblocking);
    if (!unblocking) setReplyTo(null);
    setNotice(unblocking ? `Unblocked ${nameOf(other)}.` : `Blocked ${nameOf(other)}.`);
    notifyBlocksChanged();
  };

  // Clear: hides every message for me only. The other person keeps theirs. The chat stays.
  const runClear = async () => {
    const { error } = await supabase.rpc("clear_conversation", { p_conv: conversation.id });
    if (error) {
      setNotice(error.message);
      return;
    }
    setMessages([]);
    setPins([]);
    setPinIndex(0);
    setReplyTo(null);
    setNotice("Chat cleared.");
    notifyConversationsChanged();
  };

  // Delete: I leave the chat, and its messages are hidden for me. The other person keeps theirs.
  const runDelete = async () => {
    const { error } = await supabase.rpc("delete_conversation", { p_conv: conversation.id });
    if (error) {
      setNotice(error.message);
      return;
    }
    notifyConversationsChanged();
    onRemoved(conversation.id);
  };

  // Two confirmations for clear and delete.
  const confirmNext = async () => {
    if (!confirmAct) return;
    if (confirmAct.stage === 1) {
      setConfirmAct({ kind: confirmAct.kind, stage: 2 });
      return;
    }
    const kind = confirmAct.kind;
    setConfirmAct(null);
    if (kind === "clear") await runClear();
    else await runDelete();
  };

  const selectAllVisible = () => {
    setSelected(
      new Set(visible.filter((m) => !m.pending && !m.failed && !m.unsent_at).map(dbId))
    );
  };

  // Menu for the chat itself (the ⋮ button). Placeholders are marked Soon.
  const actionItems: {
    key: string;
    label: string;
    icon?: ReactNode;
    soon?: boolean;
    danger?: boolean;
    run: () => void;
  }[] = [
    { key: "info", label: "Contact info", icon: <UserRound size={16} />, run: () => { closeActions(); setShowProfile(true); } },
    { key: "search", label: "Search", icon: <Search size={16} />, run: () => { closeActions(); setSearchOpen(true); } },
    { key: "select", label: "Select messages", icon: <CheckSquare size={16} />, run: () => { closeActions(); setSelectMode(true); setSelected(new Set()); } },
    { key: "theme", label: "Chat theme", run: () => { closeActions(); setThemeOpen(true); } },
    { key: "bubble", label: "Chat bubble", run: () => { closeActions(); setBubbleOpen(true); } },
    { key: "close", label: "Close chat", icon: <X size={16} />, run: () => { closeActions(); goBack(); } },
    { key: "report", label: "Report", icon: <Flag size={16} />, run: () => { closeActions(); setReportOpen(true); } },
    { key: "block", label: blockedByMe ? "Unblock" : "Block", icon: <Ban size={16} />, run: () => { closeActions(); void toggleBlock(); } },
    { key: "clear", label: "Clear chat", icon: <Eraser size={16} />, danger: true, run: () => { closeActions(); setConfirmAct({ kind: "clear", stage: 1 }); } },
    { key: "delete", label: "Delete chat", icon: <Trash2 size={16} />, danger: true, run: () => { closeActions(); setConfirmAct({ kind: "delete", stage: 1 }); } },
  ];

  const menuPos = (x: number, y: number, count: number) => {
    if (typeof window === "undefined") return { left: x, top: y };
    const h = count * 44 + 16;
    return {
      left: Math.max(8, Math.min(x, window.innerWidth - 232)),
      top: Math.max(8, Math.min(y, window.innerHeight - h - 8)),
    };
  };

  const replySnippet = replyTo ? replyTo.content : "";

  return (
    <div
      className={`relative h-full w-full ${
        closing
          ? "animate-[jatext-slide-out-right_0.24s_ease-in_forwards]"
          : "animate-[jatext-slide-in-right_0.3s_cubic-bezier(0.22,1,0.36,1)]"
      }`}
    >
      {/* Chat theme background. Re-keyed so each new theme fades in. */}
      {chatBg && (
        <div
          key={chatBg}
          aria-hidden
          className="pointer-events-none absolute inset-0 z-0 animate-[jatext-fade-in_0.3s_ease-out] bg-cover bg-center"
          style={{ backgroundImage: `url("${chatBg}")` }}
        />
      )}
      {/* Centered floating contact pill (iMessage style) */}
      <header className="absolute inset-x-0 top-[max(2.5rem,env(safe-area-inset-top))] z-20 px-3">
        <div className="relative mx-auto flex max-w-2xl justify-center">
          <button
            onClick={goBack}
            title="Back"
            className={`${sideBtn} absolute left-0 top-0.5 md:hidden`}
          >
            <ArrowLeft size={19} />
          </button>
          <button
            ref={moreRef}
            type="button"
            onClick={() => {
              if (actionsOpen) {
                closeActions();
                return;
              }
              const r = moreRef.current?.getBoundingClientRect();
              setActionsPos(r ? { top: r.bottom + 8, right: window.innerWidth - r.right } : null);
              setActionsOpen(true);
            }}
            title="More"
            aria-expanded={actionsOpen}
            className={`${sideBtn} absolute right-0 top-0.5`}
          >
            <EllipsisVertical size={18} />
          </button>

          <div className="flex animate-[jatext-slide-up_0.3s_ease-out] flex-col items-center">
            <button
              onClick={() => setShowProfile(true)}
              title="View profile"
              className="transition-transform duration-150 hover:scale-105 active:scale-95"
            >
              <Avatar
                src={other.avatar_url}
                name={nameOf(other)}
                size={44}
                presenceId={other.id}
                className="ring-[3px] ring-white/80 dark:ring-white/15"
              />
            </button>
            <button
              onClick={() => setShowProfile(true)}
              title="View profile"
              className="relative z-10 mt-1 flex items-center gap-1 rounded-full border border-black/5 bg-black text-white px-3 py-1 shadow-[0_4px_16px_rgba(0,0,0,0.10)] backdrop-blur-xl transition-transform duration-150 hover:scale-[1.03] active:scale-95 dark:border-white/10 dark:bg-black"
            >
              <span
                title={handle(other)}
                className="max-w-[180px] truncate text-[13px] font-semibold"
              >
                {nameOf(other)}
              </span>
              <ChevronRight
                size={13}
                className="shrink-0 text-black/35 dark:text-white/35"
              />
            </button>
          </div>
        </div>
      </header>

      {pinCur && (
        <button
          type="button"
          onClick={() => {
            jumpToMessage(pinCur.message_id);
            setPinIndex((i) => i + 1);
          }}
          title="Go to pinned message"
          className="absolute left-1/2 top-[calc(max(2.5rem,env(safe-area-inset-top))+7rem)] z-20 flex max-w-[78%] -translate-x-1/2 items-center gap-2 rounded-full border border-black/5 bg-white/85 px-3.5 py-1.5 text-[12px] text-[#1D1D1F] shadow-[0_4px_16px_rgba(0,0,0,0.10)] backdrop-blur-xl transition-transform duration-150 hover:scale-[1.02] active:scale-95 dark:border-white/10 dark:bg-[#1c1f24]/95 dark:text-white"
        >
          <Pin size={12} className="shrink-0 text-[#007AFF]" />
          <span className="truncate">{pinContent}</span>
          {pinned.length > 1 && (
            <span className="shrink-0 text-black/40 dark:text-white/40">
              {(pinIndex % pinned.length) + 1}/{pinned.length}
            </span>
          )}
        </button>
      )}

      <div
        ref={scrollRef}
        className="absolute inset-0 transform-gpu overscroll-contain overflow-y-auto px-4 pt-[max(8rem,env(safe-area-inset-top))] md:px-8"
        style={{ paddingBottom: composerPad }}
      >
        {loaded && visible.length === 0 && (
          <div className="flex h-full animate-[jatext-fade-in_0.3s_ease-out] items-center justify-center">
            <div className="text-center">
              <div className="text-[15px] font-medium text-black/50 dark:text-white/50">
                No messages yet
              </div>
              <div className="mt-1 text-[13px] text-black/35 dark:text-white/35">
                Say hello to {nameOf(other)}.
              </div>
            </div>
          </div>
        )}
        {!loaded && (
          <div className="flex h-full items-center justify-center text-[13px] text-black/30 dark:text-white/30">
            Loading...
          </div>
        )}

        {visible.map((m, i) => {
          const prev = visible[i - 1];
          const next = visible[i + 1];
          const mine = m.sender_id === user.id;
          // Chat bubble style this message was sent with (null = default blue).
          const look = bubbleLook(m.bubble_style);
          const cd = new Date(m.created_at);
          const id = dbId(m);
          const isSelected = selectMode && selected.has(id);
          // Receipt for my newest sent message: read beats delivered, and neither
          // shows until the other person's marks reach this message's time.
          const sentAt = new Date(m.created_at).getTime();
          const receipt =
            mine && id === statusId && !m.pending && !m.failed
              ? otherMarks.read >= sentAt
                ? "read"
                : otherMarks.delivered >= sentAt
                  ? "delivered"
                  : null
              : null;

          const prevGap = prev
            ? cd.getTime() - new Date(prev.created_at).getTime() > THIRTY_MIN ||
              startOfLocal(new Date(prev.created_at)) !== startOfLocal(cd)
            : true;
          const nextGap = next
            ? new Date(next.created_at).getTime() - cd.getTime() > THIRTY_MIN ||
              startOfLocal(new Date(next.created_at)) !== startOfLocal(cd)
            : true;

          const startGroup = !prev || prev.sender_id !== m.sender_id || prevGap;
          const endGroup = !next || next.sender_id !== m.sender_id || nextGap;
          const label = dividerLabel(prev, m);

          // Quoted parent for replies. Missing or hidden parents read as unavailable.
          const quoted = m.reply_to ? byId.get(m.reply_to) : undefined;
          const quoteGone = !!m.reply_to && !(quoted && visibleIds.has(m.reply_to));

          return (
            <div key={m.id} id={`msg-${id}`} className="animate-[jatext-pop-in_0.22s_ease-out]">
              {label && (
                <div className="py-3 text-center text-[11px] font-medium text-black/40 dark:text-white/40">
                  {label}
                </div>
              )}
              <div
                onClick={selectMode && !m.pending && !m.unsent_at ? () => toggleSelect(m) : undefined}
                className={`flex items-center gap-2 ${
                  mine ? "justify-end" : "justify-start"
                } ${startGroup ? "mt-1" : "mt-0.5"}`}
              >
                {selectMode && (
                  <span
                    className={`flex h-5 w-5 shrink-0 animate-[jatext-pop-in_0.18s_ease-out] items-center justify-center rounded-full border transition-colors duration-150 ${
                      isSelected
                        ? "border-[#007AFF] bg-[#007AFF] text-white"
                        : "border-black/25 dark:border-white/30"
                    }`}
                  >
                    {isSelected && <Check size={12} />}
                  </span>
                )}
                {mine && m.failed && (
                  <button
                    type="button"
                    onClick={() => retry(m)}
                    aria-label="Not sent. Try again?"
                    className="flex h-5 w-5 shrink-0 animate-[jatext-pop-in_0.2s_ease-out] items-center justify-center rounded-full bg-red-500 text-[12px] font-bold leading-none text-white"
                  >
                    !
                  </button>
                )}
                <div className="max-w-[75%] md:max-w-[65%]">
                  {m.reply_to && (
                    <div
                      onClick={
                        quoted && !quoteGone
                          ? () => jumpToMessage(dbId(quoted))
                          : undefined
                      }
                      className={`mb-1 rounded-xl border-l-2 px-2.5 py-1 text-[12px] leading-snug transition-colors ${
                        mine
                          ? "ml-auto border-white/70 bg-black text-white/85"
                          : "border-[#007AFF] bg-black text-white/85"
                      } ${quoted && !quoteGone ? "cursor-pointer active:opacity-70" : ""}`}
                    >
                      {quoteGone || !quoted ? (
                        <div className="italic">Original message unavailable</div>
                      ) : quoted.unsent_at ? (
                        <div className="italic">{UNSENT_TEXT}</div>
                      ) : (
                        <>
                          <div className="font-semibold">
                            {quoted.sender_id === user.id ? "You" : nameOf(other)}
                          </div>
                          <div className="line-clamp-2 break-words">
                            {quoted.content}
                          </div>
                        </>
                      )}
                    </div>
                  )}
                  <div
                    onContextMenu={(e) => {
                      if (m.unsent_at) return;
                      e.preventDefault();
                      openMenu(m, e.clientX, e.clientY);
                    }}
                    onTouchStart={(e) => {
                      if (selectMode || m.pending || m.unsent_at) return;
                      const t = e.touches[0];
                      const x = t.clientX;
                      const y = t.clientY;
                      cancelTouch();
                      setPressId(id);
                      touchTimer.current = window.setTimeout(() => {
                        setPressId(null);
                        openMenu(m, x, y);
                      }, LONG_PRESS_MS);
                    }}
                    onTouchMove={cancelTouch}
                    onTouchEnd={cancelTouch}
                    onTouchCancel={cancelTouch}
                    onClick={
                      mine && m.failed ? () => retry(m) : undefined
                    }
                    style={look?.style}
                    className={`select-none whitespace-pre-wrap break-words rounded-2xl text-[15px] leading-snug transition-[transform,opacity] duration-200 [-webkit-touch-callout:none] ${
                      look
                        ? look.className
                        : `px-3.5 py-2 ${
                            mine
                              ? `bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-white shadow-[0_2px_10px_rgba(0,122,255,0.30)] ${endGroup ? "rounded-br-sm" : ""}`
                              : `border border-black/5 bg-white/85 text-[#1D1D1F] shadow-[0_2px_10px_rgba(0,0,0,0.05)] backdrop-blur-md dark:border-white/10 dark:bg-[#1c1f24]/80 dark:text-white ${endGroup ? "rounded-bl-sm" : ""}`
                          }`
                    } ${m.pending && !m.failed ? "opacity-70" : ""} ${
                      m.failed ? "cursor-pointer ring-1 ring-red-400" : ""
                    } ${pressId === id ? "scale-[0.97]" : ""} ${
                      isSelected || flashId === id ? "ring-2 ring-[#007AFF]" : ""
                    }`}
                  >
                    {m.is_forwarded && !m.unsent_at && (
                      <div className="mb-0.5 flex items-center gap-1 text-[11px] italic opacity-70">
                        <Forward size={11} />
                        Forwarded
                      </div>
                    )}
                    {!m.unsent_at && m.attachments && m.attachments.length > 0 && (
                      <AttachmentList items={m.attachments} mine={mine} />
                    )}
                    {!m.unsent_at &&
                      m.attachments?.some((a) => a.kind === "audio") &&
                      (transcribing[dbId(m)] || transcripts[dbId(m)]) && (
                        <div
                          className={`mb-1 rounded-xl px-2.5 py-1.5 text-[13px] italic ${
                            mine ? "bg-white/15" : "bg-black/5 dark:bg-white/10"
                          }`}
                        >
                          {transcribing[dbId(m)] ? "Transcribing…" : transcripts[dbId(m)]}
                        </div>
                      )}
                    {m.unsent_at ? (
                      <span className="italic opacity-70">{UNSENT_TEXT}</span>
                    ) : m.poll ? (
                      <PollBlock
                        messageId={m.id}
                        poll={m.poll}
                        votes={polls.votes[m.id] ?? []}
                        meId={user.id}
                        mine={mine}
                        onVote={async (pid, option) => {
                          const err = await polls.cast(pid, option);
                          if (err) setNotice(err);
                        }}
                        onEnd={endPoll}
                      />
                    ) : (
                      m.content
                    )}
                    {/* Footer: star and time sit in their own space at the bottom right. */}
                    <span className="float-right ml-3 mt-1 flex translate-y-px items-center gap-1 text-[11px] leading-none">
                      {starredIds.has(id) && <Star size={11} fill="currentColor" className="opacity-60" />}
                      <span className="opacity-60">{timeShort(m.created_at)}</span>
                    </span>
                  </div>
                  {m.failed && (
                    <button
                      type="button"
                      onClick={() => retry(m)}
                      className="mt-0.5 block w-full animate-[jatext-pop-in_0.2s_ease-out] text-right text-[11px] font-semibold text-red-500 hover:underline"
                    >
                      Not sent. Try again?
                    </button>
                  )}
                  {receipt && (
                    <div
                      key={receipt}
                      className="mt-0.5 flex animate-[jatext-pop-in_0.2s_ease-out] items-center justify-end gap-1 text-[11px] font-medium"
                    >
                      <span
                        className={receipt === "read" ? "text-[#007AFF]" : "text-black/45 dark:text-white/50"}
                      >
                        {receipt === "read" ? "Read" : "Delivered"}
                      </span>
                    </div>
                  )}
                </div>
              </div>
            </div>
          );
        })}

        {/* Typing indicator */}
        {otherTyping && loaded && (
          <div className="mt-1 flex animate-[jatext-pop-in_0.2s_ease-out] justify-start">
            <div className="flex items-center gap-1 rounded-2xl rounded-bl-sm border border-black/5 bg-white/85 px-4 py-3 shadow-[0_2px_10px_rgba(0,0,0,0.05)] backdrop-blur-md dark:border-white/10 dark:bg-[#1c1f24]/80">
              {[0, 1, 2].map((i) => (
                <span
                  key={i}
                  style={{ animationDelay: `${i * 0.18}s` }}
                  className="h-2 w-2 animate-[jatext-typing_1.2s_ease-in-out_infinite] rounded-full bg-black/45 dark:bg-white/55"
                />
              ))}
            </div>
          </div>
        )}
      </div>

      {/* Undo bar for unsend (5 seconds) */}
      {pending && (
        <div className="pointer-events-none absolute inset-x-0 bottom-[calc(max(1rem,env(safe-area-inset-bottom))+5.5rem)] z-30 flex justify-center px-3">
          <UndoToast
            key={`${pending.mode}-${pending.ids.join(",")}`}
            label={
              pending.mode === "everyone"
                ? "Unsent for everyone"
                : "Unsent for you"
            }
            onUndo={undoUnsend}
          />
        </div>
      )}

      {/* Input pill, or the select bar while selecting messages */}
      {selectMode ? (
        <div
          ref={setComposerEl}
          className="absolute inset-x-0 bottom-[max(1rem,env(safe-area-inset-bottom))] z-20 flex justify-center px-3"
        >
          <div className="flex w-full max-w-xl items-center justify-between gap-2 rounded-full border border-white/60 bg-white/85 py-2 pl-3 pr-2 shadow-[0_8px_32px_rgba(0,0,0,0.08)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#1a1d22]/90">
            <button
              type="button"
              onClick={exitSelect}
              className="rounded-full px-3 py-1.5 text-[15px] font-medium text-[#007AFF]"
            >
              Cancel
            </button>
            <span className="text-[14px] font-medium text-black/60 dark:text-white/60">
              {selected.size} selected
            </span>
            <button
              type="button"
              onClick={selectAllVisible}
              className="rounded-full px-3 py-1.5 text-[14px] font-medium text-[#007AFF] transition-transform active:scale-95"
            >
              All
            </button>
            <button
              type="button"
              disabled={selected.size === 0}
              onClick={startSelectUnsend}
              className="flex items-center gap-1.5 rounded-full bg-red-500 px-4 py-1.5 text-[14px] font-semibold text-white shadow-[0_2px_10px_rgba(239,68,68,0.30)] disabled:opacity-40"
            >
              <Trash2 size={14} />
              Unsend
            </button>
          </div>
        </div>
      ) : blockedByMe ? (
        <div
          ref={setComposerEl}
          className="absolute inset-x-0 bottom-[max(1rem,env(safe-area-inset-bottom))] z-20 flex justify-center px-3"
        >
          <div className="flex w-full max-w-xl animate-[jatext-pop-in_0.18s_ease-out] flex-col items-center gap-3 rounded-2xl border border-white/60 bg-white/85 px-4 py-3.5 text-center shadow-[0_8px_32px_rgba(0,0,0,0.06)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#1a1d22]/90">
            <p className="text-[14px] text-[#1D1D1F] dark:text-white">
              You have blocked {nameOf(other)}. You won&apos;t be able to chat.
            </p>
            <div className="flex w-full gap-2">
              <button type="button" className={btnPlain} onClick={() => void toggleBlock()}>
                Unblock
              </button>
              <button
                type="button"
                className={btnDanger}
                onClick={() => setConfirmAct({ kind: "delete", stage: 1 })}
              >
                Delete chat
              </button>
            </div>
          </div>
        </div>
      ) : (
        <form
          ref={setComposerEl}
          onSubmit={(e) => {
            e.preventDefault();
            if (picked.length > 0) void sendPicked();
            else void send();
          }}
          className="absolute inset-x-0 bottom-[max(1rem,env(safe-area-inset-bottom))] z-20 flex flex-col items-center gap-2 px-3"
        >
          <input
            ref={fileInputRef}
            type="file"
            multiple
            className="hidden"
            onChange={(e) => {
              addPicked(Array.from(e.target.files ?? []));
              e.target.value = "";
            }}
          />
          {picked.length > 0 && (
            <div className="flex w-full max-w-xl animate-[jatext-pop-in_0.18s_ease-out] flex-wrap gap-2 rounded-2xl border border-white/60 bg-white/85 p-2 shadow-[0_8px_32px_rgba(0,0,0,0.06)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#1a1d22]/90">
              {picked.map((p) => (
                <div key={p.id} className="flex items-center gap-2 rounded-xl bg-black/5 p-1 pr-1.5 text-[12px] dark:bg-white/10">
                  {p.preview ? (
                    // eslint-disable-next-line @next/next/no-img-element
                    <img src={p.preview} alt="" className="h-12 w-12 rounded-lg object-cover" />
                  ) : (
                    <span className="flex h-12 w-12 items-center justify-center rounded-lg bg-black/5 dark:bg-white/10">
                      <FileText size={18} />
                    </span>
                  )}
                  <div className="max-w-[140px]">
                    <div className="truncate font-medium text-[#1D1D1F] dark:text-white">{p.file.name}</div>
                    <div className="text-black/50 dark:text-white/50">{formatBytes(p.file.size)}</div>
                  </div>
                  <button
                    type="button"
                    onClick={() => removePicked(p.id)}
                    title="Remove"
                    className="flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-black/10 text-black/60 dark:bg-white/15 dark:text-white/70"
                  >
                    <X size={11} />
                  </button>
                </div>
              ))}
            </div>
          )}
          <ScheduledList conversationId={conversation.id} meId={user.id} refreshKey={scheduleRefresh} />
          {(sanctionActive || notice) && (
            <div className="flex w-full max-w-xl animate-[jatext-pop-in_0.18s_ease-out] items-center justify-center rounded-2xl border border-white/60 bg-white/85 px-4 py-2 text-center text-[13px] text-[#1D1D1F] shadow-[0_8px_32px_rgba(0,0,0,0.06)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#1a1d22]/90 dark:text-white">
              {sanctionActive
                ? `You're ${sanction?.kind === "ban" ? "banned" : "timed out"} from sending messages until ${sanctionUntil}.`
                : notice}
            </div>
          )}
          {replyTo && (
            <div className="flex w-full max-w-xl animate-[jatext-pop-in_0.18s_ease-out] items-center gap-2 rounded-2xl border border-white/60 bg-white/85 px-3 py-2 shadow-[0_8px_32px_rgba(0,0,0,0.06)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#1a1d22]/90">
              <div className="min-w-0 flex-1 border-l-2 border-[#007AFF] pl-2">
                <div className="text-[12px] font-semibold text-[#007AFF]">
                  Replying to{" "}
                  {replyTo.sender_id === user.id ? "yourself" : nameOf(other)}
                </div>
                <div className="truncate text-[13px] text-black/60 dark:text-white/60">
                  {replySnippet}
                </div>
              </div>
              <button
                type="button"
                onClick={() => setReplyTo(null)}
                title="Cancel reply"
                className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-black/5 text-black/55 dark:bg-white/10 dark:text-white/60"
              >
                <X size={14} />
              </button>
            </div>
          )}
          <div className="flex w-full max-w-xl transform-gpu items-end gap-2 rounded-full border border-white/60 bg-white/75 py-2 pl-2 pr-2 shadow-[inset_0_1px_0_rgba(255,255,255,0.9),0_8px_32px_rgba(0,0,0,0.06)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#1a1d22]/85 dark:shadow-[inset_0_1px_0_rgba(255,255,255,0.06),0_8px_32px_rgba(0,0,0,0.5)]">
            <PlusMenu
              onPick={(choice: PlusChoice) => {
                if (choice === "schedule") setShowSchedule(true);
                else if (choice === "attachments") fileInputRef.current?.click();
                else if (choice === "poll") setShowPoll(true);
              }}
            />
            {rec && (
              <div className="flex min-h-9 flex-1 items-center gap-2 px-2">
                <span className="h-2.5 w-2.5 shrink-0 animate-pulse rounded-full bg-[#FF3B30]" />
                <span className="text-[15px] tabular-nums text-[#1D1D1F] dark:text-white">
                  {formatDuration((Date.now() - rec.startedAt) / 1000)}
                </span>
                <span className="truncate text-[13px] text-black/50 dark:text-white/50">Recording…</span>
              </div>
            )}
            {!rec && (
            <textarea
              ref={taRef}
              rows={1}
              value={text}
              onChange={onChange}
              onKeyDown={onKeyDown}
              disabled={sanctionActive}
              placeholder={sanctionActive ? "Messaging paused" : "Message"}
              className="max-h-40 flex-1 resize-none bg-transparent px-1 py-1.5 text-[16px] text-[#1D1D1F] outline-none placeholder:text-black/30 dark:text-white dark:placeholder:text-white/30"
            />
            )}
            {rec ? (
              <div className="flex shrink-0 items-center gap-1.5">
                <button
                  type="button"
                  onClick={() => stopRecording(true)}
                  title="Cancel voice note"
                  className="flex h-9 w-9 items-center justify-center rounded-full bg-black/5 text-black/55 transition-transform duration-150 active:scale-90 dark:bg-white/10 dark:text-white/60"
                >
                  <X size={17} />
                </button>
                <button
                  type="button"
                  onClick={() => stopRecording(false)}
                  title="Send voice note"
                  className="flex h-9 w-9 animate-[jatext-pop-in_0.15s_ease-out] items-center justify-center rounded-full bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-white shadow-[0_2px_10px_rgba(0,122,255,0.35)]"
                >
                  <ArrowUp size={18} />
                </button>
              </div>
            ) : text.trim().length > 0 || picked.length > 0 ? (
              <button
                type="submit"
                title="Send"
                className="flex h-9 w-9 shrink-0 animate-[jatext-pop-in_0.15s_ease-out] items-center justify-center rounded-full bg-gradient-to-b from-[#1A88FF] to-[#007AFF] text-white shadow-[0_2px_10px_rgba(0,122,255,0.35)]"
              >
                <ArrowUp size={18} />
              </button>
            ) : (
              <button
                type="button"
                onClick={() => void startRecording()}
                title="Voice note"
                className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full text-black/45 transition-colors hover:bg-black/5 dark:text-white/45 dark:hover:bg-white/10"
              >
                <Mic size={19} />
              </button>
            )}
          </div>
        </form>
      )}

      {/* Chat actions (the ⋮ button). Closes on any outside tap. */}
      {actionsOpen && (
        <>
          <div
            className="fixed inset-0 z-[25]"
            onClick={closeActions}
            onContextMenu={(e) => {
              e.preventDefault();
              closeActions();
            }}
          />
          <div
            style={{
              top: actionsPos?.top ?? 0,
              right: actionsPos?.right ?? 0,
              transformOrigin: "top right",
            }}
            className={`fixed z-30 w-60 overflow-hidden rounded-2xl border border-black/5 bg-white/92 py-1 shadow-[0_18px_50px_rgba(0,0,0,0.22)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#1c1f24]/95 ${
              actionsLeaving
                ? "animate-[jatext-fade-out_0.16s_ease-in_forwards]"
                : "animate-[jatext-pop-in_0.18s_ease-out]"
            }`}
          >
            {actionItems.map((it) => (
              <button
                key={it.key}
                type="button"
                disabled={it.soon}
                onClick={it.run}
                className={`flex h-11 w-full items-center justify-between px-4 text-[15px] transition-[transform,background-color] duration-150 active:scale-[0.97] ${
                  it.soon
                    ? "cursor-default text-black/35 dark:text-white/35"
                    : it.danger
                      ? "text-red-500 hover:bg-red-500/10"
                      : "text-[#1D1D1F] hover:bg-black/5 dark:text-white dark:hover:bg-white/10"
                }`}
              >
                <span>{it.label}</span>
                {it.soon ? (
                  <span className="text-[11px] font-medium">Soon</span>
                ) : (
                  <span className="opacity-70">{it.icon}</span>
                )}
              </button>
            ))}
          </div>
        </>
      )}

      {/* Long-press / right-click menu */}
      {menu && (
        <div
          className="fixed inset-0 z-50"
          onClick={closeMenu}
          onContextMenu={(e) => {
            e.preventDefault();
            closeMenu();
          }}
        >
          {(() => {
            const items = menuItems(menu.msg);
            const pos = menuPos(menu.x, menu.y, items.length);
            return (
              <div
                onClick={(e) => e.stopPropagation()}
                style={{ left: pos.left, top: pos.top }}
                className={`fixed w-56 overflow-hidden rounded-2xl border border-black/5 bg-white/92 py-1 shadow-[0_18px_50px_rgba(0,0,0,0.22)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#1c1f24]/95 ${
                  menuLeaving
                    ? "animate-[jatext-fade-out_0.16s_ease-in_forwards]"
                    : "animate-[jatext-pop-in_0.18s_ease-out]"
                }`}
              >
                {items.map((it) => (
                  <button
                    key={it.key}
                    type="button"
                    disabled={it.soon}
                    onClick={it.run}
                    className={`flex h-11 w-full items-center justify-between px-4 text-[15px] transition-colors ${
                      it.soon
                        ? "cursor-default text-black/35 dark:text-white/35"
                        : it.danger
                          ? "text-red-500 hover:bg-red-500/10"
                          : "text-[#1D1D1F] hover:bg-black/5 dark:text-white dark:hover:bg-white/10"
                    }`}
                  >
                    <span>{it.label}</span>
                    {it.soon ? (
                      <span className="text-[11px] font-medium">Soon</span>
                    ) : (
                      <span className="opacity-70">{it.icon}</span>
                    )}
                  </button>
                ))}
              </div>
            );
          })()}
        </div>
      )}

      {/* Unsend: choose scope (from the message menu) */}
      {unsend && unsend.step === "choose" && (
        <Sheet title="Do you want to..." onClose={() => setUnsend(null)}>
          <button
            type="button"
            className={btnDanger}
            onClick={() =>
              setUnsend({
                ids: unsend.ids,
                step: "confirm",
                mode: "everyone",
                scope: "menu",
              })
            }
          >
            Unsend for everyone
          </button>
          <button
            type="button"
            className={btnPlain}
            onClick={() =>
              setUnsend({
                ids: unsend.ids,
                step: "confirm",
                mode: "me",
                scope: "menu",
              })
            }
          >
            Unsend for me
          </button>
          <button
            type="button"
            onClick={() => setUnsend(null)}
            className="py-2 text-[15px] font-medium text-[#007AFF]"
          >
            Cancel
          </button>
        </Sheet>
      )}

      {/* Unsend: final yes / no */}
      {unsend && unsend.step === "confirm" && (
        <Sheet
          title={
            unsend.scope === "menu"
              ? `Are you sure to unsend for ${unsend.mode === "everyone" ? "everyone" : "me"}?`
              : `Unsend for ${unsend.mode === "everyone" ? "everyone" : "me"}?`
          }
          onClose={() => setUnsend(null)}
        >
          <button type="button" className={btnDanger} onClick={confirmUnsend}>
            Yes
          </button>
          <button
            type="button"
            className={btnPlain}
            onClick={() => setUnsend(null)}
          >
            No
          </button>
        </Sheet>
      )}

      {/* Forward: pick a conversation */}
      {forwardText !== null && (
        <Sheet title="Forward to..." onClose={() => setForwardText(null)}>
          <div className="flex max-h-72 flex-col gap-2 overflow-y-auto">
            {conversations
              .filter((c) => c.id !== conversation.id)
              .map((c) => (
                <button
                  key={c.id}
                  type="button"
                  className={`${btnPlain} flex items-center gap-3 px-3.5 text-left`}
                  onClick={() => {
                    const content = forwardText;
                    setForwardText(null);
                    void forwardTo(c.id, content);
                  }}
                >
                  <Avatar src={c.other.avatar_url} name={nameOf(c.other)} size={36} />
                  <span className="min-w-0 truncate">{nameOf(c.other)}</span>
                </button>
              ))}
            {conversations.filter((c) => c.id !== conversation.id).length ===
              0 && (
              <div className="py-2 text-center text-[13px] text-black/50 dark:text-white/50">
                No other chats yet.
              </div>
            )}
          </div>
        </Sheet>
      )}

      {showPoll && (
        <PollModal
          conversationId={conversation.id}
          onClose={() => setShowPoll(false)}
          onSent={() => setNotice("Poll sent.")}
        />
      )}

      {showSchedule && (
        <ScheduleModal
          conversationId={conversation.id}
          onClose={() => setShowSchedule(false)}
          onScheduled={() => {
            setNotice("Message scheduled.");
            setScheduleRefresh((n) => n + 1);
          }}
        />
      )}

      {searchOpen && (
        <SearchPanel
          messages={visible}
          me={user.id}
          other={other}
          onPick={(id) => {
            setSearchOpen(false);
            jumpToMessage(id);
          }}
          onClose={() => setSearchOpen(false)}
        />
      )}

      {reportOpen && (
        <ReportUserModal
          reporterId={user.id}
          targetId={other.id}
          targetName={nameOf(other)}
          onClose={() => setReportOpen(false)}
          onSent={(msg) => {
            setReportOpen(false);
            setNotice(msg);
          }}
        />
      )}

      {confirmAct && (
        <Sheet
          title={
            confirmAct.stage === 2
              ? "Are you absolutely sure?"
              : confirmAct.kind === "clear"
                ? "Clear this chat?"
                : "Delete this chat?"
          }
          onClose={() => setConfirmAct(null)}
        >
          <p className="text-center text-[13px] leading-relaxed text-black/60 dark:text-white/60">
            {confirmAct.stage === 2
              ? "This cannot be undone."
              : confirmAct.kind === "clear"
                ? "This removes every message in this chat from your side only. The other person keeps theirs."
                : "This removes the chat from your list and hides its messages for you only. The other person keeps theirs."}
          </p>
          <button type="button" className={btnDanger} onClick={() => void confirmNext()}>
            {confirmAct.stage === 2
              ? confirmAct.kind === "clear"
                ? "Yes, clear chat"
                : "Yes, delete chat"
              : "Continue"}
          </button>
          <button type="button" className={btnPlain} onClick={() => setConfirmAct(null)}>
            Cancel
          </button>
        </Sheet>
      )}

      {bubbleOpen && (
        <BubbleStyleModal
          userId={user.id}
          current={user.bubble_style ?? null}
          onClose={() => setBubbleOpen(false)}
          onSaved={(key) => onBubbleSaved?.(key)}
        />
      )}

      {themeOpen && (
        <ChatThemeModal
          conversationId={conversation.id}
          userId={user.id}
          current={savedTheme}
          pick={shownTheme}
          onPick={(p) => setThemePick(p)}
          onSaved={(key, url) => onThemeChanged(conversation.id, key, url)}
          onClose={() => {
            setThemeOpen(false);
            setThemePick(null);
          }}
        />
      )}

      {showProfile && (
        <ProfileModal
          profile={other}
          canMessage={false}
          onClose={() => setShowProfile(false)}
        />
      )}
    </div>
  );
}

/** Search this chat's loaded messages. Tapping a result jumps to it. */
function SearchPanel({
  messages,
  me,
  other,
  onPick,
  onClose,
}: {
  messages: ChatMessage[];
  me: string;
  other: Conversation["other"];
  onPick: (id: string) => void;
  onClose: () => void;
}) {
  const [q, setQ] = useState("");
  const [leaving, setLeaving] = useState(false);
  const leave = () => {
    if (leaving) return;
    setLeaving(true);
    window.setTimeout(onClose, 160);
  };
  const term = q.trim().toLowerCase();
  // Newest first, capped so a broad search stays quick.
  const results = term
    ? messages
        .filter((m) => !m.unsent_at && m.content.toLowerCase().includes(term))
        .reverse()
        .slice(0, 100)
    : [];
  return (
    <div
      className={`fixed inset-0 z-50 flex items-end justify-center bg-black/25 px-3 pb-3 pt-16 md:items-center ${
        leaving ? "animate-[jatext-fade-out_0.16s_ease-in_forwards]" : "animate-[jatext-fade-in_0.15s_ease-out]"
      }`}
      onClick={leave}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        className={`flex max-h-full w-full max-w-md flex-col overflow-hidden rounded-3xl border border-white/60 bg-white/95 shadow-[0_20px_60px_rgba(0,0,0,0.25)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#1c1f24]/95 ${
          leaving
            ? "animate-[jatext-modal-out_0.16s_ease-in_forwards]"
            : "animate-[jatext-slide-up_0.25s_cubic-bezier(0.22,1,0.36,1)]"
        }`}
      >
        <div className="flex items-center gap-2 border-b border-black/5 px-4 py-3 dark:border-white/10">
          <Search size={16} className="shrink-0 text-black/40 dark:text-white/40" />
          <input
            autoFocus
            value={q}
            onChange={(e) => setQ(e.target.value)}
            placeholder={`Search ${nameOf(other)}'s chat`}
            className="min-w-0 flex-1 bg-transparent text-[15px] text-[#1D1D1F] outline-none placeholder:text-black/35 dark:text-white dark:placeholder:text-white/35"
          />
          <button
            type="button"
            onClick={leave}
            className="rounded-full px-2 py-1 text-[14px] font-medium text-[#007AFF] transition-transform active:scale-95"
          >
            Done
          </button>
        </div>
        <div className="flex-1 overflow-y-auto overscroll-contain p-2">
          {!term && (
            <div className="py-10 text-center text-[13px] text-black/40 dark:text-white/40">
              Type to search this chat.
            </div>
          )}
          {term && results.length === 0 && (
            <div className="py-10 text-center text-[13px] text-black/40 dark:text-white/40">
              No messages match &ldquo;{q.trim()}&rdquo;.
            </div>
          )}
          {results.map((m, i) => (
            <button
              key={dbId(m)}
              type="button"
              onClick={() => onPick(dbId(m))}
              style={{ animationDelay: `${Math.min(i, 10) * 20}ms` }}
              className="flex w-full animate-[jatext-fade-in_0.2s_ease-out_both] flex-col items-start gap-0.5 rounded-2xl px-3 py-2.5 text-left transition-transform duration-150 active:scale-[0.98] hover:bg-black/5 dark:hover:bg-white/10"
            >
              <span className="text-[12px] font-semibold text-[#007AFF]">
                {m.sender_id === me ? "You" : nameOf(other)}
              </span>
              <span className="line-clamp-2 text-[14px] text-[#1D1D1F] dark:text-white">{m.content}</span>
              <span className="text-[11px] text-black/40 dark:text-white/40">
                {dayLabel(m.created_at)} {timeShort(m.created_at)}
              </span>
            </button>
          ))}
        </div>
      </div>
    </div>
  );
}

function Sheet({
  title,
  onClose,
  children,
}: {
  title: string;
  onClose: () => void;
  children: ReactNode;
}) {
  const [leaving, setLeaving] = useState(false);
  // Play the exit animation, then let the parent unmount the sheet.
  const leave = () => {
    if (leaving) return;
    setLeaving(true);
    window.setTimeout(onClose, 160);
  };
  return (
    <div
      className={`fixed inset-0 z-50 flex items-center justify-center bg-black/25 px-4 ${
        leaving
          ? "animate-[jatext-fade-out_0.16s_ease-in_forwards]"
          : "animate-[jatext-fade-in_0.15s_ease-out]"
      }`}
      onClick={leave}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        className={`w-full max-w-sm rounded-3xl border border-white/60 bg-white/92 p-5 shadow-[0_20px_60px_rgba(0,0,0,0.25)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#1c1f24]/95 ${
          leaving
            ? "animate-[jatext-modal-out_0.16s_ease-in_forwards]"
            : "animate-[jatext-modal-in_0.22s_cubic-bezier(0.22,1,0.36,1)]"
        }`}
      >
        <div className="text-center text-[16px] font-semibold text-[#1D1D1F] dark:text-white">
          {title}
        </div>
        <div className="mt-4 flex flex-col gap-2">{children}</div>
      </div>
    </div>
  );
}

/** Shows a shrinking bar for the undo window. */
function UndoToast({ label, onUndo }: { label: string; onUndo: () => void }) {
  const [w, setW] = useState(100);
  useEffect(() => {
    const t = window.setTimeout(() => setW(0), 30);
    return () => window.clearTimeout(t);
  }, []);
  return (
    <div className="pointer-events-auto flex w-64 animate-[jatext-pop-in_0.2s_ease-out] flex-col overflow-hidden rounded-2xl border border-black/5 bg-white/92 shadow-[0_12px_40px_rgba(0,0,0,0.18)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#1c1f24]/95">
      <div className="flex items-center justify-between px-4 py-2.5 text-[14px] text-[#1D1D1F] dark:text-white">
        <span>{label}</span>
        <button
          type="button"
          onClick={onUndo}
          className="font-semibold text-[#007AFF]"
        >
          Undo
        </button>
      </div>
      <div className="h-[3px] w-full bg-black/5 dark:bg-white/10">
        <div
          className="h-full bg-[#007AFF]"
          style={{ width: `${w}%`, transition: `width ${UNDO_MS}ms linear` }}
        />
      </div>
    </div>
  );
}

/** Pictures in a grid, voice notes as players, other files as download rows. */
function AttachmentList({ items, mine }: { items: Attachment[]; mine: boolean }) {
  const images = items.filter((a) => a.kind === "image" && a.url);
  const others = items.filter((a) => a.kind !== "image");
  const chip = mine ? "bg-white/15" : "bg-black/5 dark:bg-white/10";
  return (
    <div className="mb-1 flex flex-col gap-1.5">
      {images.length > 0 && (
        <div className={`grid gap-1 ${images.length === 1 ? "grid-cols-1" : "grid-cols-2"}`}>
          {images.map((a, i) => (
            // eslint-disable-next-line @next/next/no-img-element
            <img
              key={`${a.url}-${i}`}
              src={a.url}
              alt={a.name}
              draggable={false}
              className="max-h-64 w-full rounded-xl object-cover"
            />
          ))}
        </div>
      )}
      {others.map((a, i) =>
        a.kind === "audio" ? (
          <VoiceNote key={`${a.url}-${i}`} src={a.url} duration={a.duration} mine={mine} />
        ) : (
          <a
            key={`${a.url}-${i}`}
            href={a.url || undefined}
            target="_blank"
            rel="noopener noreferrer"
            download={a.name}
            className={`flex items-center gap-2 rounded-xl px-2.5 py-2 text-[13px] ${chip}`}
          >
            <FileText size={16} className="shrink-0" />
            <span className="min-w-0 flex-1 truncate">{a.name}</span>
            <span className="shrink-0 text-[11px] opacity-60">{formatBytes(a.size)}</span>
          </a>
        )
      )}
    </div>
  );
}
