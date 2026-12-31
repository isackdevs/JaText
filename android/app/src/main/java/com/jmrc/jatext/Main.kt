package com.jmrc.jatext

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

@Composable
fun MainScreen(vm: AppViewModel, dark: Boolean) {
    val me = vm.me ?: return
    var showPeople by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    // Phone bottom bar: which tab shows, and the layer behind the glass bar.
    var phoneTab by remember { mutableStateOf(PhoneTab.Chats) }
    val tabBackdrop = rememberLayerBackdrop()

    LaunchedEffect(me.id) {
        vm.refreshRequestCount()
        InboxState.refresh()
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 720.dp
        val active = vm.convs.firstOrNull { it.id == vm.activeId }

        // Keep the last chat so it can slide out after the list is back.
        var lastChat by remember { mutableStateOf(active) }
        LaunchedEffect(active?.id) { if (active != null) lastChat = active }

        // Phone: system back returns from a chat to the list.
        BackHandler(enabled = !wide && active != null) { vm.activeId = null }
        // Phone: back from another tab returns to Chats first.
        BackHandler(enabled = !wide && active == null && phoneTab != PhoneTab.Chats) { phoneTab = PhoneTab.Chats }

        if (wide) {
            Row(Modifier.fillMaxSize()) {
                Sidebar(
                    vm = vm,
                    me = me,
                    dark = dark,
                    modifier = Modifier.width(340.dp).fillMaxHeight(),
                    onPeople = { showPeople = true },
                    onSettings = { showSettings = true },
                )
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    if (active != null) {
                        ChatScreen(
                            vm = vm,
                            me = me,
                            conv = active,
                            dark = dark,
                            showBack = false,
                            onBack = { vm.activeId = null },
                            onPeople = { showPeople = true },
                            jump = vm.jump?.takeIf { it.convId == active.id },
                            onJumpDone = { vm.jump = null },
                        )
                    } else {
                        EmptyChat()
                    }
                }
            }
        } else {
            // Phone tabs: Chats is the list, You is Settings in the page, the rest are placeholders.
            Box(Modifier.fillMaxSize().layerBackdrop(tabBackdrop)) {
                AnimatedContent(
                    targetState = phoneTab,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                    label = "phone tab",
                ) { tab ->
                    when (tab) {
                        PhoneTab.Chats -> Sidebar(
                            vm = vm,
                            me = me,
                            dark = dark,
                            modifier = Modifier.fillMaxSize(),
                            onPeople = { showPeople = true },
                            onSettings = { phoneTab = PhoneTab.You },
                            showProfileRow = false,
                            bottomInset = PHONE_NAV_INSET,
                        )
                        PhoneTab.You -> YouTab(
                            vm = vm,
                            me = me,
                            dark = dark,
                            onOpenMessage = { convId, messageId ->
                                phoneTab = PhoneTab.Chats
                                vm.activeId = convId
                                vm.jump = JumpTo(convId, messageId)
                            },
                        )
                        else -> WipPage(dark = dark)
                    }
                }
            }
            // The bar hides while a chat is open, so the chat's own composer is never covered.
            AnimatedVisibility(
                visible = active == null,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
                exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 2 },
            ) {
                PhoneBottomNav(
                    selected = phoneTab,
                    onSelect = { phoneTab = it },
                    backdrop = tabBackdrop,
                    dark = dark,
                    me = me,
                )
            }
            // Phone: the chat slides in from the right over the list and slides back out.
            AnimatedVisibility(
                visible = active != null,
                modifier = Modifier.fillMaxSize(),
                enter = slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200)),
                exit = slideOutHorizontally(tween(260, easing = FastOutLinearInEasing)) { it } + fadeOut(tween(260)),
            ) {
                val chat = active ?: lastChat
                if (chat != null) {
                    Box(Modifier.fillMaxSize().background(canvasBrush(dark))) {
                        ChatScreen(
                            vm = vm,
                            me = me,
                            conv = chat,
                            dark = dark,
                            showBack = true,
                            onBack = { vm.activeId = null },
                            onPeople = { showPeople = true },
                            jump = vm.jump?.takeIf { it.convId == chat.id },
                            onJumpDone = { vm.jump = null },
                        )
                    }
                }
            }
        }
    }

    if (showPeople) {
        PeopleDialog(vm = vm, me = me, dark = dark, onClose = { showPeople = false })
    }
    if (showSettings) {
        SettingsDialog(
            vm = vm,
            me = me,
            dark = dark,
            onClose = { showSettings = false },
            onOpenMessage = { convId, messageId ->
                showSettings = false
                vm.activeId = convId
                vm.jump = JumpTo(convId, messageId)
            },
        )
    }
}

@Composable
fun Sidebar(
    vm: AppViewModel,
    me: ProfileRow,
    dark: Boolean,
    modifier: Modifier,
    onPeople: () -> Unit,
    onSettings: () -> Unit,
    showProfileRow: Boolean = true,
    bottomInset: Dp = 0.dp,
) {
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase()
    val list = vm.convs.filter {
        q.isEmpty() ||
            displayName(it.other).lowercase().contains(q) ||
            (it.other.username ?: "").lowercase().contains(q)
    }
    val panel = if (dark) Color(0xFF101216).copy(alpha = 0.75f) else Color.White.copy(alpha = 0.65f)
    val field = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f)
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    // The gesture bar height, so the last row clears it when the floating bar is shown.
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(modifier.background(panel).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(CircleShape)
                    .background(field)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, contentDescription = null, tint = muted, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text("Search", fontSize = 14.sp, color = muted)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(Blue),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(field)
                    .clickable(onClick = onPeople),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = "People",
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    modifier = Modifier.size(17.dp),
                )
                if (vm.requestCount > 0) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .clip(CircleShape)
                            .background(Color(0xFFEF4444))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    ) {
                        Text("${vm.requestCount}", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = 10.dp,
                top = 8.dp,
                end = 10.dp,
                bottom = if (bottomInset > 0.dp) 8.dp + bottomInset + navBottom else 8.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(list, key = { it.id }) { conv ->
                ConversationRow(
                    conv = conv,
                    selected = conv.id == vm.activeId,
                    onClick = { vm.activeId = conv.id },
                )
            }
            if (q.isNotEmpty() && list.isEmpty()) {
                item {
                    Text(
                        "No chats match \u201C${query.trim()}\u201D. Use the pencil button above to find people.",
                        fontSize = 13.sp,
                        color = muted,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 24.dp),
                    )
                }
            }
        }

        if (showProfileRow) Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onSettings)
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(url = me.avatar_url, name = displayName(me), size = 30)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(displayName(me), fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    Text(handleOf(me), fontSize = 11.sp, color = muted, maxLines = 1)
                }
            }
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onSettings),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = muted, modifier = Modifier.size(16.dp))
                InboxUnreadDot()
            }
        }
    }
}

@Composable
fun ConversationRow(conv: ConvUi, selected: Boolean, onClick: () -> Unit) {
    val name = displayName(conv.other)
    val textColor = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
    val subColor = if (selected) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) Blue else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PresenceAvatar(url = conv.other.avatar_url, name = name, size = 40, userId = conv.other.id)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = textColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            val draft = Drafts.get(conv.id)
            if (draft.isNotBlank()) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = Color(0xFFFF453A), fontWeight = FontWeight.SemiBold)) { append("Draft: ") }
                        append(draft)
                    },
                    color = subColor,
                    fontSize = 13.sp,
                    maxLines = 1,
                )
            } else {
                Text(
                    conv.last?.content ?: "No messages yet",
                    color = subColor,
                    fontSize = 13.sp,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            conv.last?.let { sidebarStamp(parseMs(it.created_at)) } ?: "",
            color = subColor,
            fontSize = 11.sp,
        )
    }
}

@Composable
fun EmptyChat() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(BlueBrush),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Chat, contentDescription = null, tint = Color.White)
            }
            Spacer(Modifier.height(16.dp))
            Text("Your conversations", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f))
            Spacer(Modifier.height(4.dp))
            Text(
                "Pick a chat on the left, or open People to add friends.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f),
            )
        }
    }
}
