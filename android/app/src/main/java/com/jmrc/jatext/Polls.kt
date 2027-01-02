package com.jmrc.jatext

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.roundToInt

const val POLL_MIN_OPTIONS = 2
const val POLL_MAX_OPTIONS = 10
const val POLL_MAX_QUESTION = 200
const val POLL_MAX_OPTION = 100

private const val DAY_MS = 86_400_000L

/** Poll body stored on the message (messages.poll). ends_at is set for a timed poll or one ended early. */
@Serializable
data class PollData(
    val question: String = "",
    val options: List<String> = emptyList(),
    val ends_at: String? = null,
)

/** One vote (poll_votes). The database allows one per person per poll. */
@Serializable
data class PollVoteRow(
    val message_id: String,
    val user_id: String,
    val option_index: Int,
)

/** Only the poll body of a message, used to refresh end times. */
@Serializable
data class PollEndRow(
    val id: String,
    val poll: PollData? = null,
)

private class PollRow(val id: Int, val text: String, val gone: Boolean = false)

private class EndChoice(val label: String, val ms: Long?)

private val END_CHOICES = listOf(
    EndChoice("No end", null),
    EndChoice("1 hour", 3_600_000L),
    EndChoice("1 day", DAY_MS),
    EndChoice("7 days", 7 * DAY_MS),
)

/** "3d 2h left", "5h 10m left", "42m left", or "Ending now". */
fun pollTimeLeft(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return when {
        s >= 86_400 -> "${s / 86_400}d ${(s % 86_400) / 3600}h left"
        s >= 3600 -> "${s / 3600}h ${(s % 3600) / 60}m left"
        s >= 60 -> "${s / 60}m left"
        else -> "Ending now"
    }
}

/** Epoch millis for an ISO timestamp from the database, or null. */
fun pollEndMs(iso: String?): Long? =
    iso?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }

/** Question, 2 to 10 options and an optional end time. Option rows animate in and out. */
@Composable
fun PollDialog(
    conversationId: String,
    dark: Boolean,
    onClose: () -> Unit,
    onSent: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var question by remember { mutableStateOf("") }
    val rows = remember {
        mutableStateListOf(PollRow(1, ""), PollRow(2, ""))
    }
    var nextId by remember { mutableIntStateOf(3) }
    var endIndex by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val live = rows.filter { !it.gone }
    val cleaned = live.map { it.text.trim() }.filter { it.isNotEmpty() }
    val distinct = cleaned.map { it.lowercase() }.toSet().size == cleaned.size
    val tooLong = cleaned.any { it.length > POLL_MAX_OPTION }
    val trimmedQ = question.trim()
    val canSend = trimmedQ.isNotEmpty() &&
        trimmedQ.length <= POLL_MAX_QUESTION &&
        cleaned.size >= POLL_MIN_OPTIONS &&
        distinct &&
        !tooLong &&
        !busy
    val fieldFill = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f)
    val ink = MaterialTheme.colorScheme.onSurface

    GlassDialog(dark = dark, width = 420, onClose = onClose) { close ->
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Create poll", color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)

            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(fieldFill)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (question.isEmpty()) {
                    Text("Ask a question", color = ink.copy(alpha = 0.35f), fontSize = 15.sp)
                }
                BasicTextField(
                    value = question,
                    onValueChange = { if (it.length <= POLL_MAX_QUESTION) question = it },
                    textStyle = TextStyle(color = ink, fontSize = 15.sp),
                    cursorBrush = SolidColor(ink),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            rows.forEach { row ->
                key(row.id) {
                    var shown by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) { shown = true }
                    LaunchedEffect(row.gone) {
                        if (row.gone) {
                            delay(180)
                            rows.removeAll { it.id == row.id }
                        }
                    }
                    AnimatedVisibility(
                        visible = shown && !row.gone,
                        enter = fadeIn(tween(160)) + expandVertically(tween(160)),
                        exit = fadeOut(tween(140)) + shrinkVertically(tween(140)),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(fieldFill)
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                            ) {
                                if (row.text.isEmpty()) {
                                    Text(
                                        "Option ${live.indexOf(row) + 1}",
                                        color = ink.copy(alpha = 0.35f),
                                        fontSize = 15.sp,
                                    )
                                }
                                BasicTextField(
                                    value = row.text,
                                    onValueChange = { v ->
                                        if (v.length <= POLL_MAX_OPTION) {
                                            val i = rows.indexOfFirst { it.id == row.id }
                                            if (i >= 0) rows[i] = PollRow(row.id, v)
                                        }
                                    },
                                    textStyle = TextStyle(color = ink, fontSize = 15.sp),
                                    cursorBrush = SolidColor(ink),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (live.size > POLL_MIN_OPTIONS) {
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            val i = rows.indexOfFirst { it.id == row.id }
                                            if (i >= 0) rows[i] = PollRow(row.id, row.text, gone = true)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Remove option",
                                        tint = ink.copy(alpha = 0.6f),
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val canAdd = live.size < POLL_MAX_OPTIONS
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(RoundedCornerShape(21.dp))
                    .border(BorderStroke(1.dp, ink.copy(alpha = 0.12f)), RoundedCornerShape(21.dp))
                    .clickable(enabled = canAdd) {
                        rows.add(PollRow(nextId, ""))
                        nextId++
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = null,
                    tint = Color(0xFF007AFF).copy(alpha = if (canAdd) 1f else 0.4f),
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "Add option",
                    color = Color(0xFF007AFF).copy(alpha = if (canAdd) 1f else 0.4f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Poll ends",
                    color = ink.copy(alpha = 0.55f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    END_CHOICES.forEachIndexed { i, choice ->
                        val on = endIndex == i
                        val fill by animateColorAsState(
                            if (on) (if (dark) Color.White else Color.Black) else Color.Transparent,
                            animationSpec = tween(200),
                            label = "endChip",
                        )
                        Box(
                            Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(fill, RoundedCornerShape(18.dp))
                                .border(
                                    BorderStroke(1.dp, if (on) Color.Transparent else ink.copy(alpha = 0.12f)),
                                    RoundedCornerShape(18.dp),
                                )
                                .clickable { endIndex = i },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                choice.label,
                                color = if (on) (if (dark) Color.Black else Color.White) else ink.copy(alpha = 0.75f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Text(
                if (!canAdd) "A poll can have up to $POLL_MAX_OPTIONS options."
                else "Between $POLL_MIN_OPTIONS and $POLL_MAX_OPTIONS options. Each person can vote once.",
                color = ink.copy(alpha = 0.5f),
                fontSize = 12.sp,
            )
            if (!distinct) Text("Options must be different.", color = Color(0xFFFF453A), fontSize = 13.sp)
            if (tooLong) {
                Text(
                    "Each option must be $POLL_MAX_OPTION characters or fewer.",
                    color = Color(0xFFFF453A),
                    fontSize = 13.sp,
                )
            }
            error?.let { Text(it, color = Color(0xFFFF453A), fontSize = 13.sp) }

            // Solid colours only: the disabled button is a grey fill, never a faded black or white.
            val buttonFill = when {
                !canSend -> if (dark) Color(0xFF3A3A3C) else Color(0xFFD1D1D6)
                dark -> Color.White
                else -> Color.Black
            }
            val buttonInk = when {
                !canSend -> Color(0xFF8E8E93)
                dark -> Color.Black
                else -> Color.White
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(23.dp))
                    .background(buttonFill)
                    .clickable(enabled = canSend) {
                        busy = true
                        error = null
                        val endsAt = END_CHOICES[endIndex].ms?.let { Instant.now().plusMillis(it).toString() }
                        scope.launch {
                            try {
                                Repo.createPoll(conversationId, trimmedQ, cleaned, endsAt)
                                busy = false
                                onSent()
                                close()
                            } catch (e: Exception) {
                                busy = false
                                error = e.message ?: "Could not create the poll."
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (busy) "Creating…" else "Create poll",
                    color = buttonInk,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Question, options with smoothly animated bars, the vote count and the time left.
 * One tap votes and the choice is final. The sender also gets "End poll now" below.
 * [endsAt] overrides the poll's own end time once the sender ends it early.
 */
@Composable
fun PollBlock(
    messageId: String,
    poll: PollData,
    votes: List<PollVoteRow>,
    meId: String,
    mine: Boolean,
    onVote: (String, Int) -> Unit,
    endsAt: String? = poll.ends_at,
    onEnd: ((String) -> Unit)? = null,
) {
    val endMs = pollEndMs(endsAt)
    // The clock ticks every 15 seconds while the poll has an end time, so the countdown and the end update live.
    val nowMs by produceState(System.currentTimeMillis(), endMs) {
        while (endMs != null) {
            value = System.currentTimeMillis()
            delay(15_000)
        }
    }
    val ended = endMs != null && nowMs >= endMs
    val total = votes.size
    val myChoice = votes.firstOrNull { it.user_id == meId }?.option_index
    // A person can change their vote until the poll ends; the latest choice counts.
    val canChange = !ended
    val ink = if (mine) Color.White else MaterialTheme.colorScheme.onSurface
    val muted = ink.copy(alpha = 0.7f)
    val track = if (mine) Color.White.copy(alpha = 0.22f) else Color(0xFF007AFF).copy(alpha = 0.18f)
    val status = when {
        endMs == null -> ""
        ended -> "Poll ended"
        else -> pollTimeLeft(endMs - nowMs)
    }

    Column(Modifier.width(240.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(poll.question, color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        poll.options.forEachIndexed { i, opt ->
            val count = votes.count { it.option_index == i }
            val pct = if (total == 0) 0 else (count * 100f / total).roundToInt()
            val frac by animateFloatAsState(
                if (total == 0) 0f else count.toFloat() / total,
                animationSpec = tween(500),
                label = "pollBar",
            )
            val chosen = myChoice == i
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(
                        BorderStroke(1.dp, if (mine) Color.White.copy(alpha = 0.3f) else ink.copy(alpha = 0.15f)),
                        RoundedCornerShape(12.dp),
                    )
                    .clickable(enabled = canChange) { if (!chosen) onVote(messageId, i) },
            ) {
                Box(
                    Modifier
                        .matchParentSize()
                        .fillMaxWidth(frac)
                        .background(track),
                )
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .border(
                                BorderStroke(1.5.dp, if (chosen) (if (mine) Color.White else Color(0xFF007AFF)) else ink.copy(alpha = 0.4f)),
                                CircleShape,
                            )
                            .background(
                                if (chosen) (if (mine) Color.White else Color(0xFF007AFF)) else Color.Transparent,
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (chosen) {
                            Box(
                                Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (mine) Color(0xFF007AFF) else Color.White),
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        opt,
                        color = ink,
                        fontSize = 14.sp,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("$count · $pct%", color = muted, fontSize = 12.sp)
                }
            }
        }
        Text(
            buildString {
                append("$total ${if (total == 1) "vote" else "votes"}")
                if (status.isNotEmpty()) append(" · $status")
                if (canChange) {
                    append(if (myChoice == null) " · Tap an option to vote" else " · Tap another option to change your vote")
                }
            },
            color = muted,
            fontSize = 12.sp,
        )
        if (onEnd != null) {
            AnimatedVisibility(
                visible = mine && !ended,
                enter = fadeIn(tween(200)) + expandVertically(tween(200)),
                exit = fadeOut(tween(160)) + shrinkVertically(tween(160)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.45f)), RoundedCornerShape(16.dp))
                        .clickable { onEnd(messageId) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("End poll now", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}
