package com.jmrc.jatext

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Inbox, reports, and announcements. Every moderator action is checked again in the database.

private val RedText = Color(0xFFEF4444)

/** A row in Settings that opens a sub-dialog. */
@Composable
fun SettingsActionRow(icon: ImageVector, label: String, dark: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(50))
            .background(if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Blue, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
            modifier = Modifier.size(16.dp),
        )
    }
}

/** Unread inbox count shared by the Settings badge and the inbox sheet. */
object InboxState {
    var unread by mutableIntStateOf(0)
        private set

    suspend fun refresh() {
        unread = runCatching { Repo.inboxUnreadCount() }.getOrDefault(unread)
    }
}

/** Red glow on the Settings icon while anything in the inbox is unread. Put inside a Box. */
@Composable
fun BoxScope.InboxUnreadDot() {
    AnimatedVisibility(
        visible = InboxState.unread > 0,
        modifier = Modifier.align(Alignment.TopEnd),
        enter = scaleIn(tween(200)) + fadeIn(tween(200)),
        exit = scaleOut(tween(200)) + fadeOut(tween(200)),
    ) {
        Box(
            Modifier
                .size(16.dp)
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(RedText.copy(alpha = 0.6f), RedText.copy(alpha = 0f)),
                            center = center,
                            radius = size.minDimension / 2f,
                        ),
                    )
                    drawCircle(color = RedText, radius = 4.dp.toPx())
                },
        )
    }
}

/** Owner name for an announcement: full name, then @username, then the app name. */
private fun ownerName(p: PersonRef?): String {
    p?.full_name?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    p?.username?.takeIf { it.isNotEmpty() }?.let { return "@$it" }
    return "JaText"
}

private data class InboxItem(
    val key: String,
    val isNotice: Boolean,
    val id: String,
    val title: String,
    val body: String,
    val createdAt: String,
    val owner: PersonRef? = null,
)

/** Settings > Inbox. Notices are deleted. Announcements are hidden for me only. */
@Composable
fun InboxDialog(me: ProfileRow, dark: Boolean, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<InboxItem>?>(null) }

    LaunchedEffect(me.id) {
        val notes = runCatching { Repo.notifications() }.getOrDefault(emptyList())
        val anns = runCatching { Repo.announcements() }.getOrDefault(emptyList())
        val hidden = runCatching { Repo.dismissedAnnouncementIds() }.getOrDefault(emptyList()).toSet()
        items = (
            notes.map { InboxItem("n-${it.id}", true, it.id, it.title, it.body, it.created_at) } +
                anns.filter { it.id !in hidden }
                    .map { InboxItem("a-${it.id}", false, it.id, it.title, it.body, it.created_at, it.owner) }
            ).sortedByDescending { parseMs(it.createdAt) }
    }

    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    val cardFill = if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.7f)
    val fill = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f)
    // One item open at a time; tapping the open one closes it.
    var openKey by remember { mutableStateOf<String?>(null) }

    GlassDialog(dark = dark, width = 400, onClose = onClose) { close ->
        Column(Modifier.fillMaxWidth()) {
            ModalTitle("Inbox", close)
            val list = items
            Column(
                Modifier
                    .heightIn(max = 600.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
            ) {
                if (list == null) {
                    Text("Loading...", fontSize = 13.sp, color = muted, modifier = Modifier.padding(vertical = 16.dp))
                } else if (list.isEmpty()) {
                    Text("Nothing here yet.", fontSize = 13.sp, color = muted, modifier = Modifier.padding(vertical = 16.dp))
                } else {
                    list.forEach { item ->
                        val expanded = openKey == item.key
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(cardFill),
                        ) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val opening = !expanded
                                        openKey = if (opening) item.key else null
                                        if (opening) scope.launch {
                                            runCatching {
                                                Repo.markInboxRead(if (item.isNotice) "notice" else "announcement", item.id)
                                            }
                                            InboxState.refresh()
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (!item.isNotice) {
                                    Avatar(url = item.owner?.avatar_url, name = ownerName(item.owner), size = 34)
                                    Spacer(Modifier.width(10.dp))
                                }
                                Column(Modifier.weight(1f)) {
                                    if (!item.isNotice) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                ownerName(item.owner),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Box(
                                                Modifier
                                                    .clip(RoundedCornerShape(50))
                                                    .background(Blue.copy(alpha = 0.15f))
                                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                                            ) {
                                                Text("OWNER", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Blue)
                                            }
                                        }
                                    }
                                    Text(
                                        item.title,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        dividerText(parseMs(item.createdAt)),
                                        fontSize = 11.sp,
                                        color = muted,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                                Icon(
                                    Icons.Filled.ChevronRight,
                                    contentDescription = null,
                                    tint = muted,
                                    modifier = Modifier.size(18.dp).rotate(if (expanded) 90f else 0f),
                                )
                            }
                            AnimatedVisibility(
                                visible = expanded,
                                enter = expandVertically(tween(200)) + fadeIn(tween(200)),
                                exit = shrinkVertically(tween(200)) + fadeOut(tween(160)),
                            ) {
                                Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
                                    Text(
                                        item.body.ifBlank { "No details." },
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                    )
                                    Row(
                                        Modifier.fillMaxWidth().padding(top = 8.dp),
                                        horizontalArrangement = Arrangement.End,
                                    ) {
                                        Row(
                                            Modifier
                                                .clip(CircleShape)
                                                .background(fill)
                                                .clickable {
                                                    items = items?.filter { it.key != item.key }
                                                    scope.launch {
                                                        runCatching {
                                                            if (item.isNotice) Repo.deleteNotification(item.id)
                                                            else Repo.dismissAnnouncement(me.id, item.id)
                                                        }
                                                        InboxState.refresh()
                                                    }
                                                }
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(Icons.Filled.Delete, contentDescription = null, tint = muted, modifier = Modifier.size(13.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Delete", fontSize = 12.sp, color = muted)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Moderator only: open reports with the reporter, the message, and the time. */
@Composable
fun ReportsDialog(dark: Boolean, onClose: () -> Unit) {
    var reports by remember { mutableStateOf<List<ReportRow>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    // Reports whose action was just applied. They collapse out, then leave the list.
    var leaving by remember { mutableStateOf(setOf<String>()) }

    LaunchedEffect(reload) {
        runCatching { Repo.reports() }
            .onSuccess {
                reports = it
                error = null
            }
            .onFailure {
                error = it.message ?: "Could not load reports"
                reports = emptyList()
            }
    }

    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    // One report open at a time; tapping the open one closes it.
    var openId by remember { mutableStateOf<String?>(null) }

    GlassDialog(dark = dark, width = 420, onClose = onClose) { close ->
        Column(Modifier.fillMaxWidth()) {
            ModalTitle("Reports", close)
            val list = reports
            Column(
                Modifier
                    .heightIn(max = 620.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
            ) {
                error?.let {
                    Text(it, fontSize = 12.sp, color = RedText, modifier = Modifier.padding(bottom = 8.dp))
                }
                if (list == null) {
                    Text("Loading...", fontSize = 13.sp, color = muted, modifier = Modifier.padding(vertical = 16.dp))
                } else if (list.isEmpty() && error == null) {
                    Text("No reports.", fontSize = 13.sp, color = muted, modifier = Modifier.padding(vertical = 16.dp))
                } else {
                    list.forEach { r ->
                        AnimatedVisibility(
                            visible = r.id !in leaving,
                            exit = shrinkVertically(tween(220)) + fadeOut(tween(200)),
                        ) {
                            ReportCard(
                                r = r,
                                dark = dark,
                                expanded = openId == r.id,
                                onToggle = { openId = if (openId == r.id) null else r.id },
                            ) {
                                // Applied: collapse this card out, then drop it and re-read,
                                // so other reports on the same takedown disappear too.
                                leaving = leaving + r.id
                                scope.launch {
                                    delay(260)
                                    reports = reports?.filter { it.id != r.id }
                                    leaving = leaving - r.id
                                    reload = reload + 1
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportCard(
    r: ReportRow,
    dark: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onApplied: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var takedown by remember { mutableStateOf(true) }
    var sanction by remember { mutableStateOf("none") }
    var amount by remember { mutableStateOf("1") }
    var unit by remember { mutableStateOf("days") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    val fill = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f)
    val cardFill = if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.7f)
    val open = r.status == "open"

    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(cardFill),
    ) {
        // Collapsed row: who reported, and the start of the message. Tap to open.
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(url = r.reporter?.avatar_url, name = who(r.reporter), size = 34)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Reported by " + who(r.reporter),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    r.content,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = muted,
                modifier = Modifier.size(18.dp).rotate(if (expanded) 90f else 0f),
            )
        }
        // Expanded details and moderator controls, animated open and closed.
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(200)) + fadeIn(tween(200)),
            exit = shrinkVertically(tween(200)) + fadeOut(tween(160)),
        ) {
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
        Text(dividerText(parseMs(r.created_at)), fontSize = 11.sp, color = muted)
        Text(
            r.content,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .padding(top = 6.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(fill)
                .padding(10.dp),
        )
        Text(
            (if (r.kind == "user") "About " else "From ") + who(r.reported),
            fontSize = 12.sp,
            color = muted,
            modifier = Modifier.padding(top = 6.dp),
        )
        // A user report has no message to take down, so the checkbox only shows for message reports.
        r.attachment_url?.let { url ->
            coil.compose.AsyncImage(
                model = url,
                contentDescription = "Attached evidence",
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.padding(top = 8.dp).fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp)),
            )
        }

        if (open) {
            if (r.kind == "message") Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = takedown, onCheckedChange = { takedown = it })
                Text("Take down the message", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ChoiceChip("No timeout or ban", sanction == "none", dark) { sanction = "none" }
                ChoiceChip("Timeout", sanction == "timeout", dark) { sanction = "timeout" }
                ChoiceChip("Ban", sanction == "ban", dark) { sanction = "ban" }
            }
            if (sanction != "none") {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it.filter { c -> c.isDigit() }.take(4) },
                        label = { Text("Length") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(110.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Row(
                        Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("minutes", "hours", "days", "months", "years").forEach { u ->
                            ChoiceChip(u, unit == u, dark) { unit = u }
                        }
                    }
                }
            }
            err?.let {
                Text(it, fontSize = 12.sp, color = RedText, modifier = Modifier.padding(top = 6.dp))
            }
            Button(
                onClick = {
                    val n = amount.toIntOrNull()
                    if (sanction != "none" && (n == null || n < 1 || n > 1000)) {
                        err = "Enter a whole number from 1 to 1000."
                        return@Button
                    }
                    scope.launch {
                        busy = true
                        err = null
                        val res = runCatching {
                            Repo.moderateReport(
                                reportId = r.id,
                                takedown = r.kind == "message" && takedown,
                                sanction = sanction,
                                amount = if (sanction == "none") null else n,
                                unit = if (sanction == "none") null else unit,
                            )
                        }
                        busy = false
                        res.onSuccess { onApplied() }
                            .onFailure { err = it.message ?: "Could not apply that action" }
                    }
                },
                enabled = !busy,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Blue),
                modifier = Modifier.fillMaxWidth().height(44.dp).padding(top = 10.dp),
            ) {
                Text(if (busy) "Applying..." else "Apply action", fontWeight = FontWeight.Medium)
            }
        } else {
            Text(
                "Resolved" + (r.resolution?.let { ": $it" } ?: ""),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = muted,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        }
        }
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, dark: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) BlueBrush
                else if (dark) androidx.compose.ui.graphics.SolidColor(Color.White.copy(alpha = 0.10f))
                else androidx.compose.ui.graphics.SolidColor(Color.Black.copy(alpha = 0.05f))
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        )
    }
}

private fun who(p: PersonRef?): String {
    if (p == null) return "Removed user"
    p.full_name?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    p.username?.takeIf { it.isNotEmpty() }?.let { return "@$it" }
    p.email?.substringBefore("@")?.takeIf { it.isNotEmpty() }?.let { return it }
    return "Unnamed"
}

/** Moderator only: announcement with a title and description for every user's inbox. */
@Composable
fun AnnouncementDialog(dark: Boolean, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var ok by remember { mutableStateOf(false) }

    GlassDialog(dark = dark, width = 400, onClose = onClose) { close ->
        Column(Modifier.fillMaxWidth()) {
            ModalTitle("Send announcement", close)
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(120) },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it.take(2000) },
                    label = { Text("Description") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                status?.let {
                    Text(
                        it,
                        fontSize = 12.sp,
                        color = if (ok) Blue else RedText,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Button(
                    onClick = {
                        val t = title.trim()
                        if (t.isEmpty()) {
                            ok = false
                            status = "Add a title."
                            return@Button
                        }
                        scope.launch {
                            busy = true
                            status = null
                            val res = runCatching { Repo.sendAnnouncement(t, body.trim()) }
                            busy = false
                            res.onSuccess {
                                title = ""
                                body = ""
                                ok = true
                                status = "Announcement sent to everyone's inbox."
                            }.onFailure {
                                ok = false
                                status = it.message ?: "Could not send"
                            }
                        }
                    },
                    enabled = !busy,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Blue),
                    modifier = Modifier.fillMaxWidth().height(44.dp).padding(top = 10.dp),
                ) {
                    Text(if (busy) "Sending..." else "Send to everyone", fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}
