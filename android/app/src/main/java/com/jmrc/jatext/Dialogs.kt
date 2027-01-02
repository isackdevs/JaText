package com.jmrc.jatext

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.style.TextAlign
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Camera
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.realtime
import androidx.compose.foundation.layout.width
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.OffsetDateTime

private const val CLOSE_MS = 220L
private const val FIVE_DAYS_MS = 5L * 24 * 60 * 60 * 1000

/**
 * Glass modal that animates in and out. Closing (from a button, the scrim, or
 * back) plays the exit animation first, then removes the dialog.
 */
@Composable
fun GlassDialog(
    dark: Boolean,
    width: Int,
    onClose: () -> Unit,
    content: @Composable (close: () -> Unit) -> Unit,
) {
    var show by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val close: () -> Unit = { if (!closing) { show = false; closing = true } }

    LaunchedEffect(Unit) { show = true }
    LaunchedEffect(closing) {
        if (closing) {
            delay(CLOSE_MS)
            onClose()
        }
    }

    val scrim by animateFloatAsState(
        targetValue = if (show) 1f else 0f,
        animationSpec = tween(200),
        label = "scrim",
    )

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = true),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.25f * scrim))
                .padding(16.dp)
                // No ripple: a tap outside closes the popup quietly, like a normal dismiss.
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = close,
                ),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedVisibility(
                visible = show,
                enter = fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.96f),
                exit = fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.96f),
            ) {
                Column(
                    Modifier
                        .widthIn(max = width.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(if (dark) DarkSurface.copy(alpha = 0.97f) else Color.White.copy(alpha = 0.94f))
                        // Swallow taps so the card does not close the dialog.
                        .pointerInput(Unit) { detectTapGestures { } },
                ) {
                    content(close)
                }
            }
        }
    }
}

/** Header for a You subpage: back arrow and page name, Done on the right. */
@Composable
internal fun SubpageTitle(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
        }
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        TextButton(onClick = onBack) {
            Text("Done", color = Blue, fontWeight = FontWeight.Medium)
        }
    }
}

private fun subpageTitle(section: String): String = when (section) {
    "account" -> "Account"
    "appearance" -> "Appearance"
    "notifications" -> "Notifications"
    else -> "Settings"
}

@Composable
internal fun ModalTitle(title: String, onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        TextButton(onClick = onClose) {
            Text("Done", color = Blue, fontWeight = FontWeight.Medium)
        }
    }
}

// --- Profile ----------------------------------------------------------------

@Composable
fun ProfileDialog(
    profile: ProfileRow,
    canMessage: Boolean,
    dark: Boolean,
    onMessage: (ProfileRow) -> Unit,
    onClose: () -> Unit,
) {
    val name = displayName(profile)
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
    GlassDialog(dark = dark, width = 480, onClose = onClose) { close ->
        Column {
            // Banner strip, then the avatar overlapping its bottom edge in normal flow.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(128.dp)
                    .background(Brush2)
            ) {
                if (!profile.banner_url.isNullOrBlank()) {
                    coil.compose.AsyncImage(
                        model = profile.banner_url,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp).padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Half of the avatar sits over the banner; the layout keeps it in normal flow.
                PresenceAvatar(
                    url = profile.avatar_url,
                    name = name,
                    size = 96,
                    userId = profile.id,
                    modifier = Modifier.negativeTop(48.dp),
                )
                Text(name, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                if (handleOf(profile).isNotEmpty()) {
                    Box(
                        Modifier
                            .padding(top = 4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Blue.copy(alpha = 0.12f))
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                    ) {
                        Text(handleOf(profile), color = Blue, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (!profile.pronouns.isNullOrBlank()) {
                    Box(
                        Modifier
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.05f))
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                    ) {
                        Text(profile.pronouns!!, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    }
                }
                Text(
                    profile.bio?.takeIf { it.isNotBlank() } ?: "No bio yet",
                    fontSize = 14.sp,
                    color = if (profile.bio.isNullOrBlank()) muted else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    modifier = Modifier.padding(top = 12.dp),
                )
                if (canMessage) {
                    Button(
                        onClick = { onMessage(profile); close() },
                        shape = CircleShape,
                        modifier = Modifier.padding(top = 20.dp).fillMaxWidth().height(44.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Blue),
                    ) {
                        Icon(Icons.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Message", fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

private val Brush2 = androidx.compose.ui.graphics.Brush.linearGradient(
    listOf(Color(0xFF1A88FF), Color(0xFF0055CC))
)

// --- People -----------------------------------------------------------------

private enum class PersonState { Friend, Requested, Incoming, None }

@Composable
fun PeopleDialog(vm: AppViewModel, me: ProfileRow, dark: Boolean, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var friends by remember { mutableStateOf(listOf<ProfileRow>()) }
    var incoming by remember { mutableStateOf(listOf<FriendRequestRow>()) }
    var outgoing by remember { mutableStateOf(listOf<FriendRequestRow>()) }
    var profiles by remember { mutableStateOf(mapOf<String, ProfileRow>()) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(listOf<ProfileRow>()) }
    var sentTo by remember { mutableStateOf(setOf<String>()) }
    var toast by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }

    val load: suspend () -> Unit = {
        friends = Repo.profilesIn(Repo.friendIds(me.id))
        val reqs = Repo.pendingRequests()
        incoming = reqs.filter { it.receiver_id == me.id }
        outgoing = reqs.filter { it.sender_id == me.id }
        val ids = reqs.flatMap { listOf(it.sender_id, it.receiver_id) }.filter { it != me.id }.distinct()
        profiles = Repo.profilesIn(ids).associateBy { it.id }
    }

    LaunchedEffect(me.id) {
        runCatching { load() }
        // Live: requests changing elsewhere refresh this list.
        val ch = supabase.channel("people-${me.id}")
        val changes = ch.postgresChangeFlow<PostgresAction>(schema = "public") { table = "friend_requests" }
        launch { changes.collect { runCatching { load() } } }
        ch.subscribe()
        try {
            awaitCancellation()
        } finally {
            withContext(NonCancellable) { supabase.realtime.removeChannel(ch) }
        }
    }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) {
            results = emptyList()
            return@LaunchedEffect
        }
        delay(150)
        results = runCatching { Repo.search(q, me.id) }.getOrDefault(emptyList())
    }

    LaunchedEffect(toast) {
        if (toast != null) {
            delay(2600)
            toast = null
        }
    }

    fun stateOf(p: ProfileRow): PersonState = when {
        friends.any { it.id == p.id } -> PersonState.Friend
        outgoing.any { it.receiver_id == p.id } || sentTo.contains(p.id) -> PersonState.Requested
        incoming.any { it.sender_id == p.id } -> PersonState.Incoming
        else -> PersonState.None
    }

    fun act(id: String, block: suspend () -> Unit) {
        scope.launch {
            busy = id
            try {
                block()
            } catch (e: Exception) {
                toast = e.message ?: "Something went wrong"
            }
            busy = null
        }
    }

    GlassDialog(dark = dark, width = 420, onClose = onClose) { close ->
        Column(Modifier.fillMaxWidth()) {
            ModalTitle("People", close)

            Row(
                Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.05f))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf("Friends", "Add", "Requests").forEachIndexed { i, label ->
                    val badge = if (i == 2) incoming.size else 0
                    val selected = tab == i
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) BlueBrush else androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                            .clickable { tab = i }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (badge > 0) "$label ($badge)" else label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        )
                    }
                }
            }

            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                when (tab) {
                    0 -> {
                        if (friends.isEmpty()) {
                            Text("No friends yet. Use Add to find people.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f), modifier = Modifier.padding(12.dp))
                        }
                        LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(friends, key = { it.id }) { p ->
                                PersonRow(p) {
                                    Button(
                                        onClick = {
                                            act(p.id) {
                                                val convId = Repo.openConversation(p.id)
                                                vm.reload()
                                                vm.activeId = convId
                                                close()
                                            }
                                        },
                                        enabled = busy != p.id,
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(containerColor = Blue),
                                    ) { Text("Message", fontSize = 13.sp) }
                                }
                            }
                        }
                    }
                    1 -> {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            placeholder = { Text("Name, username, or email") },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        )
                        Spacer(Modifier.height(8.dp))
                        LazyColumn(Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(results, key = { it.id }) { p ->
                                PersonRow(p) {
                                    when (stateOf(p)) {
                                        PersonState.Friend -> Text("Friends", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
                                        PersonState.Requested -> Text("Requested", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
                                        PersonState.Incoming -> Button(
                                            onClick = {
                                                val req = incoming.first { it.sender_id == p.id }
                                                act(req.id) {
                                                    Repo.respond(req.id, true)
                                                    load()
                                                    toast = "You are now friends with ${displayName(p)}"
                                                }
                                            },
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(containerColor = Blue),
                                        ) { Text("Accept", fontSize = 13.sp) }
                                        PersonState.None -> OutlinedButton(
                                            onClick = {
                                                act(p.id) {
                                                    Repo.sendRequest(p.id)
                                                    sentTo = sentTo + p.id
                                                    toast = "Friend request sent to ${displayName(p)}!"
                                                }
                                            },
                                            enabled = busy != p.id,
                                            shape = CircleShape,
                                        ) { Text("Add", fontSize = 13.sp) }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        if (incoming.isEmpty() && outgoing.isEmpty()) {
                            Text("No pending requests.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f), modifier = Modifier.padding(12.dp))
                        }
                        LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(incoming, key = { it.id }) { r ->
                                val p = profiles[r.sender_id] ?: ProfileRow(id = r.sender_id)
                                PersonRow(p, caption = "Wants to be friends", stacked = true) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(
                                            onClick = { act(r.id) { Repo.respond(r.id, false); load() } },
                                            enabled = busy != r.id,
                                            shape = CircleShape,
                                        ) { Text("Decline", fontSize = 13.sp) }
                                        Button(
                                            onClick = {
                                                act(r.id) {
                                                    Repo.respond(r.id, true)
                                                    load()
                                                    toast = "You are now friends with ${displayName(p)}"
                                                }
                                            },
                                            enabled = busy != r.id,
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(containerColor = Blue),
                                        ) { Text("Accept", fontSize = 13.sp) }
                                    }
                                }
                            }
                            items(outgoing, key = { "out-${it.id}" }) { r ->
                                val p = profiles[r.receiver_id] ?: ProfileRow(id = r.receiver_id)
                                PersonRow(p, caption = "Request sent") {
                                    OutlinedButton(
                                        onClick = { act(r.id) { Repo.deleteRequest(r.id); load() } },
                                        enabled = busy != r.id,
                                        shape = CircleShape,
                                    ) { Text("Cancel", fontSize = 13.sp) }
                                }
                            }
                        }
                    }
                }
            }

            toast?.let {
                Text(
                    it,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Blue,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp, start = 16.dp, end = 16.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Blue.copy(alpha = 0.10f))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun PersonRow(p: ProfileRow, caption: String? = null, stacked: Boolean = false, trailing: @Composable () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .padding(horizontal = 6.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(url = p.avatar_url, name = displayName(p), size = 40)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(displayName(p), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(caption ?: handleOf(p), fontSize = 12.sp, color = muted, maxLines = 1)
            }
            if (!stacked) trailing()
        }
        if (stacked) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                trailing()
            }
        }
    }
}

// --- Settings ---------------------------------------------------------------

@Composable
fun SettingsDialog(
    vm: AppViewModel,
    me: ProfileRow,
    dark: Boolean,
    onClose: () -> Unit,
    onOpenMessage: (conversationId: String, messageId: String) -> Unit = { _, _ -> },
) {
    GlassDialog(dark = dark, width = 400, onClose = onClose) { close ->
        SettingsPanel(vm = vm, me = me, dark = dark, close = close, onOpenMessage = onOpenMessage, inPage = false)
    }
}

/** Settings content. [inPage] fills the screen (the phone's You tab); otherwise it sits in the glass dialog. */
@Composable
fun SettingsPanel(
    vm: AppViewModel,
    me: ProfileRow,
    dark: Boolean,
    close: () -> Unit,
    onOpenMessage: (conversationId: String, messageId: String) -> Unit,
    inPage: Boolean,
    section: String = "all",
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Starred messages: the row only shows when at least one still exists.
    var starredCount by remember { mutableStateOf(0) }
    var showStarred by remember { mutableStateOf(false) }
    LaunchedEffect(me.id) {
        starredCount = runCatching { Repo.starredMessages().size }.getOrDefault(0)
    }
    // Inbox is for everyone. Reports and announcements show only for the moderator.
    var isMod by remember { mutableStateOf(false) }
    var openInbox by remember { mutableStateOf(false) }
    var openBubble by remember { mutableStateOf(false) }
    var openReports by remember { mutableStateOf(false) }
    var openBlocked by remember { mutableStateOf(false) }
    var openAnnounce by remember { mutableStateOf(false) }
    LaunchedEffect(me.id) {
        isMod = runCatching { Repo.isModerator() }.getOrDefault(false)
    }
    var name by remember { mutableStateOf(me.full_name.orEmpty()) }
    var bio by remember { mutableStateOf(me.bio.orEmpty()) }
    var pronouns by remember { mutableStateOf(me.pronouns.orEmpty()) }
    var usernameInput by remember { mutableStateOf(me.username.orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    var savedFlash by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var uploading by remember { mutableStateOf<String?>(null) }

    val changedAtMs = me.username_changed_at?.let { parseMs(it) } ?: 0L
    val cooldownLeft = if (changedAtMs > 0) changedAtMs + FIVE_DAYS_MS - System.currentTimeMillis() else 0L
    val cooldownText = when {
        cooldownLeft <= 0 -> null
        cooldownLeft >= 86_400_000L -> {
            val d = (cooldownLeft + 86_399_999L) / 86_400_000L
            "You can change your username again in $d day${if (d == 1L) "" else "s"}."
        }
        else -> {
            val h = (cooldownLeft + 3_599_999L) / 3_600_000L
            "You can change your username again in $h hour${if (h == 1L) "" else "s"}."
        }
    }

    suspend fun uploadPicked(uri: Uri, kind: String, column: String) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "image/jpeg"
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
        if (bytes == null) { message = "Could not read that image."; return }
        if (bytes.size > 4 * 1024 * 1024) { message = "Image must be smaller than 4 MB."; return }
        uploading = kind
        try {
            val url = Repo.uploadImage(me.id, kind, bytes, mime)
            Repo.updateProfile(me.id, buildJsonObject { put(column, url) })
            vm.updateMe(if (kind == "avatar") me.copy(avatar_url = url) else me.copy(banner_url = url))
        } catch (e: Exception) {
            message = e.message ?: "Upload failed"
        }
        uploading = null
    }

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { uploadPicked(uri, "avatar", "avatar_url") }
    }
    val bannerPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { uploadPicked(uri, "banner", "banner_url") }
    }

    // The page sits under the status bar, so its title starts below it.
    Column(if (inPage) Modifier.fillMaxSize().statusBarsPadding() else Modifier.fillMaxWidth()) {
        if (section == "all") ModalTitle("Settings", close) else SubpageTitle(subpageTitle(section), close)
        Column(
            Modifier
                .then(if (inPage) Modifier.fillMaxSize() else Modifier.heightIn(max = 600.dp))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = if (inPage) PHONE_NAV_INSET + 40.dp else 20.dp),
        ) {
            if (section == "notifications") {
                Box(Modifier.fillMaxWidth().padding(top = 72.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "Oops, we havent got any new features! Come back later.",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        fontSize = 15.sp,
                    )
                }
            }
            if (section == "all" || section == "account") {
            // Banner with the avatar overlapping its bottom edge.
            Box(Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(18.dp)).background(Brush2).clickable {
                bannerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) {
                if (!me.banner_url.isNullOrBlank()) {
                    coil.compose.AsyncImage(
                        model = me.banner_url,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (uploading == "banner") {
                    Text("Uploading...", color = Color.White, fontSize = 12.sp, modifier = Modifier.align(Alignment.Center))
                }
            }
            Box(Modifier.align(Alignment.CenterHorizontally).negativeTop(30.dp)) {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .clickable {
                            avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                ) {
                    Avatar(url = me.avatar_url, name = displayName(me), size = 76)
                }
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Blue),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Camera, contentDescription = "Change photo", tint = Color.White, modifier = Modifier.size(14.dp))
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = pronouns,
                onValueChange = { pronouns = it },
                label = { Text("Pronouns") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = bio,
                onValueChange = { bio = it.take(160) },
                label = { Text("Bio") },
                maxLines = 3,
                supportingText = { Text("${bio.length}/160") },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    scope.launch {
                        saving = true
                        try {
                            val trimmedName = name.trim()
                            Repo.updateProfile(me.id, buildJsonObject {
                                put("full_name", trimmedName)
                                put("bio", bio.trim().ifEmpty { null })
                                put("pronouns", pronouns.trim().ifEmpty { null })
                            })
                            vm.updateMe(me.copy(full_name = trimmedName, bio = bio.trim().ifEmpty { null }, pronouns = pronouns.trim().ifEmpty { null }))
                            savedFlash = true
                            delay(1500)
                            savedFlash = false
                        } catch (e: Exception) {
                            message = e.message ?: "Could not save"
                        }
                        saving = false
                    }
                },
                enabled = !saving,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Blue),
            ) { Text(if (savedFlash) "Saved" else if (saving) "Saving..." else "Save profile", fontWeight = FontWeight.Medium) }

            Spacer(Modifier.height(18.dp))
            OutlinedTextField(
                value = usernameInput,
                onValueChange = { usernameInput = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' }.take(20) },
                label = { Text("Username") },
                prefix = { Text("@") },
                singleLine = true,
                enabled = cooldownText == null,
                modifier = Modifier.fillMaxWidth(),
            )
            cooldownText?.let {
                Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), modifier = Modifier.padding(top = 4.dp))
            }
            if (cooldownText == null) {
                OutlinedButton(
                    onClick = {
                        val clean = usernameInput.trim().lowercase()
                        if (clean.isEmpty() || clean == (me.username ?: "")) return@OutlinedButton
                        scope.launch {
                            try {
                                Repo.setUsername(clean)
                                vm.updateMe(me.copy(username = clean, username_changed_at = OffsetDateTime.now().toString()))
                                message = "Username saved"
                            } catch (e: Exception) {
                                message = e.message ?: "Could not change username"
                            }
                        }
                    },
                    shape = CircleShape,
                    modifier = Modifier.padding(top = 8.dp).fillMaxWidth(),
                ) { Text("Save username") }
            }

            }

            if (section == "all" || section == "appearance") {
            Spacer(Modifier.height(18.dp))
            Text("Theme", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.05f))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf("light" to "Light", "dark" to "Dark", "auto" to "Auto").forEach { (id, label) ->
                    val selected = vm.themePref == id
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) BlueBrush else androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                            .clickable { vm.setTheme(id) }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        )
                    }
                }
            }

            }

            if (section == "all") {
            if (starredCount > 0) {
                Spacer(Modifier.height(18.dp))
                OutlinedButton(
                    onClick = { showStarred = true },
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Star, contentDescription = null, tint = Blue, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Starred messages", modifier = Modifier.weight(1f))
                    Text(
                        "$starredCount",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    )
                }
            }

            if (section == "all" || section == "appearance") {
                Spacer(Modifier.height(18.dp))
                Text("Chat bubbles", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { openBubble = true },
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Bubble style", modifier = Modifier.weight(1f))
                    Text(
                        bubbleStyleOf(me.bubble_style)?.label ?: "Default",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    )
                }
            }
            if (openBubble) {
                BubbleStyleDialog(
                    userId = me.id,
                    current = me.bubble_style,
                    dark = dark,
                    onSaved = { key -> vm.updateMe(me.copy(bubble_style = key)) },
                    onClose = { openBubble = false },
                )
            }
            Spacer(Modifier.height(18.dp))
            SettingsActionRow(Icons.Filled.Notifications, "Inbox", dark) { openInbox = true }
            Spacer(Modifier.height(8.dp))
            SettingsActionRow(Icons.Filled.Block, "Blocked users", dark) { openBlocked = true }
            if (isMod) {
                Spacer(Modifier.height(8.dp))
                SettingsActionRow(Icons.Filled.Flag, "Reports", dark) { openReports = true }
                Spacer(Modifier.height(8.dp))
                SettingsActionRow(Icons.Filled.Info, "Send announcement", dark) { openAnnounce = true }
            }

            Spacer(Modifier.height(18.dp))
            OutlinedButton(
                onClick = {
                    close()
                    vm.signOut()
                },
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.ExitToApp, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFFEF4444))
                Spacer(Modifier.width(8.dp))
                Text("Sign out", color = Color(0xFFEF4444))
            }
            }

            message?.let {
                Text(
                    it,
                    fontSize = 12.sp,
                    color = Blue,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }
    }

    if (openInbox) {
        InboxDialog(me = me, dark = dark, onClose = { openInbox = false })
    }
    if (openReports && isMod) {
        ReportsDialog(dark = dark, onClose = { openReports = false })
    }
    if (openBlocked) {
        BlockedUsersDialog(dark = dark, onClose = { openBlocked = false })
    }
    if (openAnnounce && isMod) {
        AnnouncementDialog(dark = dark, onClose = { openAnnounce = false })
    }

    if (showStarred) {
        StarredDialog(
            vm = vm,
            dark = dark,
            onClose = { showStarred = false },
            onOpen = onOpenMessage,
        )
    }
}

/** Starred messages, newest star first. Tapping one opens its chat at that message. */
@Composable
internal fun StarredDialog(
    vm: AppViewModel,
    dark: Boolean,
    onClose: () -> Unit,
    onOpen: (conversationId: String, messageId: String) -> Unit,
) {
    var items by remember { mutableStateOf<List<StarredMessage>?>(null) }
    LaunchedEffect(Unit) {
        items = runCatching { Repo.starredMessages() }.getOrDefault(emptyList())
    }
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)

    GlassDialog(dark = dark, width = 400, onClose = onClose) { close ->
        Column(Modifier.fillMaxWidth()) {
            ModalTitle("Starred messages", close)
            Column(
                Modifier
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
            ) {
                val list = items
                when {
                    list == null -> Text("Loading...", fontSize = 13.sp, color = muted, modifier = Modifier.padding(vertical = 16.dp))
                    list.isEmpty() -> Text("No starred messages.", fontSize = 13.sp, color = muted, modifier = Modifier.padding(vertical = 16.dp))
                    else -> list.forEach { m ->
                        val convName = vm.convs.firstOrNull { it.id == m.conversationId }
                            ?.let { displayName(it.other) } ?: "Conversation"
                        // The sender's avatar: me for my messages, the other person otherwise.
                        val sender: ProfileRow? = if (m.senderId == vm.me?.id) vm.me
                            else vm.convs.firstOrNull { it.id == m.conversationId }?.other
                        val senderName = if (m.senderId == vm.me?.id) "You" else convName
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.7f))
                                .clickable { onOpen(m.conversationId, m.id) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Avatar(url = sender?.avatar_url, name = senderName, size = 36)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    m.content,
                                    fontSize = 14.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                                    Text(
                                        senderName,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = muted,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    )
                                    Text(dividerText(parseMs(m.createdAt)), fontSize = 11.sp, color = muted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
