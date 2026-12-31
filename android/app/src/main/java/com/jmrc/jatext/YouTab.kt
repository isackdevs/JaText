package com.jmrc.jatext

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The phone's You tab: the ported You screen (YouHub.kt) at the top level. Account, Appearance
 * and Notifications each open their own page; Inbox, Starred, Blocked, Reports and Send
 * announcement open their dialogs; Sign out ends the session.
 */
@Composable
fun YouTab(
    vm: AppViewModel,
    me: ProfileRow,
    dark: Boolean,
    onOpenMessage: (conversationId: String, messageId: String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    // The page that is open: null for the You screen itself.
    var subpage by remember { mutableStateOf<String?>(null) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var showStatus by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var starredCount by remember { mutableIntStateOf(0) }
    var starredRefresh by remember { mutableIntStateOf(0) }
    var isMod by remember { mutableStateOf(false) }

    // Keyed on the account only, and a failed read keeps the last known value. A dialog opening
    // therefore never hides the Owner Only or Starred rows even for a moment.
    LaunchedEffect(me.id) {
        isMod = runCatching { Repo.isModerator() }.getOrElse { isMod }
    }
    // Re-read the starred count when a dialog closes, so an unstarred message drops the row.
    LaunchedEffect(me.id, starredRefresh) {
        starredCount = runCatching { Repo.starredMessages().size }.getOrElse { starredCount }
    }

    val closeDialog: () -> Unit = {
        dialog = null
        starredRefresh++
    }

    BackHandler(enabled = subpage != null) { subpage = null }

    val canvas = if (dark) Color(0xFF101216) else Color.White
    val palette = remember(dark) { youPalette(dark) }
    val user = JaUser(
        id = me.id,
        email = me.email,
        username = me.username.orEmpty(),
        displayName = me.full_name.orEmpty(),
        avatarUrl = me.avatar_url,
        bannerUrl = me.banner_url,
        avatarColor = null,
        customStatus = me.custom_status,
        isOwner = isMod,
    )

    Box(Modifier.fillMaxSize().background(canvas)) {
        AnimatedContent(
            targetState = subpage,
            transitionSpec = {
                val forward = targetState != null
                (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { if (forward) it else -it / 4 } +
                    fadeIn(tween(220))).togetherWith(
                    slideOutHorizontally(tween(260, easing = FastOutLinearInEasing)) { if (forward) -it / 4 else it } +
                        fadeOut(tween(200)),
                )
            },
            label = "you subpage",
        ) { sub ->
            if (sub == null) {
                YouHubRootScreen(
                    me = user,
                    palette = palette,
                    pageCanvasSolidColor = canvas,
                    embeddedInBottomBar = true,
                    systemNavBottomPadding = PHONE_NAV_INSET,
                    isSearching = searching,
                    searchQuery = query,
                    onToggleSearch = {
                        searching = !searching
                        if (!searching) query = ""
                    },
                    onSearchQueryChange = { query = it },
                    hasStarred = starredCount > 0,
                    isMod = isMod,
                    onOpenCustomStatusDialog = { showStatus = true },
                    onSelectSubpage = { id ->
                        when (id) {
                            "inbox", "starred", "blocked", "reports", "announce" -> dialog = id
                            else -> subpage = id
                        }
                    },
                    onSignOut = { vm.signOut() },
                )
            } else {
                SettingsPanel(
                    vm = vm,
                    me = me,
                    dark = dark,
                    close = { subpage = null },
                    onOpenMessage = onOpenMessage,
                    inPage = true,
                    section = when (sub) {
                        "profile" -> "account"
                        "appearance" -> "appearance"
                        else -> "notifications"
                    },
                )
            }
        }
    }

    when (dialog) {
        "inbox" -> InboxDialog(me = me, dark = dark, onClose = closeDialog)
        "starred" -> StarredDialog(vm = vm, dark = dark, onClose = closeDialog, onOpen = onOpenMessage)
        "blocked" -> BlockedUsersDialog(dark = dark, onClose = closeDialog)
        "reports" -> ReportsDialog(dark = dark, onClose = closeDialog)
        "announce" -> AnnouncementDialog(dark = dark, onClose = closeDialog)
    }

    if (showStatus) {
        CustomStatusBubbleEditDialog(
            me = user,
            palette = palette,
            onDismiss = { showStatus = false },
            onSaveStatus = { text ->
                showStatus = false
                scope.launch { saveCustomStatus(vm, me, text) }
            },
        )
    }
}

/** Saves the custom status (60 characters at most). Empty text clears it. */
private suspend fun saveCustomStatus(vm: AppViewModel, me: ProfileRow, text: String) {
    val clean = text.trim().take(60).ifEmpty { null }
    runCatching {
        Repo.updateProfile(me.id, buildJsonObject { put("custom_status", clean) })
        vm.updateMe(me.copy(custom_status = clean))
    }
}

/** Colours for the You screen in light or dark mode. */
private fun youPalette(dark: Boolean) = JaTextPalette(
    isDark = dark,
    accent = Blue,
    bgSecondary = if (dark) Color(0xFF101216) else Color(0xFFF2F2F7),
    bgTertiary = if (dark) Color(0xFF1C1C1E) else Color(0xFFE5E5EA),
    border = if (dark) Color(0xFF38383A) else Color(0xFFD1D1D6),
    danger = Color(0xFFEF4444),
    surface = if (dark) Color(0xFF1C1C1E) else Color.White,
    surfaceElevated = if (dark) Color(0xFF2C2C2E) else Color.White,
    textPrimary = if (dark) Color.White else Color(0xFF1C1C1E),
    textSecondary = if (dark) Color(0xFF8E8E93) else Color(0xFF6C6C70),
    textTertiary = if (dark) Color(0xFF636366) else Color(0xFFAEAEB2),
    rootGradientBrush = null,
)
