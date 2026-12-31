package com.jmrc.jatext

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.key
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

const val POLL_MIN_OPTIONS = 2
const val POLL_MAX_OPTIONS = 10
const val POLL_MAX_QUESTION = 200
const val POLL_MAX_OPTION = 100

/** Poll body stored on the message (messages.poll). */
@Serializable
data class PollData(
    val question: String = "",
    val options: List<String> = emptyList(),
)

/** One vote (poll_votes). The database allows one per person per poll. */
@Serializable
data class PollVoteRow(
    val message_id: String,
    val user_id: String,
    val option_index: Int,
)

private class PollRow(val id: Int, val text: String, val gone: Boolean = false)

/** Question plus 2 to 10 options. Option rows animate in and out. */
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
                    textStyle = androidx.compose.ui.text.TextStyle(color = ink, fontSize = 15.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(ink),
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
                                    textStyle = androidx.compose.ui.text.TextStyle(color = ink, fontSize = 15.sp),
                                    cursorBrush = androidx.compose.ui.graphics.SolidColor(ink),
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

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(23.dp))
                    .background(if (dark) Color.White else Color.Black)
                    .alpha(if (canSend) 1f else 0.35f)
                    .clickable(enabled = canSend) {
                        busy = true
                        error = null
                        scope.launch {
                            try {
                                Repo.createPoll(conversationId, trimmedQ, cleaned)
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
                    color = if (dark) Color.Black else Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Question, options with animated bars, and the vote count. One tap votes; the choice is final. */
@Composable
fun PollBlock(
    messageId: String,
    poll: PollData,
    votes: List<PollVoteRow>,
    meId: String,
    mine: Boolean,
    onVote: (String, Int) -> Unit,
) {
    val total = votes.size
    val myChoice = votes.firstOrNull { it.user_id == meId }?.option_index
    val ink = if (mine) Color.White else MaterialTheme.colorScheme.onSurface
    val muted = ink.copy(alpha = 0.7f)
    val track = if (mine) Color.White.copy(alpha = 0.22f) else Color(0xFF007AFF).copy(alpha = 0.18f)

    Column(Modifier.width(240.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(poll.question, color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        poll.options.forEachIndexed { i, opt ->
            val count = votes.count { it.option_index == i }
            val pct = if (total == 0) 0f else count.toFloat() / total
            val frac by animateFloatAsState(pct, animationSpec = tween(500), label = "pollBar")
            val chosen = myChoice == i
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(
                        BorderStroke(1.dp, if (mine) Color.White.copy(alpha = 0.3f) else ink.copy(alpha = 0.15f)),
                        RoundedCornerShape(12.dp),
                    )
                    .clickable(enabled = myChoice == null) { onVote(messageId, i) },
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
                    Text("$count", color = muted, fontSize = 12.sp)
                }
            }
        }
        Text(
            "$total ${if (total == 1) "vote" else "votes"}" +
                if (myChoice == null) " · Tap an option to vote" else "",
            color = muted,
            fontSize = 12.sp,
        )
    }
}
