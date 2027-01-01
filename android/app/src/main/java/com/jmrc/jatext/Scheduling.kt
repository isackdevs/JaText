package com.jmrc.jatext

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale

/* ------------------------------------------------------------ data -- */

/** A scheduled message still waiting to be sent. */
@Serializable
data class ScheduledRow(val id: String, val content: String, val send_at: String)

const val SCHEDULE_MAX_CHARS = 4000
private const val MIN_LEAD_MS = 60_000L
private const val MAX_LEAD_MS = 365L * 24 * 60 * 60 * 1000

object ScheduleRepo {
    /** Pending scheduled messages I sent in this chat, soonest first. */
    suspend fun pending(conversationId: String, meId: String): List<ScheduledRow> =
        supabase.from("scheduled_messages")
            .select {
                filter {
                    eq("conversation_id", conversationId)
                    eq("sender_id", meId)
                    eq("status", "pending")
                }
            }
            .decodeList<ScheduledRow>()
            .sortedBy { runCatching { OffsetDateTime.parse(it.send_at).toInstant() }.getOrDefault(Instant.MAX) }

    /** Queue a message. The database checks the time window and the block rules. */
    suspend fun schedule(conversationId: String, text: String, sendAtIso: String) {
        supabase.postgrest.rpc(
            "schedule_message",
            buildJsonObject {
                put("p_conv", conversationId)
                put("p_content", text)
                put("p_send_at", sendAtIso)
            },
        )
    }

    suspend fun cancel(id: String) {
        supabase.postgrest.rpc("cancel_scheduled_message", buildJsonObject { put("p_id", id) })
    }
}

private val sendTimeFormat = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.getDefault())

fun formatSendAt(iso: String): String = runCatching {
    OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).format(sendTimeFormat)
}.getOrDefault(iso)

/* -------------------------------------------------------- scheduled rows -- */

/** "Scheduled message" rows above the composer, with a cancel button. Animates in and out. */
@Composable
fun ScheduledRows(conversationId: String, meId: String, refresh: Int, dark: Boolean) {
    var items by remember(conversationId) { mutableStateOf<List<ScheduledRow>>(emptyList()) }
    val leaving = remember(conversationId) { mutableStateListOf<String>() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(conversationId, refresh) {
        items = runCatching { ScheduleRepo.pending(conversationId, meId) }.getOrDefault(items)
    }
    // While rows wait, re-check so a row leaves once the message has been sent.
    val waiting = items.isNotEmpty()
    LaunchedEffect(conversationId, waiting) {
        while (waiting) {
            delay(20_000)
            items = runCatching { ScheduleRepo.pending(conversationId, meId) }.getOrDefault(items)
        }
    }

    // Emit nothing when empty, so the input column does not keep an 8dp gap.
    if (items.isNotEmpty()) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { row ->
            AnimatedVisibility(
                visible = row.id !in leaving,
                enter = fadeIn(tween(200)) + expandVertically(tween(200)),
                exit = fadeOut(tween(160)) + shrinkVertically(tween(160)),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .glass(RoundedCornerShape(18.dp), dark, alpha = 0.86f)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Blue.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Schedule, contentDescription = null, tint = Blue, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Scheduled message", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            row.content,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "Sends ${formatSendAt(row.send_at)}",
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            fontSize = 12.sp,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f))
                            .clickable {
                                leaving.add(row.id)
                                scope.launch {
                                    runCatching { ScheduleRepo.cancel(row.id) }
                                    delay(160)
                                    items = items.filter { it.id != row.id }
                                    leaving.remove(row.id)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Cancel scheduled message",
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------ modal -- */

/** "Schedule messages": type, pick a future time, then Send. */
@Composable
fun ScheduleDialog(
    conversationId: String,
    dark: Boolean,
    onClose: () -> Unit,
    onScheduled: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    var sendAt by remember { mutableLongStateOf(System.currentTimeMillis() + 10 * 60_000L) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val trimmed = text.trim()
    val lead = sendAt - System.currentTimeMillis()
    val validTime = lead >= MIN_LEAD_MS && lead <= MAX_LEAD_MS
    val canSend = trimmed.isNotEmpty() && trimmed.length <= SCHEDULE_MAX_CHARS && validTime && !busy
    val fieldFill = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f)
    val ink = MaterialTheme.colorScheme.onSurface

    GlassDialog(dark = dark, width = 420, onClose = onClose) { close ->
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Schedule messages", color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)

            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(fieldFill)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (text.isEmpty()) {
                    Text("Type your message", color = ink.copy(alpha = 0.35f), fontSize = 15.sp)
                }
                BasicTextField(
                    value = text,
                    onValueChange = { if (it.length <= SCHEDULE_MAX_CHARS) text = it },
                    textStyle = TextStyle(color = ink, fontSize = 15.sp),
                    cursorBrush = SolidColor(Blue),
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth().height(96.dp),
                )
            }

            Text("Send at", color = ink.copy(alpha = 0.6f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PickChip(label = "Date", value = dateLabel(sendAt), dark = dark, modifier = Modifier.weight(1f)) {
                    val cal = Calendar.getInstance().apply { timeInMillis = sendAt }
                    DatePickerDialog(
                        context,
                        { _, y, m, d ->
                            val c = Calendar.getInstance().apply {
                                timeInMillis = sendAt
                                set(y, m, d)
                            }
                            sendAt = c.timeInMillis
                        },
                        cal.get(Calendar.YEAR),
                        cal.get(Calendar.MONTH),
                        cal.get(Calendar.DAY_OF_MONTH),
                    ).apply { datePicker.minDate = System.currentTimeMillis() }.show()
                }
                PickChip(label = "Time", value = timeLabel(sendAt), dark = dark, modifier = Modifier.weight(1f)) {
                    val cal = Calendar.getInstance().apply { timeInMillis = sendAt }
                    TimePickerDialog(
                        context,
                        { _, h, min ->
                            val c = Calendar.getInstance().apply {
                                timeInMillis = sendAt
                                set(Calendar.HOUR_OF_DAY, h)
                                set(Calendar.MINUTE, min)
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                            }
                            sendAt = c.timeInMillis
                        },
                        cal.get(Calendar.HOUR_OF_DAY),
                        cal.get(Calendar.MINUTE),
                        false,
                    ).show()
                }
            }

            Text(
                if (validTime) {
                    "Sends ${formatSendAt(Instant.ofEpochMilli(sendAt).toString())}, even if JaText is closed."
                } else {
                    "Pick a time at least a minute from now, within a year."
                },
                color = ink.copy(alpha = 0.5f),
                fontSize = 12.sp,
            )
            error?.let { Text(it, color = Color(0xFFFF453A), fontSize = 13.sp) }

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(23.dp))
                    .background(if (canSend) BlueBrush else SolidColor(fieldFill))
                    .clickable(enabled = canSend) {
                        busy = true
                        error = null
                        scope.launch {
                            runCatching {
                                ScheduleRepo.schedule(conversationId, trimmed, Instant.ofEpochMilli(sendAt).toString())
                            }.onSuccess {
                                busy = false
                                onScheduled()
                                close()
                            }.onFailure {
                                busy = false
                                error = it.message ?: "Could not schedule the message."
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (busy) "Scheduling…" else "Send",
                    color = if (canSend) Color.White else ink.copy(alpha = 0.35f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private fun dateLabel(millis: Long): String =
    java.text.SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(millis)

private fun timeLabel(millis: Long): String =
    java.text.SimpleDateFormat("h:mm a", Locale.getDefault()).format(millis)

@Composable
private fun PickChip(
    label: String,
    value: String,
    dark: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val fill = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f)
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(fill)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), fontSize = 12.sp)
        Text(value, color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/* ------------------------------------------------------------ + popup -- */

enum class PlusChoice { Attachments, Poll, Schedule }

/**
 * The popup above the input bar, opened by the + button. Dims the chat behind it.
 * A tap outside closes it with no ripple. Rows fade and rise in one after another.
 */
@Composable
fun PlusMenuOverlay(
    open: Boolean,
    bottomOffset: Dp,
    dark: Boolean,
    onDismiss: () -> Unit,
    onPick: (PlusChoice) -> Unit,
) {
    // Dim layer.
    AnimatedVisibility(
        visible = open,
        modifier = Modifier.fillMaxSize(),
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(160)),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.25f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
    }

    // The card, sitting just above the input pill on the left.
    // The input bar's height is measured after the first frame, so the offset can be briefly
    // negative (0 minus 2dp). Compose rejects negative padding, so clamp it.
    val safeBottom = bottomOffset.coerceAtLeast(0.dp)
    Box(
        Modifier
            .fillMaxSize()
            .padding(start = 20.dp, bottom = safeBottom),
        contentAlignment = Alignment.BottomStart,
    ) {
        AnimatedVisibility(
            visible = open,
            enter = fadeIn(tween(200)) +
                scaleIn(tween(240), initialScale = 0.85f, transformOrigin = TransformOrigin(0f, 1f)) +
                slideInVertically(tween(240)) { it / 5 },
            exit = fadeOut(tween(160)) +
                scaleOut(tween(160), targetScale = 0.85f, transformOrigin = TransformOrigin(0f, 1f)) +
                slideOutVertically(tween(160)) { it / 5 },
        ) {
            Column(
                Modifier
                    .width(260.dp)
                    .clip(RoundedCornerShape(24.dp))
                    // Grey frosted tinted glass. Opaque enough that the chat behind never shows through.
                    .background(
                        if (dark) Color(0xF03A3D45) else Color(0xF0DADBE0),
                        RoundedCornerShape(24.dp),
                    )
                    .border(
                        1.dp,
                        if (dark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.7f),
                        RoundedCornerShape(24.dp),
                    )
                    .padding(vertical = 8.dp),
            ) {
                PlusRow(index = 0, open = open, label = "Attachments", icon = Icons.Filled.AttachFile, dark = dark) {
                    onPick(PlusChoice.Attachments)
                }
                PlusRow(index = 1, open = open, label = "Poll", icon = Icons.Filled.BarChart, dark = dark) {
                    onPick(PlusChoice.Poll)
                }
                PlusRow(index = 2, open = open, label = "Schedule Message", icon = Icons.Filled.Schedule, dark = dark) {
                    onPick(PlusChoice.Schedule)
                }
            }
        }
    }
}

@Composable
private fun PlusRow(
    index: Int,
    open: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    dark: Boolean,
    onClick: () -> Unit,
) {
    // Each row starts a little later than the one above it.
    val t by animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = tween(220, delayMillis = index * 45),
        label = "plus-row",
    )
    val fill = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f)
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = t
                translationY = (1f - t) * 10.dp.toPx()
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).background(fill),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}
