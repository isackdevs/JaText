package com.jmrc.jatext

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.material.icons.filled.Mic
import kotlinx.coroutines.Dispatchers
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import android.Manifest
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Forward
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Reply
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.viewModelScope
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.broadcast
import io.github.jan.supabase.realtime.broadcastFlow
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max

/** Readable end time for a sanction, in Malaysia time. */
fun untilText(iso: String?): String =
    iso?.let {
        runCatching {
            java.time.OffsetDateTime.parse(it)
                .atZoneSameInstant(java.time.ZoneId.of("Asia/Kuala_Lumpur"))
                .format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", java.util.Locale.US))
        }.getOrDefault(it)
    } ?: ""

/** One bubble. [key] is stable for the bubble's lifetime; [serverId] arrives after the insert confirms. */
data class Bubble(
    val key: String,
    val serverId: String?,
    val senderId: String,
    val content: String,
    val createdAt: String,
    val replyTo: String? = null,
    val pending: Boolean = false,
    val failed: Boolean = false,
    /** Unsent for everyone: shows the notice instead of text. */
    val unsent: Boolean = false,
    /** Forwarded copies show a "Forwarded" label above the text. */
    val forwarded: Boolean = false,
    /** Pictures, files and voice notes on this message. */
    val attachments: List<AttachmentRow> = emptyList(),
    /** Poll question and options. */
    val poll: PollData? = null,
    /** Bubble style this message was sent with (null = default blue). */
    val bubbleStyle: String? = null,
)

private fun bubbleOf(m: MessageRow): Bubble {
    val gone = m.unsent_at != null
    return Bubble(
        key = m.id,
        serverId = m.id,
        senderId = m.sender_id,
        content = if (gone) "" else m.content,
        createdAt = m.created_at,
        replyTo = m.reply_to,
        unsent = gone,
        forwarded = m.is_forwarded,
        attachments = m.attachments ?: emptyList(),
        poll = m.poll,
        bubbleStyle = m.bubble_style,
    )
}

/** Database id when confirmed, otherwise the local key. */
private fun idOf(b: Bubble): String = b.serverId ?: b.key

private const val THIRTY_MIN_MS = 30L * 60 * 1000
private const val TYPING_SEND_MS = 1800L
private const val TYPING_SHOW_MS = 2600L
private const val UNDO_MS = 5000
private const val MENU_OUT_MS = 160L
private const val UNSENT_TEXT = "This message was unsended."

/** The other person's delivered and read times in ms. 0 means none yet. */
private data class ReceiptMarks(val delivered: Long = 0L, val read: Long = 0L)

private fun markMs(iso: String?): Long = if (iso == null) 0L else parseMs(iso)

/** An unsend waiting out its undo window. [token] makes each request unique. */
private data class PendingUnsend(
    val ids: List<String>,
    val everyone: Boolean,
    val token: Long = System.nanoTime(),
    /** Original text by id, kept for Undo (unsend for everyone only). */
    val contents: Map<String, String> = emptyMap(),
)

private sealed interface UnsendFlow {
    data class Choose(val ids: List<String>) : UnsendFlow
    data class Confirm(val ids: List<String>, val everyone: Boolean, val fromSelect: Boolean) : UnsendFlow
}

private data class MenuAnchor(val bubble: Bubble, val rect: Rect)

private data class MenuItem(
    val label: String,
    val icon: ImageVector,
    val soon: Boolean,
    val danger: Boolean,
    val run: () -> Unit,
)

private fun applyIncoming(list: MutableList<Bubble>, m: MessageRow) {
    if (list.any { it.serverId == m.id }) return
    // Confirm the matching optimistic bubble in place (same key, no remount).
    val idx = list.indexOfFirst {
        it.pending && it.serverId == null && it.senderId == m.sender_id && it.content == m.content
    }
    if (idx >= 0) {
        list[idx] = list[idx].copy(serverId = m.id, createdAt = m.created_at, pending = false)
    } else {
        list.add(bubbleOf(m))
    }
}

@Composable
fun ChatScreen(
    vm: AppViewModel,
    me: ProfileRow,
    conv: ConvUi,
    dark: Boolean,
    showBack: Boolean,
    onBack: () -> Unit,
    onPeople: () -> Unit,
    jump: JumpTo? = null,
    onJumpDone: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val bubbles = remember(conv.id) { mutableStateListOf<Bubble>() }
    val hiddenIds = remember(conv.id) { mutableStateListOf<String>() }
    var loaded by remember(conv.id) { mutableStateOf(false) }
    var text by remember(conv.id) { mutableStateOf(Drafts.get(conv.id)) }
    // Keep the unsent text as a draft for this conversation, and clear it when sent.
    LaunchedEffect(conv.id, text) { Drafts.set(conv.id, text) }
    var otherTyping by remember(conv.id) { mutableStateOf(false) }
    var channelRef by remember(conv.id) { mutableStateOf<RealtimeChannel?>(null) }
    var lastTypingSent by remember(conv.id) { mutableLongStateOf(0L) }
    var showProfile by remember { mutableStateOf(false) }
    // + popup above the input bar, and the Schedule messages popup.
    var plusOpen by remember(conv.id) { mutableStateOf(false) }
    var scheduleOpen by remember(conv.id) { mutableStateOf(false) }
    var pollOpen by remember(conv.id) { mutableStateOf(false) }
    // Votes for the polls in this chat, by message id. Loaded, then kept live over realtime.
    val pollVotes = remember(conv.id) { mutableStateMapOf<String, List<PollVoteRow>>() }
    // End times of polls in this chat, by message id, once they are ended early or refreshed.
    val pollEnds = remember(conv.id) { mutableStateMapOf<String, String>() }
    // Voice-note transcripts kept on this device, and the notes being transcribed now.
    val transcripts = remember(conv.id) { mutableStateMapOf<String, String>().apply { putAll(Transcripts.load(context)) } }
    val transcribing = remember(conv.id) { mutableStateListOf<String>() }
    var scheduleRefresh by remember(conv.id) { mutableIntStateOf(0) }
    // Files picked for the next message, and the voice-note recorder.
    var picked by remember(conv.id) { mutableStateOf<List<PickedFile>>(emptyList()) }
    var recording by remember(conv.id) { mutableStateOf(false) }
    var recTick by remember(conv.id) { mutableLongStateOf(0L) }
    val voice = remember(conv.id) { VoiceRecorder(context) }

    // Chat header menu, search, report, block, and the two wipe confirmations.
    var actionsOpen by remember(conv.id) { mutableStateOf(false) }
    var searchOpen by remember(conv.id) { mutableStateOf(false) }
    var reportOpen by remember(conv.id) { mutableStateOf(false) }
    // Chat theme pop-up. themePick is the selection while it is open (null = saved theme).
    var themeOpen by remember(conv.id) { mutableStateOf(false) }
    var bubbleOpen by remember(conv.id) { mutableStateOf(false) }
    var themePick by remember(conv.id) { mutableStateOf<ThemePick?>(null) }
    val liveConv = vm.convs.firstOrNull { it.id == conv.id } ?: conv
    val savedTheme = ThemePick(liveConv.themeKey, liveConv.themeUrl)
    val shownTheme = themePick ?: savedTheme
    var wipe by remember(conv.id) { mutableStateOf<Wipe?>(null) }
    var wipeStage by remember(conv.id) { mutableIntStateOf(1) }
    var blockedByMe by remember(conv.id) { mutableStateOf(false) }

    // Message actions.
    var replyTo by remember(conv.id) { mutableStateOf<Bubble?>(null) }
    var menu by remember(conv.id) { mutableStateOf<MenuAnchor?>(null) }
    var selectMode by remember(conv.id) { mutableStateOf(false) }
    val selected = remember(conv.id) { mutableStateListOf<String>() }
    var unsend by remember(conv.id) { mutableStateOf<UnsendFlow?>(null) }
    var pending by remember(conv.id) { mutableStateOf<PendingUnsend?>(null) }
    // The other person's receipt marks for this chat. Drives Delivered and Read.
    var otherMarks by remember(conv.id) { mutableStateOf(ReceiptMarks()) }
    var forwardText by remember(conv.id) { mutableStateOf<String?>(null) }
    // Undo bar wording: true when the pending unsend is for everyone.
    var undoEveryone by remember(conv.id) { mutableStateOf(false) }
    // The menu fades out before it unmounts.
    var menuVisible by remember(conv.id) { mutableStateOf(false) }

    // Pins are mine only. Stars are mine only. Both are per user, across chats.
    val pinIds = remember(conv.id) { mutableStateListOf<String>() }
    val starIds = remember(conv.id) { mutableStateListOf<String>() }
    var pinCursor by remember(conv.id) { mutableIntStateOf(0) }
    var flashId by remember(conv.id) { mutableStateOf<String?>(null) }
    // My active timeout or ban. Enforced in the database too; this just explains the block.
    var sanction by remember(conv.id) { mutableStateOf<SanctionRow?>(null) }
    val sanctionActive = sanction?.let { parseMs(it.expires_at) > System.currentTimeMillis() } == true
    val undoProgress = remember(conv.id) { Animatable(1f) }

    val listState: LazyListState = rememberLazyListState()
    val other = conv.other
    val otherName = displayName(other)

    // Hide-for-me commits when its undo window ends. Unsend for everyone is already applied.
    fun commitUnsend(p: PendingUnsend) {
        if (p.everyone) return
        vm.viewModelScope.launch {
            p.ids.forEach { if (it !in hiddenIds) hiddenIds.add(it) }
            runCatching { Repo.hideMessages(me.id, p.ids) }
        }
    }

    // Unsend for everyone takes effect at once for every user. The text stays in
    // this screen so Undo can put it back.
    fun startUnsend(p: PendingUnsend) {
        pending?.let { commitUnsend(it) }
        if (!p.everyone) {
            pending = p
            return
        }
        val texts = HashMap<String, String>()
        for (i in bubbles.indices) {
            val b = bubbles[i]
            val id = idOf(b)
            if (id in p.ids && !b.unsent && b.serverId != null) {
                texts[id] = b.content
                bubbles[i] = b.copy(content = "", unsent = true)
            }
        }
        undoEveryone = true
        pending = p.copy(contents = texts)
        vm.viewModelScope.launch {
            texts.keys.forEach { id ->
                runCatching { Repo.unsendMessage(id) }.onFailure {
                    Toast.makeText(context, "Could not unsend. Try again.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Undo: put the text back on screen at once, then write it back to the database.
    fun undoPending() {
        val p = pending ?: return
        pending = null
        if (!p.everyone) return
        for (i in bubbles.indices) {
            val b = bubbles[i]
            val text = p.contents[idOf(b)] ?: continue
            bubbles[i] = b.copy(content = text, unsent = false)
        }
        vm.viewModelScope.launch {
            p.contents.forEach { (id, text) ->
                runCatching { Repo.restoreMessage(id, text) }
            }
        }
    }

    // Close the context menu with a fade, then unmount it.
    fun dismissMenu() {
        menuVisible = false
        vm.viewModelScope.launch {
            delay(MENU_OUT_MS)
            menu = null
        }
    }

    // Leaving the chat finishes any unsend still waiting on its timer.
    val latestPending by rememberUpdatedState(pending)
    DisposableEffect(conv.id) {
        onDispose { latestPending?.let { commitUnsend(it) } }
    }

    // Undo countdown: when it finishes, the unsend is committed.
    val currentPending = pending
    LaunchedEffect(currentPending) {
        val p = currentPending ?: return@LaunchedEffect
        undoProgress.snapTo(1f)
        undoProgress.animateTo(0f, tween(UNDO_MS, easing = LinearEasing))
        pending = null
        commitUnsend(p)
    }

    // History once per conversation (hidden messages stay out).
    LaunchedEffect(conv.id) {
        val hidden = runCatching { Repo.hiddenIds() }.getOrDefault(emptyList())
        hiddenIds.clear()
        hiddenIds.addAll(hidden)
        val rows = runCatching { Repo.messages(conv.id) }.getOrDefault(emptyList())
        bubbles.clear()
        bubbles.addAll(
            rows.filter { it.id !in hiddenIds }.map { bubbleOf(it) }
        )
        pinIds.clear()
        pinIds.addAll(runCatching { Repo.pinnedIds() }.getOrDefault(emptyList()))
        starIds.clear()
        starIds.addAll(runCatching { Repo.starredIds() }.getOrDefault(emptyList()))
        sanction = runCatching { Repo.activeSanction() }.getOrNull()
        runCatching { Repo.otherMarks(conv.id, me.id) }.getOrNull()?.let {
            otherMarks = ReceiptMarks(markMs(it.last_delivered_at), markMs(it.last_read_at))
        }
        loaded = true
    }

    // Reading: while this chat is on screen, mark it read. On load, on each new
    // message, and when the app comes back to the foreground.
    LaunchedEffect(conv.id, loaded, bubbles.size) {
        if (loaded) runCatching { Repo.markRead(conv.id) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (loaded) scope.launch { runCatching { Repo.markRead(conv.id) } }
    }

    // Whether I have blocked this person. Re-read on open and after any block change.
    LaunchedEffect(conv.id, BlockEvents.version) {
        blockedByMe = runCatching { Repo.isBlocked(other.id) }.getOrDefault(blockedByMe)
    }

    // Safety net: pull anything newer than the last confirmed message every 2s while
    // the chat is open. Realtime is still the fast path; this covers a dropped socket.
    LaunchedEffect(conv.id) {
        while (true) {
            delay(2000)
            if (!loaded) continue
            val since = bubbles.lastOrNull { it.serverId != null }?.createdAt
            val rows = runCatching { Repo.messagesSince(conv.id, since) }.getOrNull() ?: continue
            for (row in rows) {
                if (row.id !in hiddenIds) applyIncoming(bubbles, row)
            }
            // Poll votes refresh on this same pass, so no extra realtime channel is needed.
            val pollIds = bubbles.filter { it.poll != null && !it.unsent && it.serverId != null }.mapNotNull { it.serverId }
            if (pollIds.isNotEmpty()) {
                val votes = runCatching { Repo.pollVotes(pollIds) }.getOrNull()
                if (votes != null) for (id in pollIds) {
                    val fresh = votes.filter { it.message_id == id }
                    if (fresh != pollVotes[id]) pollVotes[id] = fresh
                }
                // Early ends by the sender arrive here too.
                val bodies = runCatching { Repo.pollEndings(pollIds) }.getOrNull()
                bodies?.forEach { row ->
                    val ends = row.poll?.ends_at
                    if (ends != null && pollEnds[row.id] != ends) pollEnds[row.id] = ends
                }
            }
        }
    }

    // Live messages, unsends from either side, and typing over broadcast (no database writes for typing).
    LaunchedEffect(conv.id) {
        val ch = supabase.channel("room:${conv.id}")
        val inserts = ch.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "messages"
        }
        val updates = ch.postgresChangeFlow<PostgresAction.Update>(schema = "public") {
            table = "messages"
        }
        val deletes = ch.postgresChangeFlow<PostgresAction.Delete>(schema = "public") {
            table = "messages"
        }
        val typing = ch.broadcastFlow<JsonObject>(event = "typing")
        val marks = ch.postgresChangeFlow<PostgresAction.Update>(schema = "public") {
            table = "conversation_participants"
        }

        var hideJob: Job? = null
        launch {
            inserts.collect { action ->
                val m = action.decodeRecord<MessageRow>()
                // RLS limits the feed to my chats; keep only this conversation's rows.
                if (m.conversation_id == conv.id && m.id !in hiddenIds) applyIncoming(bubbles, m)
            }
        }
        launch {
            updates.collect { action ->
                val m = action.decodeRecord<MessageRow>()
                val i = bubbles.indexOfFirst { it.serverId == m.id }
                if (i >= 0) {
                    val gone = m.unsent_at != null
                    bubbles[i] = bubbles[i].copy(
                        content = if (gone) "" else m.content,
                        unsent = gone,
                        forwarded = m.is_forwarded,
                        attachments = m.attachments ?: bubbles[i].attachments,
                    )
                }
            }
        }
        launch {
            deletes.collect { action ->
                val id = action.oldRecord["id"]?.jsonPrimitive?.content ?: return@collect
                bubbles.removeAll { it.serverId == id }
            }
        }
        // The other person's marks: their delivered and read times for this chat.
        launch {
            marks.collect { action ->
                val r = action.decodeRecord<ParticipantMarks>()
                if (r.conversation_id != conv.id || r.user_id == me.id) return@collect
                otherMarks = ReceiptMarks(
                    delivered = maxOf(otherMarks.delivered, markMs(r.last_delivered_at)),
                    read = maxOf(otherMarks.read, markMs(r.last_read_at)),
                )
            }
        }
        launch {
            typing.collect { payload ->
                val sender = payload["user_id"]?.jsonPrimitive?.content
                if (sender == null || sender == me.id) return@collect
                hideJob?.cancel()
                hideJob = launch {
                    otherTyping = true
                    delay(TYPING_SHOW_MS)
                    otherTyping = false
                }
            }
        }
        // Open the socket, then join. If the join fails, live updates fall back to the 2s poll.
        runCatching { supabase.realtime.connect() }
        runCatching { ch.subscribe() }
        channelRef = ch
        try {
            awaitCancellation()
        } finally {
            channelRef = null
            withContext(NonCancellable) { supabase.realtime.removeChannel(ch) }
        }
    }

    // Stay pinned to the newest message (index 0 in a reversed list).
    LaunchedEffect(bubbles.size, otherTyping) {
        if (bubbles.isNotEmpty() || otherTyping) listState.animateScrollToItem(0)
    }

    fun send(content: String, retryKey: String?, parentId: String?) {
        val clean = content.trim()
        if (clean.isEmpty() || sanctionActive || blockedByMe) return
        val key: String
        if (retryKey == null) {
            key = UUID.randomUUID().toString()
            text = ""
            replyTo = null
            bubbles.add(
                Bubble(
                    key,
                    null,
                    me.id,
                    clean,
                    java.time.OffsetDateTime.now().toString(),
                    replyTo = parentId,
                    pending = true,
                    bubbleStyle = me.bubble_style,
                )
            )
        } else {
            key = retryKey
            val i = bubbles.indexOfFirst { it.key == key }
            if (i >= 0) bubbles[i] = bubbles[i].copy(pending = true, failed = false)
        }
        scope.launch {
            try {
                val row = Repo.sendMessage(conv.id, me.id, clean, parentId, bubbleStyle = me.bubble_style)
                val i = bubbles.indexOfFirst { it.key == key }
                if (i >= 0 && bubbles[i].serverId == null) {
                    bubbles[i] = bubbles[i].copy(serverId = row.id, createdAt = row.created_at, pending = false)
                }
            } catch (e: Exception) {
                val i = bubbles.indexOfFirst { it.key == key }
                if (i >= 0) bubbles[i] = bubbles[i].copy(pending = false, failed = true)
            }
        }
        vm.reload()
    }

    // Pictures and files: one message holding the text and the files.
    fun sendAttached(caption: String, parts: List<Outgoing>) {
        if (sanctionActive || blockedByMe) return
        val key = UUID.randomUUID().toString()
        val parent = replyTo?.serverId
        bubbles.add(
            Bubble(
                key,
                null,
                me.id,
                caption,
                java.time.OffsetDateTime.now().toString(),
                replyTo = parent,
                pending = true,
                attachments = parts.map { AttachmentRow(it.kind, it.localUri, it.name, it.mime, it.size, it.duration) },
            )
        )
        scope.launch {
            try {
                val uploaded = parts.map { p ->
                    withContext(Dispatchers.IO) { uploadAttachment(me.id, p.read(), p.name, p.mime, p.kind, p.duration) }
                }
                val row = sendAttachedMessage(conv.id, me.id, caption, parent, uploaded)
                val i = bubbles.indexOfFirst { it.key == key }
                if (i >= 0 && bubbles[i].serverId == null) {
                    bubbles[i] = bubbles[i].copy(serverId = row.id, createdAt = row.created_at, pending = false, attachments = uploaded)
                }
            } catch (e: Exception) {
                val i = bubbles.indexOfFirst { it.key == key }
                if (i >= 0) bubbles[i] = bubbles[i].copy(pending = false, failed = true)
            }
        }
        vm.reload()
    }

    /** The send button and Enter: files go as one message, otherwise plain text. */
    fun sendComposer() {
        if (picked.isNotEmpty()) {
            val caption = text.trim()
            val batch = picked
            picked = emptyList()
            text = ""
            sendAttached(
                caption,
                batch.map { p ->
                    Outgoing(p.kind, p.name, p.mime, p.size, p.uri.toString(), null) {
                        context.contentResolver.openInputStream(p.uri)?.use { it.readBytes() } ?: ByteArray(0)
                    }
                },
            )
            replyTo = null
        } else {
            send(text, null, replyTo?.serverId)
        }
    }

    fun startVoice() {
        if (recording) return
        if (voice.start()) {
            recording = true
        } else {
            Toast.makeText(context, "Could not start recording.", Toast.LENGTH_SHORT).show()
        }
    }

    fun finishVoice(sendIt: Boolean) {
        val duration = (System.currentTimeMillis() - voice.startedAtMs()) / 1000.0
        val f = voice.stop()
        recording = false
        if (!sendIt || f == null) {
            voice.discard(f)
            return
        }
        sendAttached(
            "",
            listOf(
                Outgoing("audio", "voice-note.m4a", "audio/mp4", f.length(), Uri.fromFile(f).toString(), duration) { f.readBytes() },
            ),
        )
    }

    // Load votes for the polls in this chat whenever the set of polls changes.
    val pollKey = bubbles
        .filter { it.poll != null && !it.unsent && it.serverId != null }
        .joinToString(",") { it.serverId!! }
    LaunchedEffect(pollKey) {
        if (pollKey.isEmpty()) return@LaunchedEffect
        val ids = pollKey.split(",")
        val rows = runCatching { Repo.pollVotes(ids) }.getOrNull() ?: return@LaunchedEffect
        for (id in ids) pollVotes[id] = rows.filter { it.message_id == id }
    }

    // The sender ends a poll now. The end time is set to now for everyone on the next refresh.
    fun endPoll(messageId: String) {
        scope.launch {
            runCatching { Repo.endPoll(messageId) }
                .onSuccess { pollEnds[messageId] = java.time.Instant.now().toString() }
                .onFailure { Toast.makeText(context, it.message ?: "Could not end the poll.", Toast.LENGTH_SHORT).show() }
        }
    }

    fun castPollVote(messageId: String, option: Int) {
        val before = pollVotes[messageId].orEmpty()
        // Show the vote straight away; put it back if the database refuses.
        pollVotes[messageId] = before.filter { it.user_id != me.id } +
            PollVoteRow(messageId, me.id, option)
        scope.launch {
            try {
                Repo.votePoll(messageId, option)
            } catch (e: Exception) {
                pollVotes[messageId] = before
                Toast.makeText(context, "Could not vote. Try again.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startVoice()
        else Toast.makeText(context, "Allow microphone access to record a voice note.", Toast.LENGTH_SHORT).show()
    }
    val attachPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            val all = picked + uris.map { pickedFrom(context, it) }
            val err = attachLimitError(all)
            if (err != null) Toast.makeText(context, err, Toast.LENGTH_SHORT).show() else picked = all
        }
    }
    // Redraw the recording timer while recording.
    LaunchedEffect(recording) {
        while (recording) {
            delay(250)
            recTick = System.currentTimeMillis()
        }
    }

    // A pending "for me" unsend hides its bubbles; "for everyone" shows the notice instead.
    val hidePending = pending?.takeIf { !it.everyone }
    val rev = bubbles.filter {
        idOf(it) !in hiddenIds &&
            (hidePending?.ids?.contains(idOf(it)) != true) &&
            // Blocked: I do not see their messages.
            !(blockedByMe && it.senderId == other.id)
    }.reversed()
    // The newest message of mine that was actually sent carries the Delivered or Read line.
    val statusId = rev.firstOrNull { it.senderId == me.id && !it.pending && !it.failed && !it.unsent }?.let { idOf(it) }

    // Scroll to a message in this chat and flash its ring. No-op if it is not loaded.
    fun jumpToMessage(id: String) {
        val idx = rev.indexOfFirst { idOf(it) == id }
        if (idx < 0) return
        // The typing bubble is item 0 in the reversed list when it shows.
        val lazyIndex = idx + (if (otherTyping) 1 else 0)
        scope.launch {
            listState.animateScrollToItem(lazyIndex)
            flashId = id
            delay(1500)
            if (flashId == id) flashId = null
        }
    }

    // Arrived from Starred messages: jump once the history has loaded.
    LaunchedEffect(jump?.nonce, loaded) {
        val j = jump ?: return@LaunchedEffect
        if (!loaded || j.convId != conv.id) return@LaunchedEffect
        delay(150)
        jumpToMessage(j.messageId)
        onJumpDone()
    }

    fun togglePin(b: Bubble) {
        val id = idOf(b)
        dismissMenu()
        val wasPinned = id in pinIds
        if (wasPinned) pinIds.remove(id) else pinIds.add(0, id)
        vm.viewModelScope.launch {
            val ok = runCatching {
                if (wasPinned) Repo.unpin(me.id, id) else Repo.pin(me.id, id)
            }.isSuccess
            if (!ok) {
                // Roll back if the database refused.
                if (wasPinned) { if (id !in pinIds) pinIds.add(0, id) } else pinIds.remove(id)
            }
        }
    }

    fun toggleStar(b: Bubble) {
        val id = idOf(b)
        dismissMenu()
        val wasStarred = id in starIds
        if (wasStarred) starIds.remove(id) else starIds.add(0, id)
        vm.viewModelScope.launch {
            val ok = runCatching {
                if (wasStarred) Repo.unstar(me.id, id) else Repo.star(me.id, id)
            }.isSuccess
            if (!ok) {
                if (wasStarred) { if (id !in starIds) starIds.add(0, id) } else starIds.remove(id)
            }
        }
    }
    // Block or unblock. Blocking hides their messages from me and stops my sends here.
    fun toggleBlock() {
        val unblocking = blockedByMe
        vm.viewModelScope.launch {
            val ok = runCatching {
                if (unblocking) Repo.unblock(other.id) else Repo.block(other.id)
            }.isSuccess
            if (ok) {
                blockedByMe = !unblocking
                if (!unblocking) replyTo = null
                BlockEvents.bump()
            } else {
                Toast.makeText(context, "Could not update the block. Try again.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Clear chat: hides every message for me only. The other person keeps theirs. The chat stays.
    fun clearChat() {
        vm.viewModelScope.launch {
            val ok = runCatching { Repo.clearConversation(conv.id) }.isSuccess
            if (ok) {
                // Re-read my hides so the poll and realtime never bring cleared messages back.
                runCatching { Repo.hiddenIds() }.onSuccess {
                    hiddenIds.clear()
                    hiddenIds.addAll(it)
                }
                bubbles.clear()
                pinIds.clear()
                pinCursor = 0
                replyTo = null
                selected.clear()
                selectMode = false
                vm.reload()
                Toast.makeText(context, "Chat cleared.", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Could not clear the chat.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Delete chat: I leave the chat. Its messages stay for the other person.
    fun deleteChat() {
        vm.viewModelScope.launch {
            val ok = runCatching { Repo.deleteConversation(conv.id) }.isSuccess
            if (ok) {
                vm.reload()
                onBack()
            } else {
                Toast.makeText(context, "Could not delete the chat.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    val fieldFill = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f)
    // The bottom stack (undo bar, reply bar, input pill) is measured, so the last bubble
    // always scrolls clear of it instead of hiding under it.
    var composerPx by remember { mutableIntStateOf(0) }
    val bottomPad = with(LocalDensity.current) { composerPx.toDp() } + 16.dp

    fun transcribeVoice(b: Bubble, url: String) {
        val id = idOf(b)
        if (id in transcribing) return
        transcribing.add(id)
        scope.launch {
            try {
                val text = VoiceTranscriber.transcribe(context, url)
                transcripts[id] = text
                Transcripts.save(context, id, text)
            } catch (e: Exception) {
                Toast.makeText(context, "Could not transcribe this voice note.", Toast.LENGTH_SHORT).show()
            } finally {
                transcribing.remove(id)
            }
        }
    }

    fun menuItemsFor(b: Bubble): List<MenuItem> {
        val id = idOf(b)
        val mine = b.senderId == me.id
        val voice = b.attachments.firstOrNull { it.kind == "audio" && it.url.isNotEmpty() }
        val transcribeItems = if (voice != null && !b.unsent) {
            listOf(MenuItem("Transcribe", Icons.Filled.GraphicEq, false, false) {
                dismissMenu()
                transcribeVoice(b, voice.url)
            })
        } else {
            emptyList<MenuItem>()
        }
        val common = transcribeItems + listOf(
            MenuItem("Reply", Icons.Filled.Reply, false, false) {
                dismissMenu()
                replyTo = b
            },
            MenuItem("Copy", Icons.Filled.ContentCopy, false, false) {
                dismissMenu()
                copyToClipboard(context, b.content)
            },
            MenuItem("Forward", Icons.Filled.Forward, false, false) {
                dismissMenu()
                forwardText = b.content
            },
            MenuItem(if (id in pinIds) "Unpin" else "Pin", Icons.Filled.PushPin, false, false) {
                togglePin(b)
            },
            MenuItem(if (id in starIds) "Unstar" else "Star", Icons.Filled.Star, false, false) {
                toggleStar(b)
            },
            MenuItem("Select", Icons.Filled.CheckCircle, false, false) {
                dismissMenu()
                selectMode = true
                selected.clear()
                selected.add(id)
            },
        )
        return if (mine) {
            common + MenuItem("Unsend...", Icons.Filled.Delete, false, true) {
                dismissMenu()
                unsend = UnsendFlow.Choose(listOf(id))
            }
        } else {
            common + listOf(
                MenuItem("Report", Icons.Filled.Flag, false, false) {
                    dismissMenu()
                    scope.launch {
                        val ok = runCatching { Repo.reportMessage(id) }.isSuccess
                        Toast.makeText(
                            context,
                            if (ok) "Report sent. Check your inbox in Settings." else "Could not send the report.",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                MenuItem("Unsend for me", Icons.Filled.Delete, false, true) {
                    dismissMenu()
                    startUnsend(PendingUnsend(listOf(id), everyone = false))
                },
            )
        }
    }

    Box(Modifier.fillMaxSize().imePadding()) {
        // Chat theme image, behind everything. Empty for the default theme.
        ChatBackground(themeModel(shownTheme))
        LazyColumn(
            state = listState,
            reverseLayout = true,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 132.dp, bottom = bottomPad),
        ) {
            if (otherTyping) {
                item(key = "typing") {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Start) {
                        TypingBubble(dark)
                    }
                }
            }

            itemsIndexed(rev, key = { _, b -> b.key }) { i, b ->
                val prev = rev.getOrNull(i + 1)
                val next = rev.getOrNull(i - 1)
                val mine = b.senderId == me.id
                val id = idOf(b)
                val isSelected = selectMode && id in selected
                val cur = parseMs(b.createdAt)
                val prevGap = prev == null || gapBreak(parseMs(prev.createdAt), cur)
                val nextGap = next == null || gapBreak(cur, parseMs(next.createdAt))
                val startGroup = prev == null || prev.senderId != b.senderId || prevGap
                val endGroup = next == null || next.senderId != b.senderId || nextGap
                val quoted = b.replyTo?.let { rid -> rev.firstOrNull { idOf(it) == rid } }
                var rect by remember(b.key) { mutableStateOf(Rect.Zero) }
                val ringColor by animateColorAsState(if (isSelected) Blue else muted, label = "ring")
                val fillColor by animateColorAsState(if (isSelected) Blue else Color.Transparent, label = "fill")

                Column(Modifier.fillMaxWidth().padding(top = if (startGroup) 6.dp else 2.dp)) {
                    if (prev == null || prevGap) {
                        Text(
                            dividerText(cur),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = muted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AnimatedVisibility(
                            visible = selectMode,
                            enter = fadeIn(tween(160)) + scaleIn(tween(160), initialScale = 0.6f),
                            exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.6f),
                        ) {
                            Box(
                                Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(fillColor)
                                    .border(1.5.dp, ringColor, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                // The circle's fill and ring animate; the check appears with it.
                                if (isSelected) {
                                    Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                                }
                            }
                        }
                        Column(
                            Modifier.weight(1f),
                            horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
                        ) {
                            // Quoted parent for a reply, styled like desktop: blue bar, name, text.
                            // Tap to jump to the message it replies to.
                            if (b.replyTo != null) {
                                Row(
                                    Modifier
                                        .widthIn(max = 260.dp)
                                        .padding(bottom = 3.dp)
                                        .height(IntrinsicSize.Min)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.Black)
                                        .then(if (quoted != null) Modifier.clickable { jumpToMessage(idOf(quoted)) } else Modifier),
                                ) {
                                    Box(Modifier.width(2.dp).fillMaxHeight().background(Blue))
                                    Column(Modifier.padding(horizontal = 9.dp, vertical = 5.dp)) {
                                        when {
                                            quoted == null -> Text("Original message unavailable", fontSize = 12.sp, color = ReplyQuoteText)
                                            quoted.unsent -> Text(UNSENT_TEXT, fontSize = 12.sp, fontStyle = FontStyle.Italic, color = ReplyQuoteText)
                                            else -> {
                                                Text(
                                                    if (quoted.senderId == me.id) "You" else otherName,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Blue,
                                                )
                                                Text(quoted.content, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = ReplyQuoteText)
                                            }
                                        }
                                    }
                                }
                            }
                            val r = 18.dp
                            val tail = 4.dp
                            val shape = if (mine) {
                                RoundedCornerShape(topStart = r, topEnd = r, bottomStart = r, bottomEnd = if (endGroup) tail else r)
                            } else {
                                RoundedCornerShape(topStart = r, topEnd = r, bottomStart = if (endGroup) tail else r, bottomEnd = r)
                            }
                            // A chosen bubble style draws its own picture; the default is the blue or grey bubble.
                            val look = bubbleStyleOf(b.bubbleStyle)
                            val bubbleModifier = Modifier
                                .widthIn(max = 280.dp)
                                .then(
                                    if (look != null) stickerBubbleModifier(look)
                                    else Modifier.clip(shape).then(
                                        if (mine) Modifier.background(BlueBrush)
                                        else Modifier
                                            .background(if (dark) OtherBubbleDark else Color.White.copy(alpha = 0.85f))
                                            .border(1.dp, if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f), shape)
                                    )
                                )
                                .then(if (isSelected || flashId == id) Modifier.border(2.dp, Blue, shape) else Modifier)
                                .onGloballyPositioned { rect = it.boundsInWindow() }
                                .combinedClickable(
                                    onClick = {
                                        when {
                                            selectMode -> if (b.serverId != null && !b.unsent) {
                                                if (isSelected) selected.remove(id) else selected.add(id)
                                            }
                                            mine && b.failed -> send(b.content, b.key, b.replyTo)
                                            else -> {}
                                        }
                                    },
                                    onLongClick = {
                                        if (!selectMode && b.serverId != null && !b.unsent) {
                                            menu = MenuAnchor(b, rect)
                                        }
                                    },
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                            val sentMs = parseMs(b.createdAt)
                            val receipt: String? = when {
                                !mine || b.pending || b.failed || idOf(b) != statusId || sentMs <= 0L -> null
                                otherMarks.read > 0L && otherMarks.read >= sentMs -> "read"
                                otherMarks.delivered > 0L && otherMarks.delivered >= sentMs -> "delivered"
                                else -> null
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AnimatedVisibility(
                                    visible = mine && b.failed,
                                    enter = fadeIn(tween(160)) + scaleIn(tween(160), initialScale = 0.6f),
                                    exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.6f),
                                ) {
                                    // Red ! left of a message that did not send. Tap it to retry.
                                    Box(
                                        Modifier
                                            .padding(end = 6.dp)
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFEF4444))
                                            .clickable { send(b.content, b.key, b.replyTo) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("!", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                    }
                                }
                                Box(bubbleModifier) {
                                    Column(if (look != null) Modifier.padding(horizontal = 20.dp, vertical = 14.dp) else Modifier) {
                                        val meta = if (look != null) look.ink.copy(alpha = 0.7f) else if (mine) Color.White.copy(alpha = 0.78f) else muted
                                        if (!b.unsent && b.attachments.isNotEmpty()) {
                                            AttachmentBlock(items = b.attachments, mine = mine)
                                            Spacer(Modifier.height(6.dp))
                                            if (b.attachments.any { it.kind == "audio" }) {
                                                val tid = idOf(b)
                                                val busy = tid in transcribing
                                                val shown = transcripts[tid]
                                                AnimatedVisibility(
                                                    visible = busy || shown != null,
                                                    enter = fadeIn(tween(160)) + expandVertically(tween(160)),
                                                    exit = fadeOut(tween(120)) + shrinkVertically(tween(120)),
                                                ) {
                                                    Text(
                                                        text = if (busy) "Transcribing…" else shown.orEmpty(),
                                                        fontSize = 13.sp,
                                                        fontStyle = FontStyle.Italic,
                                                        color = meta,
                                                        modifier = Modifier.padding(bottom = 6.dp),
                                                    )
                                                }
                                            }
                                        }
                                        if (b.forwarded && !b.unsent) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Filled.Forward, contentDescription = null, tint = meta, modifier = Modifier.size(11.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Forwarded", fontSize = 11.sp, fontStyle = FontStyle.Italic, color = meta)
                                            }
                                        }
                                        if (!b.unsent && b.poll != null) {
                                            val pid = idOf(b)
                                            PollBlock(
                                                messageId = pid,
                                                poll = b.poll!!,
                                                votes = pollVotes[pid].orEmpty(),
                                                meId = me.id,
                                                mine = mine,
                                                onVote = { id, option -> castPollVote(id, option) },
                                                endsAt = pollEnds[pid] ?: b.poll!!.ends_at,
                                                onEnd = { id -> endPoll(id) },
                                            )
                                            Spacer(Modifier.height(6.dp))
                                        }
                                        // Text, then a footer with the star and time at the bottom right.
                                        Row(verticalAlignment = Alignment.Bottom) {
                                            Text(
                                                if (b.unsent) UNSENT_TEXT else if (b.poll != null) "" else b.content,
                                                fontSize = 15.sp,
                                                fontStyle = if (b.unsent) FontStyle.Italic else FontStyle.Normal,
                                                color = when {
                                                    b.unsent -> muted
                                                    look != null -> look.ink
                                                    mine -> Color.White
                                                    else -> MaterialTheme.colorScheme.onSurface
                                                },
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                if (id in starIds) {
                                                    Icon(Icons.Filled.Star, contentDescription = "Starred", tint = meta, modifier = Modifier.size(11.dp))
                                                    Spacer(Modifier.width(3.dp))
                                                }
                                                Text(timeText(parseMs(b.createdAt)), fontSize = 11.sp, color = meta)
                                            }
                                        }
                                    }
                            }
                            }
                            if (b.failed) {
                                Text(
                                    "Not sent. Try again?",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFEF4444),
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .clickable { send(b.content, b.key, b.replyTo) },
                                )
                            }
                            // Delivered or Read under my newest sent message. The label cross-fades.
                            AnimatedContent(
                                targetState = receipt,
                                transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
                                label = "receipt",
                            ) { r ->
                                if (r != null) {
                                    Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            if (r == "read") "Read" else "Delivered",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (r == "read") Blue else muted,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (loaded && rev.isEmpty()) {
                item(key = "empty") {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 80.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("No messages yet", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = muted)
                        Spacer(Modifier.height(4.dp))
                        Text("Say hello to $otherName.", fontSize = 13.sp, color = muted)
                    }
                }
            }
        }

        // Floating header: back (phone), avatar with name pill, and the ⋮ menu.
        Box(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            if (showBack) {
                GlassCircle(
                    onClick = onBack,
                    dark = dark,
                    modifier = Modifier.align(Alignment.CenterStart),
                ) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(19.dp))
                }
            }
            GlassCircle(
                onClick = { actionsOpen = !actionsOpen },
                dark = dark,
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
            }
            Column(Modifier.align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.clip(CircleShape).clickable { showProfile = true }) {
                    PresenceAvatar(url = other.avatar_url, name = otherName, size = 44, userId = other.id)
                }
                // The name pill sits below the avatar. It no longer overlaps the presence dot at the corner.
                Row(
                    Modifier
                        .padding(top = 4.dp)
                        .background(Color.Black, RoundedCornerShape(50))
                        .clickable { showProfile = true }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(otherName, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, color = Color.White)
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = ReplyQuoteText, modifier = Modifier.size(13.dp))
                }
            }
        }

        // Chat header menu (⋮). Animates in and out; a tap outside closes it.
        ChatActionsMenu(
            open = actionsOpen,
            dark = dark,
            onDismiss = { actionsOpen = false },
            items = listOf(
                ChatMenuItem(
                    label = "Contact info",
                    icon = Icons.Filled.Person,
                    soon = false,
                    danger = false,
                    run = {
                        actionsOpen = false
                        showProfile = true
                    },
                ),
                ChatMenuItem(
                    label = "Search",
                    icon = Icons.Filled.Search,
                    soon = false,
                    danger = false,
                    run = {
                        actionsOpen = false
                        searchOpen = true
                    },
                ),
                ChatMenuItem(
                    label = "Select messages",
                    icon = Icons.Filled.CheckCircle,
                    soon = false,
                    danger = false,
                    run = {
                        actionsOpen = false
                        selectMode = true
                        selected.clear()
                    },
                ),
                ChatMenuItem(
                    label = "Chat theme",
                    icon = Icons.Filled.Palette,
                    soon = false,
                    danger = false,
                    run = {
                        actionsOpen = false
                        themeOpen = true
                    },
                ),
                ChatMenuItem(
                    label = "Chat bubble",
                    icon = Icons.Filled.Info,
                    soon = false,
                    danger = false,
                    run = {
                        actionsOpen = false
                        bubbleOpen = true
                    },
                ),
                ChatMenuItem(
                    label = "Close chat",
                    icon = Icons.Filled.Close,
                    soon = false,
                    danger = false,
                    run = {
                        actionsOpen = false
                        onBack()
                    },
                ),
                ChatMenuItem(
                    label = "Report",
                    icon = Icons.Filled.Flag,
                    soon = false,
                    danger = false,
                    run = {
                        actionsOpen = false
                        reportOpen = true
                    },
                ),
                ChatMenuItem(
                    label = if (blockedByMe) "Unblock" else "Block",
                    icon = Icons.Filled.Block,
                    soon = false,
                    danger = false,
                    run = {
                        actionsOpen = false
                        toggleBlock()
                    },
                ),
                ChatMenuItem(
                    label = "Clear chat",
                    icon = Icons.Filled.ClearAll,
                    soon = false,
                    danger = true,
                    run = {
                        actionsOpen = false
                        wipe = Wipe.Clear
                        wipeStage = 1
                    },
                ),
                ChatMenuItem(
                    label = "Delete chat",
                    icon = Icons.Filled.Delete,
                    soon = false,
                    danger = true,
                    run = {
                        actionsOpen = false
                        wipe = Wipe.Delete
                        wipeStage = 1
                    },
                ),
            ),
        )

        // Pinned strip under the header. Tap jumps to the message and cycles through pins.
        val pinnedHere = pinIds.filter { pid -> rev.any { idOf(it) == pid } }
        if (pinnedHere.isNotEmpty()) {
            val cur = pinnedHere[pinCursor % pinnedHere.size]
            val curText = rev.firstOrNull { idOf(it) == cur }?.let { if (it.unsent) UNSENT_TEXT else it.content }.orEmpty()
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 74.dp)
                    .widthIn(max = 300.dp)
                    .glass(RoundedCornerShape(50), dark, alpha = 0.85f)
                    .clickable {
                        jumpToMessage(cur)
                        pinCursor++
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.PushPin, contentDescription = "Pinned message", tint = Blue, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    curText,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (pinnedHere.size > 1) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "${(pinCursor % pinnedHere.size) + 1}/${pinnedHere.size}",
                        fontSize = 11.sp,
                        color = muted,
                    )
                }
            }
        }

        // Bottom stack: undo bar, reply bar, then the input pill (or the select bar).
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { composerPx = it.height }
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .widthIn(max = 576.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PickedTrayAnimated(items = picked, dark = dark) { id -> picked = picked.filterNot { it.id == id } }
            ScheduledRows(conversationId = conv.id, meId = me.id, refresh = scheduleRefresh, dark = dark)
            val p = pending
            AnimatedVisibility(
                visible = p != null,
                enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                exit = fadeOut(tween(150)) + shrinkVertically(tween(150)),
            ) {
                UndoBar(
                    label = if (undoEveryone) "Unsent for everyone" else "Unsent for you",
                    progress = undoProgress.value,
                    dark = dark,
                    onUndo = { undoPending() },
                )
            }

            AnimatedContent(
                targetState = selectMode,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "bottom-bar",
            ) { inSelect ->
            if (inSelect) {
                SelectBar(
                    count = selected.size,
                    dark = dark,
                    onCancel = {
                        selectMode = false
                        selected.clear()
                    },
                    onAll = {
                        selected.clear()
                        selected.addAll(rev.filter { it.serverId != null && !it.unsent }.map { idOf(it) })
                    },
                    onUnsend = {
                        val chosen = bubbles.filter { idOf(it) in selected }
                        val allMine = chosen.isNotEmpty() && chosen.all { it.senderId == me.id }
                        unsend = UnsendFlow.Confirm(selected.toList(), everyone = allMine, fromSelect = true)
                    },
                )
            } else {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                val rt = replyTo
                if (rt != null) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .glass(RoundedCornerShape(20.dp), dark, alpha = 0.85f)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(start = 4.dp)) {
                            Text(
                                "Replying to " + if (rt.senderId == me.id) "yourself" else otherName,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Blue,
                            )
                            Text(rt.content, fontSize = 13.sp, maxLines = 1, color = muted)
                        }
                        Box(
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(fieldFill)
                                .clickable { replyTo = null },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancel reply", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = Modifier.size(14.dp))
                        }
                    }
                }

                if (sanctionActive) {
                    val s = sanction
                    val verb = if (s?.kind == "ban") "banned" else "timed out"
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .glass(RoundedCornerShape(26.dp), dark, alpha = 0.85f)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            "You're $verb from sending messages until ${untilText(s?.expires_at)}.",
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                // Blocked: the banner replaces the input pill.
                AnimatedVisibility(
                    visible = blockedByMe,
                    enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(120)),
                ) {
                    BlockedBar(
                        name = otherName,
                        dark = dark,
                        onUnblock = { toggleBlock() },
                        onDelete = {
                            wipe = Wipe.Delete
                            wipeStage = 1
                        },
                    )
                }

                // Liquid glass input pill, sits at the bottom of the area that is already above the keyboard.
                if (!sanctionActive && !blockedByMe) Row(
                    Modifier
                        .fillMaxWidth()
                        // Dark mode: solid black pill, whatever the chat theme. Light mode stays glass.
                        .then(
                            if (dark) Modifier
                                .clip(RoundedCornerShape(26.dp))
                                .background(ComposerFrost, RoundedCornerShape(26.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(26.dp))
                            else Modifier.glass(RoundedCornerShape(26.dp), dark, alpha = 0.8f)
                        )
                        .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    val plusTurn by animateFloatAsState(
                        targetValue = if (plusOpen) 45f else 0f,
                        animationSpec = tween(200),
                        label = "plus-turn",
                    )
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(fieldFill)
                            .clickable { plusOpen = !plusOpen },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = "More",
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = plusTurn },
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f).padding(vertical = 8.dp, horizontal = 4.dp)) {
                        if (recording) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFF3B30)))
                                Spacer(Modifier.width(8.dp))
                                Text(mmss((recTick - voice.startedAtMs()) / 1000.0), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface)
                                Spacer(Modifier.width(8.dp))
                                Text("Recording…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                            }
                        }
                        if (text.isEmpty() && !recording) {
                            Text("Message", fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f))
                        }
                        if (!recording) BasicTextField(
                            value = text,
                            onValueChange = { v ->
                                text = v
                                val now = System.currentTimeMillis()
                                if (now - lastTypingSent > TYPING_SEND_MS) {
                                    lastTypingSent = now
                                    val c = channelRef
                                    if (c != null) {
                                        scope.launch {
                                            runCatching {
                                                c.broadcast(
                                                    event = "typing",
                                                    message = buildJsonObject { put("user_id", me.id) },
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                            textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp),
                            cursorBrush = SolidColor(Blue),
                            maxLines = 5,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { sendComposer() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    if (recording) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(36.dp).clip(CircleShape).background(fieldFill).clickable { finishVoice(false) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Cancel voice note", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Box(
                                Modifier.size(36.dp).clip(CircleShape).background(BlueBrush).clickable { finishVoice(true) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Filled.ArrowUpward, contentDescription = "Send voice note", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    } else if (text.isNotBlank() || picked.isNotEmpty()) {
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(BlueBrush)
                                .clickable { sendComposer() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.ArrowUpward, contentDescription = "Send", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    } else {
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable {
                                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                                        PackageManager.PERMISSION_GRANTED
                                    if (granted) startVoice() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Mic, contentDescription = "Voice note", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
                        }
                    }
                }
                }
            }
            }
        }

        // + popup: Attachments, Poll, Schedule Message. Sits above the input pill.
        PlusMenuOverlay(
            open = plusOpen,
            bottomOffset = with(LocalDensity.current) { composerPx.toDp() } - 2.dp,
            dark = dark,
            onDismiss = { plusOpen = false },
            onPick = { choice ->
                plusOpen = false
                when (choice) {
                    PlusChoice.Schedule -> scheduleOpen = true
                    PlusChoice.Attachments -> attachPicker.launch("*/*")
                    PlusChoice.Poll -> pollOpen = true
                }
            },
        )

        if (scheduleOpen) {
            ScheduleDialog(
                conversationId = conv.id,
                dark = dark,
                onClose = { scheduleOpen = false },
                onScheduled = {
                    scheduleRefresh++
                    Toast.makeText(context, "Message scheduled.", Toast.LENGTH_SHORT).show()
                },
            )
        }

        if (pollOpen) {
            PollDialog(
                conversationId = conv.id,
                dark = dark,
                onClose = { pollOpen = false },
                onSent = { Toast.makeText(context, "Poll sent.", Toast.LENGTH_SHORT).show() },
            )
        }

        // Long-press menu, anchored to the message.
        menu?.let { anchor ->
            LaunchedEffect(anchor) { menuVisible = true }
            Popup(
                popupPositionProvider = remember(anchor) {
                    AnchorPosition(anchor.rect, alignEnd = anchor.bubble.senderId == me.id)
                },
                onDismissRequest = { dismissMenu() },
                properties = PopupProperties(focusable = true),
            ) {
                AnimatedVisibility(
                    visible = menuVisible,
                    enter = fadeIn(tween(160)) + scaleIn(tween(160), initialScale = 0.92f),
                    exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.92f),
                ) {
                Column(
                    Modifier
                        .width(230.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (dark) DarkSurface.copy(alpha = 0.97f) else Color.White.copy(alpha = 0.96f))
                        .border(1.dp, if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f), RoundedCornerShape(20.dp))
                        .padding(vertical = 6.dp)
                ) {
                    menuItemsFor(anchor.bubble).forEach { item ->
                        val tint = when {
                            item.soon -> muted
                            item.danger -> Color(0xFFEF4444)
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .clickable(enabled = !item.soon) { item.run() }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(item.label, fontSize = 15.sp, color = tint, modifier = Modifier.weight(1f))
                            if (item.soon) {
                                Text("Soon", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = muted)
                            } else {
                                Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                }
            }
        }

        // Unsend: choose scope, then the final yes / no.
        when (val u = unsend) {
            is UnsendFlow.Choose -> GlassDialog(dark = dark, width = 320, onClose = { unsend = null }) { close ->
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Do you want to...", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(14.dp))
                    SheetButton("Unsend for everyone", danger = true, dark = dark) {
                        unsend = UnsendFlow.Confirm(u.ids, everyone = true, fromSelect = false)
                    }
                    Spacer(Modifier.height(8.dp))
                    SheetButton("Unsend for me", danger = false, dark = dark) {
                        unsend = UnsendFlow.Confirm(u.ids, everyone = false, fromSelect = false)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Cancel",
                        fontSize = 15.sp,
                        color = Blue,
                        modifier = Modifier.clickable { close() }.padding(8.dp),
                    )
                }
            }
            is UnsendFlow.Confirm -> GlassDialog(dark = dark, width = 320, onClose = { unsend = null }) { close ->
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val title = when {
                        u.fromSelect && u.everyone -> "Unsend for everyone?"
                        u.fromSelect -> "Unsend for me?"
                        u.everyone -> "Are you sure to unsend for everyone?"
                        else -> "Are you sure to unsend for me?"
                    }
                    Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SheetButton("Yes", danger = true, dark = dark, modifier = Modifier.weight(1f)) {
                            if (u.fromSelect) {
                                selectMode = false
                                selected.clear()
                            }
                            startUnsend(PendingUnsend(u.ids, u.everyone))
                            close()
                        }
                        SheetButton("No", danger = false, dark = dark, modifier = Modifier.weight(1f)) {
                            close()
                        }
                    }
                }
            }
            null -> {}
        }

        // Forward: pick a conversation.
        forwardText?.let { content ->
            GlassDialog(dark = dark, width = 320, onClose = { forwardText = null }) { close ->
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Forward to...", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(12.dp))
                    val targets = vm.convs.filter { it.id != conv.id }
                    if (targets.isEmpty()) {
                        Text("No other chats yet.", fontSize = 13.sp, color = muted)
                    }
                    targets.forEach { c ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(fieldFill)
                                .clickable {
                                    vm.viewModelScope.launch {
                                        runCatching { Repo.sendMessage(c.id, me.id, content, forwarded = true, bubbleStyle = me.bubble_style) }
                                    }
                                    close()
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Avatar(url = c.other.avatar_url, name = displayName(c.other), size = 36)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                displayName(c.other),
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    Text(
                        "Cancel",
                        fontSize = 15.sp,
                        color = Blue,
                        modifier = Modifier.clickable { close() }.padding(8.dp),
                    )
                }
            }
        }
    }

    if (bubbleOpen) {
        BubbleStyleDialog(
            userId = me.id,
            current = me.bubble_style,
            dark = dark,
            onSaved = { key -> vm.updateMe(me.copy(bubble_style = key)) },
            onClose = { bubbleOpen = false },
        )
    }
    if (searchOpen) {
        ChatSearchDialog(
            messages = rev,
            me = me.id,
            otherName = otherName,
            dark = dark,
            onPick = { id -> jumpToMessage(id) },
            onClose = { searchOpen = false },
        )
    }
    if (themeOpen) {
        ChatThemeDialog(
            conversationId = conv.id,
            userId = me.id,
            dark = dark,
            saved = savedTheme,
            pick = shownTheme,
            onPick = { themePick = it },
            onSaved = { key, url -> vm.applyTheme(conv.id, key, url) },
            onClose = {
                themeOpen = false
                themePick = null
            },
        )
    }
    if (reportOpen) {
        ReportUserDialog(
            reporterId = me.id,
            target = other,
            dark = dark,
            onClose = { reportOpen = false },
        )
    }
    wipe?.let { kind ->
        WipeConfirmDialog(
            kind = kind,
            stage = wipeStage,
            dark = dark,
            onNext = { wipeStage = 2 },
            onFinal = { if (kind == Wipe.Clear) clearChat() else deleteChat() },
            onCancel = {
                wipe = null
                wipeStage = 1
            },
        )
    }

    if (showProfile) {
        ProfileDialog(profile = other, canMessage = false, dark = dark, onMessage = {}, onClose = { showProfile = false })
    }
}

/** Positions the menu just below the message, or above it when there is no room. */
private class AnchorPosition(
    private val rect: Rect,
    private val alignEnd: Boolean,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val gap = 8
        val x = if (alignEnd) rect.right.toInt() - popupContentSize.width else rect.left.toInt()
        val below = rect.bottom.toInt() + gap
        val y = if (below + popupContentSize.height <= windowSize.height) below
        else rect.top.toInt() - popupContentSize.height - gap
        return IntOffset(
            x.coerceIn(0, max(0, windowSize.width - popupContentSize.width)),
            y.coerceIn(0, max(0, windowSize.height - popupContentSize.height)),
        )
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("JaText message", text))
}

@Composable
private fun SheetButton(
    label: String,
    danger: Boolean,
    dark: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val fill = when {
        danger -> Color(0xFFEF4444)
        dark -> Color.White.copy(alpha = 0.10f)
        else -> Color.Black.copy(alpha = 0.05f)
    }
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(fill)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (danger) Color.White else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun UndoBar(label: String, progress: Float, dark: Boolean, onUndo: () -> Unit) {
    // Solid enough to read over any photo behind it. Dark mode gets a dark panel with light text.
    val shape = RoundedCornerShape(18.dp)
    val ink = if (dark) Color.White else Color(0xFF1D1D1F)
    Column(
        Modifier
            .widthIn(max = 320.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(if (dark) Color(0xF22B2E35) else Color.White.copy(alpha = 0.95f), shape)
            .border(1.dp, if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f), shape),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, fontSize = 14.sp, color = ink, modifier = Modifier.weight(1f))
            Text(
                "Undo",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Blue,
                modifier = Modifier.clickable(onClick = onUndo).padding(4.dp),
            )
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(3.dp),
            color = Blue,
            trackColor = Color.Transparent,
        )
    }
}

@Composable
private fun SelectBar(count: Int, dark: Boolean, onCancel: () -> Unit, onAll: () -> Unit, onUnsend: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(26.dp), dark, alpha = 0.8f)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Cancel",
            fontSize = 15.sp,
            color = Blue,
            modifier = Modifier.clickable(onClick = onCancel).padding(4.dp),
        )
        Text(
            "$count selected",
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center,
        )
        Text(
            "All",
            fontSize = 15.sp,
            color = Blue,
            modifier = Modifier.clickable(onClick = onAll).padding(4.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "Unsend",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (count > 0) Color(0xFFEF4444) else Color(0xFFEF4444).copy(alpha = 0.35f),
            modifier = Modifier
                .clickable(enabled = count > 0, onClick = onUnsend)
                .padding(4.dp),
        )
    }
}

private fun gapBreak(a: Long, b: Long): Boolean = b - a > THIRTY_MIN_MS || localDate(a) != localDate(b)

@Composable
private fun GlassCircle(
    onClick: () -> Unit,
    dark: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .size(40.dp)
            .glass(CircleShape, dark, alpha = 0.7f)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun TypingBubble(dark: Boolean) {
    val t by rememberInfiniteTransition(label = "typing").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
        label = "typing-phase",
    )
    Row(
        Modifier
            .clip(RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp))
            .background(if (dark) OtherBubbleDark else Color.White.copy(alpha = 0.85f))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until 3) {
            val phase = (t + i * 0.15f) % 1f
            val alpha = 0.3f + 0.7f * (1f - abs(phase * 2f - 1f))
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (dark) Color.White.copy(alpha = alpha * 0.85f) else Color.Black.copy(alpha = alpha * 0.45f))
            )
        }
    }
}
