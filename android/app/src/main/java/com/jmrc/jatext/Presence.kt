package com.jmrc.jatext

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.currentPresences
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put

/** Who is online right now. Compose reads this, so avatars update when it changes. */
object OnlineState {
    var ids by mutableStateOf<Set<String>>(emptySet())
        internal set

    fun isOnline(userId: String?): Boolean = userId != null && userId in ids
}

/**
 * Realtime presence, the same model as the web app: one channel for the whole signed-in
 * session, with my presence tracked while the socket is subscribed AND the app is in the
 * foreground. Leaving the foreground untracks me, so others see me offline; returning
 * tracks me again. The channel itself is never torn down and rebuilt in between.
 */
object PresenceControl {
    private val active = MutableStateFlow(true)

    /** True while the app is in the foreground (used to skip tray notifications). */
    val isForeground: Boolean get() = active.value

    fun setActive(on: Boolean) {
        active.value = on
    }

    /** Runs for as long as the signed-in session does (cancelled on sign-out). */
    suspend fun run(uid: String) {
        val ch = supabase.channel("online") {
            presence { key = uid }
        }
        try {
            coroutineScope {
                // Reads who is online. Each entry is read on its own, so one odd entry is skipped
                // instead of failing the whole read. A failed read keeps the last known set.
                fun refresh() {
                    runCatching {
                        OnlineState.ids = ch.currentPresences<JsonObject>()
                            .mapNotNull { (it["user_id"] as? JsonPrimitive)?.contentOrNull }
                            .toSet()
                    }
                }
                launch {
                    runCatching { ch.presenceChangeFlow().collect { refresh() } }
                }
                // Re-read on a short timer as well, so the set never stays stale after a missed event.
                launch {
                    while (true) {
                        delay(5_000)
                        refresh()
                    }
                }
                // Track when the socket is subscribed and I am in the foreground. Subscribing again
                // after a reconnect tracks me again. Leaving the foreground untracks me.
                // While online, re-announce every 20 seconds. Other devices refresh from these
                // updates, so people who were already online when I opened the app show as online.
                launch {
                    combine(ch.status, active) { status, foreground ->
                        status == RealtimeChannel.Status.SUBSCRIBED && foreground
                    }
                        .distinctUntilChanged()
                        .collectLatest { online ->
                            if (online) {
                                suspend fun announce() {
                                    runCatching {
                                        ch.track(
                                            buildJsonObject {
                                                put("user_id", uid)
                                                put("online_at", java.time.Instant.now().toString())
                                            },
                                        )
                                    }
                                }
                                announce()
                                refresh()
                                while (true) {
                                    delay(20_000)
                                    announce()
                                }
                            } else {
                                runCatching { ch.untrack() }
                            }
                        }
                }
                runCatching { ch.subscribe() }
                awaitCancellation()
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { supabase.realtime.removeChannel(ch) }
            }
            OnlineState.ids = emptySet()
        }
    }
}

/** Green dot for online, hollow grey ring for offline, cut into the bottom right of an avatar. */
@Composable
fun PresenceDot(online: Boolean, avatarSize: Int, modifier: Modifier = Modifier) {
    // Matches image-58: a small dot tucked into the bottom-right edge, with a thin cut-out ring.
    val dot = (avatarSize * 0.2f).coerceAtLeast(8f).dp
    // Cross-fade and scale between the two states, so a change animates.
    val t by animateFloatAsState(
        targetValue = if (online) 1f else 0f,
        animationSpec = tween(300),
        label = "presence",
    )
    // The cut-out matches the web: white in light mode, #101216 in dark mode.
    val cutOut = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF101216) else Color.White
    Box(
        modifier
            .size(dot + 3.dp)
            .clip(CircleShape)
            .background(cutOut),
    ) {
        Box(
            Modifier
                .padding(1.5.dp)
                .size(dot)
                .clip(CircleShape)
                .background(Color(0xFF31D158))
                .graphicsLayer {
                    alpha = t
                    scaleX = 0.5f + 0.5f * t
                    scaleY = 0.5f + 0.5f * t
                },
        )
        Box(
            Modifier
                .padding(1.5.dp)
                .size(dot)
                .clip(CircleShape)
                .background(Color(0xFF101216))
                .border(1.5.dp, Color(0xFF8E8E93), CircleShape)
                .graphicsLayer {
                    alpha = 1f - t
                    scaleX = 1f - 0.5f * t
                    scaleY = 1f - 0.5f * t
                },
        )
    }
}

/** An avatar with the presence dot. [userId] decides online or offline. */
@Composable
fun PresenceAvatar(url: String?, name: String, size: Int, userId: String?, modifier: Modifier = Modifier) {
    Box(modifier.size(size.dp)) {
        Avatar(url = url, name = name, size = size)
        PresenceDot(
            online = OnlineState.isOnline(userId),
            avatarSize = size,
            modifier = Modifier.align(Alignment.BottomEnd),
        )
    }
}
