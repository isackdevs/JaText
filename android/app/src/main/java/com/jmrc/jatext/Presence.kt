package com.jmrc.jatext

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.unit.dp
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.currentPresences
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What each person's presence payload carries. */
@Serializable
private data class PresenceUser(val user_id: String)

/** Who is online right now. Compose reads this, so avatars update when it changes. */
object OnlineState {
    var ids by mutableStateOf<Set<String>>(emptySet())
        internal set

    fun isOnline(userId: String?): Boolean = userId != null && userId in ids
}

/**
 * Realtime presence: I am online while the app is in the foreground and the socket
 * is up. Going to the background (or closing the app) removes me, so others see me
 * offline. Coming back to the foreground tracks me again.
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
        active.collectLatest { on ->
            if (!on) return@collectLatest
            val ch = supabase.channel("online") {
                presence { key = uid }
            }
            try {
                coroutineScope {
                    launch {
                        ch.presenceChangeFlow().collect {
                            OnlineState.ids = ch.currentPresences<PresenceUser>().map { it.user_id }.toSet()
                        }
                    }
                    // Track each time the socket is subscribed, so a reconnect keeps me online.
                    launch {
                        ch.status.collect { status ->
                            if (status == RealtimeChannel.Status.SUBSCRIBED) {
                                runCatching { ch.track(buildJsonObject { put("user_id", uid) }) }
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
            }
        }
    }
}

/** Green dot for online, hollow grey ring for offline, cut into the bottom right of an avatar. */
@Composable
fun PresenceDot(online: Boolean, avatarSize: Int, modifier: Modifier = Modifier) {
    val dot = (avatarSize * 0.3f).coerceAtLeast(9f).dp
    // Cross-fade and scale between the two states, so a change animates.
    val t by animateFloatAsState(
        targetValue = if (online) 1f else 0f,
        animationSpec = tween(300),
        label = "presence",
    )
    Box(
        modifier
            .size(dot + 4.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.background),
    ) {
        Box(
            Modifier
                .padding(2.dp)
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
                .padding(2.dp)
                .size(dot)
                .clip(CircleShape)
                .border(2.5.dp, Color(0xFF8E8E93), CircleShape)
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
