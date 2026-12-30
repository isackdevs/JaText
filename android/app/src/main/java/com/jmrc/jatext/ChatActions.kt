package com.jmrc.jatext

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Chat header menu, confirmations, report, search, block, and the Settings blocked list.
// Every surface and every button animates in and out.

private const val MIN_REASON_WORDS = 10
private const val MAX_REASON_WORDS = 200
private const val MAX_REASON_CHARS = 4000
private const val REPORT_IMAGE_MAX_BYTES = 5 * 1024 * 1024
private val RedAction = Color(0xFFEF4444)

/** Which wipe is being confirmed. Clear empties the chat; delete removes it. */
internal enum class Wipe { Clear, Delete }

/** Bumped whenever a block or unblock happens, so open chats and lists re-read. */
object BlockEvents {
    var version by mutableIntStateOf(0)
        private set

    fun bump() {
        version++
    }
}

/** One row of the chat header menu. */
data class ChatMenuItem(
    val label: String,
    val icon: ImageVector,
    val soon: Boolean,
    val danger: Boolean,
    val run: () -> Unit,
)

/** Scale that dips while a finger is on the control, so every button answers the touch. */
@Composable
private fun pressScale(src: MutableInteractionSource): Float {
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, label = "press")
    return scale
}

/** Pill-shaped button that scales on press. */
@Composable
internal fun PillButton(
    label: String,
    textColor: Color,
    fill: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val scale = pressScale(src)
    val indication = LocalIndication.current
    Box(
        modifier
            .height(44.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(50))
            .background(fill)
            .clickable(interactionSource = src, indication = indication, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            modifier = Modifier.padding(horizontal = 18.dp),
        )
    }
}

/** Any tappable block that scales on press (search results, menu rows). */
@Composable
internal fun PressBox(modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val scale = pressScale(src)
    val indication = LocalIndication.current
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = src, indication = indication, onClick = onClick),
    ) {
        content()
    }
}

/**
 * The ⋮ menu under the chat header. It fades and scales from the top right, and a tap
 * anywhere else closes it.
 */
@Composable
fun ChatActionsMenu(
    open: Boolean,
    items: List<ChatMenuItem>,
    dark: Boolean,
    onDismiss: () -> Unit,
) {
    // Full-screen scrim: outside taps close the menu. Fades with it.
    AnimatedVisibility(
        visible = open,
        modifier = Modifier.fillMaxSize(),
        enter = fadeIn(tween(160)),
        exit = fadeOut(tween(160)),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
        )
    }

    Box(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(top = 64.dp, end = 12.dp),
        contentAlignment = Alignment.TopEnd,
    ) {
        AnimatedVisibility(
            visible = open,
            enter = fadeIn(tween(160)) +
                scaleIn(tween(160), initialScale = 0.92f, transformOrigin = TransformOrigin(1f, 0f)),
            exit = fadeOut(tween(160)) +
                scaleOut(tween(160), targetScale = 0.92f, transformOrigin = TransformOrigin(1f, 0f)),
        ) {
            Column(
                Modifier
                    .width(230.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (dark) DarkSurface.copy(alpha = 0.97f) else Color.White.copy(alpha = 0.96f))
                    .border(
                        1.dp,
                        if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f),
                        RoundedCornerShape(20.dp),
                    )
                    .padding(vertical = 6.dp),
            ) {
                items.forEach { item -> ChatMenuRow(item) }
            }
        }
    }
}

@Composable
private fun ChatMenuRow(item: ChatMenuItem) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    val tint = when {
        item.soon -> muted
        item.danger -> RedAction
        else -> MaterialTheme.colorScheme.onSurface
    }
    PressBox(
        Modifier
            .fillMaxWidth()
            .height(44.dp),
        onClick = { if (!item.soon) item.run() },
    ) {
        Row(
            Modifier
                .fillMaxSize()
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

/** Second step of the double confirmation for Clear chat and Delete chat. */
@Composable
internal fun WipeConfirmDialog(
    kind: Wipe,
    stage: Int,
    dark: Boolean,
    onNext: () -> Unit,
    onFinal: () -> Unit,
    onCancel: () -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    val fill = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f)
    val title = when {
        stage == 2 -> "Are you absolutely sure?"
        kind == Wipe.Clear -> "Clear this chat?"
        else -> "Delete this chat?"
    }
    val body = when {
        stage == 2 -> "This cannot be undone."
        kind == Wipe.Clear -> "This removes every message in this chat from your side only. The other person keeps theirs."
        else -> "This removes the chat from your list and hides its messages for you only. The other person keeps theirs."
    }
    val action = when {
        stage == 1 -> "Continue"
        kind == Wipe.Clear -> "Yes, clear chat"
        else -> "Yes, delete chat"
    }
    GlassDialog(dark = dark, width = 320, onClose = onCancel) { close ->
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(body, fontSize = 13.sp, color = muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            PillButton(action, Color.White, RedAction, Modifier.fillMaxWidth()) {
                if (stage == 1) {
                    onNext()
                } else {
                    // Close with the animation, then run the wipe.
                    close()
                    onFinal()
                }
            }
            Spacer(Modifier.height(8.dp))
            PillButton("Cancel", MaterialTheme.colorScheme.onSurface, fill, Modifier.fillMaxWidth()) { close() }
        }
    }
}

/** Shown in place of the message bar while I have blocked this person. */
@Composable
fun BlockedBar(name: String, dark: Boolean, onUnblock: () -> Unit, onDelete: () -> Unit) {
    val fill = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f)
    Column(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(26.dp), dark, alpha = 0.85f)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "You have blocked $name. You won't be able to chat.",
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Unblock", Blue, fill, Modifier.weight(1f), onUnblock)
            PillButton("Delete chat", RedAction, fill, Modifier.weight(1f), onDelete)
        }
    }
}

/** Search this chat's loaded messages. [messages] is newest first. Tapping a result jumps to it. */
@Composable
fun ChatSearchDialog(
    messages: List<Bubble>,
    me: String,
    otherName: String,
    dark: Boolean,
    onPick: (String) -> Unit,
    onClose: () -> Unit,
) {
    var q by remember { mutableStateOf("") }
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    val term = q.trim().lowercase()
    val results: List<Bubble> = if (term.isEmpty()) {
        emptyList()
    } else {
        messages.filter { !it.unsent && it.content.lowercase().contains(term) }.take(100)
    }

    GlassDialog(dark = dark, width = 400, onClose = onClose) { close ->
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            OutlinedTextField(
                value = q,
                onValueChange = { q = it },
                singleLine = true,
                label = { Text("Search $otherName's chat") },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            if (term.isEmpty()) {
                Text(
                    "Type to search this chat.",
                    fontSize = 13.sp,
                    color = muted,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    textAlign = TextAlign.Center,
                )
            } else if (results.isEmpty()) {
                Text(
                    "No messages match \"${q.trim()}\".",
                    fontSize = 13.sp,
                    color = muted,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    textAlign = TextAlign.Center,
                )
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                items(results, key = { it.key }) { b ->
                    PressBox(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)),
                        onClick = {
                            close()
                            onPick(b.serverId ?: b.key)
                        },
                    ) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Text(
                                if (b.senderId == me) "You" else otherName,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Blue,
                            )
                            Text(b.content, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                dividerText(parseMs(b.createdAt)) + " " + timeText(parseMs(b.createdAt)),
                                fontSize = 11.sp,
                                color = muted,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Report another person. The reason needs 10 to 200 words. An image is optional.
 * The report goes into the same moderation queue as message reports.
 */
@Composable
fun ReportUserDialog(
    reporterId: String,
    target: ProfileRow,
    dark: Boolean,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val words = reason.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
    val tooLong = words > MAX_REASON_WORDS
    val enough = words >= MIN_REASON_WORDS && !tooLong
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    val fill = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f)

    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            picked = uri
        }
    }

    fun send(close: () -> Unit) {
        if (!enough || busy) return
        busy = true
        err = null
        scope.launch {
            try {
                var attachment: String? = null
                val uri = picked
                if (uri != null) {
                    val resolver = context.contentResolver
                    val mime = resolver.getType(uri) ?: "image/jpeg"
                    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Could not read that image.")
                    if (bytes.size > REPORT_IMAGE_MAX_BYTES) {
                        throw IllegalStateException("The image must be smaller than 5 MB.")
                    }
                    attachment = Repo.uploadReportImage(reporterId, bytes, mime)
                }
                Repo.reportUser(target.id, reason.trim(), attachment)
                busy = false
                close()
                Toast.makeText(context, "Report sent. Check your inbox in Settings.", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                busy = false
                err = e.message ?: "Could not send the report."
            }
        }
    }

    GlassDialog(dark = dark, width = 400, onClose = onClose) { close ->
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Report ${displayName(target)}", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "Explain why, in your own words. A moderator reads every report.",
                fontSize = 13.sp,
                color = muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = reason,
                onValueChange = {
                    if (it.length <= MAX_REASON_CHARS) {
                        reason = it
                    }
                },
                placeholder = { Text("What happened? Write 10 to 200 words.") },
                minLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "$words/$MAX_REASON_WORDS words" +
                    if (!enough && !tooLong) " (at least $MIN_REASON_WORDS)" else "",
                fontSize = 12.sp,
                color = when {
                    tooLong -> RedAction
                    enough -> Blue
                    else -> muted
                },
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
            Spacer(Modifier.height(10.dp))

            val attached = picked
            if (attached != null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    coil.compose.AsyncImage(
                        model = attached,
                        contentDescription = "Attached image",
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)),
                    )
                    Spacer(Modifier.width(10.dp))
                    PillButton("Remove", MaterialTheme.colorScheme.onSurface, fill) { picked = null }
                }
            } else {
                PillButton("Add a photo (optional)", MaterialTheme.colorScheme.onSurface, fill) {
                    photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }

            err?.let {
                Text(it, fontSize = 12.sp, color = RedAction, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }

            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Cancel", MaterialTheme.colorScheme.onSurface, fill, Modifier.weight(1f)) {
                    if (!busy) close()
                }
                PillButton(
                    if (busy) "Sending..." else "Send report",
                    Color.White,
                    if (enough && !busy) Blue else Blue.copy(alpha = 0.35f),
                    Modifier.weight(1f),
                ) { send(close) }
            }
        }
    }
}

private fun personName(p: PersonRef?): String {
    if (p == null) return "Removed user"
    p.full_name?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    p.username?.takeIf { it.isNotEmpty() }?.let { return "@$it" }
    p.email?.substringBefore("@")?.takeIf { it.isNotEmpty() }?.let { return it }
    return "Unnamed"
}

/** Settings > Blocked users. Each row has the avatar on the left and an Unblock button. */
@Composable
fun BlockedUsersDialog(dark: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<BlockedRow>?>(null) }
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    val fill = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f)

    LaunchedEffect(Unit) {
        rows = runCatching { Repo.blockedUsers() }.getOrDefault(emptyList())
    }

    GlassDialog(dark = dark, width = 400, onClose = onClose) { close ->
        Column(Modifier.fillMaxWidth()) {
            ModalTitle("Blocked users", close)
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
            ) {
                val list = rows
                when {
                    list == null -> Text(
                        "Loading...",
                        fontSize = 13.sp,
                        color = muted,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        textAlign = TextAlign.Center,
                    )
                    list.isEmpty() -> Text(
                        "No blocked users.",
                        fontSize = 13.sp,
                        color = muted,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        textAlign = TextAlign.Center,
                    )
                    else -> list.forEach { row ->
                        BlockedUserRow(
                            row = row,
                            fill = fill,
                            onRemoved = { rows = rows?.filter { it.blocked_id != row.blocked_id } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BlockedUserRow(row: BlockedRow, fill: Color, onRemoved: () -> Unit) {
    val p = row.blocked
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf(false) }
    var gone by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    AnimatedVisibility(
        visible = shown && !gone,
        enter = fadeIn(tween(180)) + expandVertically(tween(180)),
        exit = fadeOut(tween(160)) + shrinkVertically(tween(160)),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(url = p?.avatar_url, name = personName(p), size = 40)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    personName(p),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                p?.username?.takeIf { it.isNotBlank() }?.let {
                    Text("@$it", fontSize = 12.sp, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(8.dp))
            PillButton("Unblock", Blue, fill) {
                scope.launch {
                    val ok = runCatching { Repo.unblock(row.blocked_id) }.isSuccess
                    if (ok) {
                        BlockEvents.bump()
                        // Collapse the row out, then drop it from the list.
                        gone = true
                        delay(180)
                        onRemoved()
                    } else {
                        Toast.makeText(context, "Could not unblock. Try again.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
}
