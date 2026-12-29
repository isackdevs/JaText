package com.jmrc.jatext

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.broadcast
import io.github.jan.supabase.realtime.broadcastFlow
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.realtime
import androidx.compose.foundation.layout.width
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.UUID
import kotlin.math.abs

/** One bubble. [key] is stable for the bubble's lifetime; [serverId] arrives after the insert confirms. */
data class Bubble(
    val key: String,
    val serverId: String?,
    val senderId: String,
    val content: String,
    val createdAt: String,
    val pending: Boolean = false,
    val failed: Boolean = false,
)

private const val THIRTY_MIN_MS = 30L * 60 * 1000
private const val TYPING_SEND_MS = 1800L
private const val TYPING_SHOW_MS = 2600L

private fun applyIncoming(list: MutableList<Bubble>, m: MessageRow) {
    if (list.any { it.serverId == m.id }) return
    // Confirm the matching optimistic bubble in place (same key, no remount).
    val idx = list.indexOfFirst {
        it.pending && it.serverId == null && it.senderId == m.sender_id && it.content == m.content
    }
    if (idx >= 0) {
        list[idx] = list[idx].copy(serverId = m.id, createdAt = m.created_at, pending = false)
    } else {
        list.add(Bubble(key = m.id, serverId = m.id, senderId = m.sender_id, content = m.content, createdAt = m.created_at))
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
) {
    val scope = rememberCoroutineScope()
    val bubbles = remember(conv.id) { mutableStateListOf<Bubble>() }
    var loaded by remember(conv.id) { mutableStateOf(false) }
    var text by remember(conv.id) { mutableStateOf("") }
    var otherTyping by remember(conv.id) { mutableStateOf(false) }
    var channelRef by remember(conv.id) { mutableStateOf<RealtimeChannel?>(null) }
    // TEMP debug readout: shows where realtime breaks on this device.
    var dbgRt by remember { mutableStateOf("?") }
    var dbgSub by remember(conv.id) { mutableStateOf("-") }
    var dbgSent by remember(conv.id) { mutableIntStateOf(0) }
    var dbgRecv by remember(conv.id) { mutableIntStateOf(0) }
    var dbgIns by remember(conv.id) { mutableIntStateOf(0) }
    var dbgErr by remember(conv.id) { mutableStateOf("") }
    var dbgProbe by remember { mutableStateOf("testing") }
    var dbgHist by remember(conv.id) { mutableStateOf("") }
    var lastTypingSent by remember(conv.id) { mutableLongStateOf(0L) }
    var showProfile by remember { mutableStateOf(false) }
    val listState: LazyListState = rememberLazyListState()
    val other = conv.other
    val otherName = displayName(other)

    // History once per conversation.
    LaunchedEffect(conv.id) {
        val rows = runCatching { Repo.messages(conv.id) }.getOrDefault(emptyList())
        bubbles.clear()
        bubbles.addAll(rows.map { Bubble(it.id, it.id, it.sender_id, it.content, it.created_at) })
        loaded = true
    }

    // Safety net: pull anything newer than the last confirmed message every 2s while
    // the chat is open. Realtime is still the fast path; this covers a dropped socket.
    LaunchedEffect(conv.id) {
        while (true) {
            delay(2000)
            if (!loaded) continue
            val since = bubbles.lastOrNull { it.serverId != null }?.createdAt
            val rows = runCatching { Repo.messagesSince(conv.id, since) }.getOrNull() ?: continue
            for (row in rows) applyIncoming(bubbles, row)
        }
    }

    // Live messages plus typing over broadcast (no database writes for typing).
    LaunchedEffect(conv.id) {
        val ch = supabase.channel("room:${conv.id}")
        val inserts = ch.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "messages"
        }
        val typing = ch.broadcastFlow<JsonObject>(event = "typing")

        var hideJob: Job? = null
        launch {
            supabase.realtime.status.collect {
                dbgRt = it.toString()
                dbgHist = (dbgHist + " " + it.toString()).takeLast(160)
            }
        }
        // Raw websocket test, independent of the Supabase library.
        launch { dbgProbe = probeWebSocket() }
        launch {
            inserts.collect { action ->
                dbgIns++
                val m = action.decodeRecord<MessageRow>()
                // RLS limits the feed to my chats; keep only this conversation's rows.
                if (m.conversation_id == conv.id) applyIncoming(bubbles, m)
            }
        }
        launch {
            typing.collect { payload ->
                dbgRecv++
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
        // Explicitly open the socket first so a failure shows its real error.
        dbgSub = "connecting"
        try {
            supabase.realtime.connect()
            dbgSub = "connected"
        } catch (e: Exception) {
            dbgSub = "connect failed"
            dbgErr = describeError(e)
        }
        dbgSub = "subscribing"
        try {
            withTimeout(15_000) { ch.subscribe() }
            dbgSub = "ok"
        } catch (e: Exception) {
            dbgSub = if (e is TimeoutCancellationException) "timeout 15s" else "failed"
            dbgErr = describeError(e)
        }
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

    fun send(content: String, retryKey: String?) {
        val clean = content.trim()
        if (clean.isEmpty()) return
        val key: String
        if (retryKey == null) {
            key = UUID.randomUUID().toString()
            text = ""
            bubbles.add(Bubble(key, null, me.id, clean, java.time.OffsetDateTime.now().toString(), pending = true))
        } else {
            key = retryKey
            val i = bubbles.indexOfFirst { it.key == key }
            if (i >= 0) bubbles[i] = bubbles[i].copy(pending = true, failed = false)
        }
        scope.launch {
            try {
                val row = Repo.sendMessage(conv.id, me.id, clean)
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

    val rev = bubbles.reversed()
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    val glassFill = if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.72f)
    val fieldFill = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f)

    Box(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            state = listState,
            reverseLayout = true,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 132.dp, bottom = 96.dp),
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
                val cur = parseMs(b.createdAt)
                val prevGap = prev == null || gapBreak(parseMs(prev.createdAt), cur)
                val nextGap = next == null || gapBreak(cur, parseMs(next.createdAt))
                val startGroup = prev == null || prev.senderId != b.senderId || prevGap
                val endGroup = next == null || next.senderId != b.senderId || nextGap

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
                        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
                    ) {
                        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                            val r = 18.dp
                            val tail = 4.dp
                            val shape = if (mine) {
                                RoundedCornerShape(topStart = r, topEnd = r, bottomStart = r, bottomEnd = if (endGroup) tail else r)
                            } else {
                                RoundedCornerShape(topStart = r, topEnd = r, bottomStart = if (endGroup) tail else r, bottomEnd = r)
                            }
                            val bubbleModifier = Modifier
                                .widthIn(max = 280.dp)
                                .clip(shape)
                                .then(
                                    if (mine) Modifier.background(BlueBrush)
                                    else Modifier
                                        .background(if (dark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.85f))
                                        .border(1.dp, if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f), shape)
                                )
                                .then(if (mine && b.failed) Modifier.clickable { send(b.content, b.key) } else Modifier)
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                            Box(bubbleModifier) {
                                Text(
                                    b.content,
                                    fontSize = 15.sp,
                                    color = if (mine) Color.White else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            if (b.failed) {
                                Text(
                                    "Not delivered. Tap to retry.",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color(0xFFEF4444),
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (loaded && bubbles.isEmpty()) {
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

        // TEMP debug readout (remove once typing works).
        Text(
            "rt:$dbgRt\nsub:$dbgSub\ntyping sent:$dbgSent got:$dbgRecv\nmsgs got:$dbgIns\nws: $dbgProbe\nhist:$dbgHist\n$dbgErr",
            fontSize = 10.sp,
            color = Color(0xFFEF4444),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 120.dp, start = 12.dp, end = 12.dp),
        )

        // Floating header: back (phone), avatar with name pill, video (not wired yet).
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
                onClick = {},
                dark = dark,
                enabled = false,
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                Icon(Icons.Filled.Videocam, contentDescription = "Video calls coming soon", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f), modifier = Modifier.size(18.dp))
            }
            Column(Modifier.align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.clip(CircleShape).clickable { showProfile = true }) {
                    Avatar(url = other.avatar_url, name = otherName, size = 44)
                }
                Row(
                    Modifier
                        .offset(y = (-10).dp)
                        .glass(RoundedCornerShape(50), dark, alpha = 0.85f)
                        .clickable { showProfile = true }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(otherName, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = muted, modifier = Modifier.size(13.dp))
                }
            }
        }

        // Liquid glass input pill, sits at the bottom of the area that is already above the keyboard.
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .widthIn(max = 576.dp)
                .fillMaxWidth()
                .glass(RoundedCornerShape(26.dp), dark, alpha = 0.8f)
                .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(fieldFill)
                    .clickable(onClick = onPeople),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Add friends", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f).padding(vertical = 8.dp, horizontal = 4.dp)) {
                if (text.isEmpty()) {
                    Text("Message", fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f))
                }
                BasicTextField(
                    value = text,
                    onValueChange = { v ->
                        text = v
                        val now = System.currentTimeMillis()
                        if (now - lastTypingSent > TYPING_SEND_MS) {
                            lastTypingSent = now
                            val c = channelRef
                            if (c == null) {
                                dbgErr = "no channel yet"
                            } else {
                                scope.launch {
                                    try {
                                        c.broadcast(
                                            event = "typing",
                                            message = buildJsonObject { put("user_id", me.id) },
                                        )
                                        dbgSent++
                                    } catch (e: Exception) {
                                        dbgErr = "send: ${e.message ?: e.javaClass.simpleName}"
                                    }
                                }
                            }
                        }
                    },
                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp),
                    cursorBrush = SolidColor(Blue),
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send(text, null) }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.width(8.dp))
            if (text.isNotBlank()) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(BlueBrush)
                        .clickable { send(text, null) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.ArrowUpward, contentDescription = "Send", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            } else {
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.GraphicEq, contentDescription = "Voice messages coming soon", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f), modifier = Modifier.size(19.dp))
                }
            }
        }
    }

    if (showProfile) {
        ProfileDialog(profile = other, canMessage = false, dark = dark, onMessage = {}, onClose = { showProfile = false })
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
            .background(if (dark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.85f))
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
                    .background(Color.Black.copy(alpha = alpha * (if (dark) 0.55f else 0.45f)))
            )
        }
    }
}

/** Full exception chain for the debug readout, so the real cause is visible on screen. */
private fun describeError(e: Throwable): String {
    val parts = mutableListOf<String>()
    var cur: Throwable? = e
    var depth = 0
    while (cur != null && depth < 4) {
        parts += "${cur.javaClass.name}: ${cur.message ?: "(no message)"}"
        cur = cur.cause
        depth++
    }
    return parts.joinToString(" <- ")
}

/** Opens a bare websocket to the realtime endpoint and reports the result or exact error. */
private suspend fun probeWebSocket(): String {
    val client = HttpClient(Android) { install(WebSockets) }
    return try {
        var result = "no session"
        withTimeout(10_000) {
            client.webSocket(
                urlString = "wss://nhkiigaccmglmhondghp.supabase.co/realtime/v1/websocket?apikey=$SUPABASE_ANON_KEY&vsn=1.0.0",
            ) {
                result = "open ok"
            }
        }
        result
    } catch (e: Exception) {
        describeError(e)
    } finally {
        client.close()
    }
}
