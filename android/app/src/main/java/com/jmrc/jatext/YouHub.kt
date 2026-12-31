package com.jmrc.jatext

// Ported from imzachie/JaText (ui/screens/SettingsAndThemeDrawer.kt, YouHubRootScreen and its rows).
// Linked devices, Privacy, Socials, Legal and Owner Settings are removed; Account, Appearance and
// Notifications, then Inbox, Starred (only when there are starred messages) and Blocked users,
// then Owner Only (moderators) follow.

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun YouHubRootScreen(
    me: JaUser,
    palette: JaTextPalette,
    pageCanvasSolidColor: Color,
    embeddedInBottomBar: Boolean,
    systemNavBottomPadding: androidx.compose.ui.unit.Dp,
    isSearching: Boolean,
    searchQuery: String,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    hasStarred: Boolean,
    isMod: Boolean,
    onOpenCustomStatusDialog: () -> Unit,
    onSelectSubpage: (String) -> Unit,
    onSignOut: () -> Unit,
    onCloseModal: (() -> Unit)? = null,
) {
    val rootScroll = rememberScrollState()
    val searchFocusRequester = remember { FocusRequester() }
    LaunchedEffect(isSearching) {
        if (isSearching) {
            delay(80)
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    val cleanAvatarColorId = remember(me.avatarColor) {
        JaTextThemeManager.stripProfileMetaFromColorId(me.avatarColor)
    }
    val avatarColorSpec = remember(cleanAvatarColorId) {
        JaTextThemeManager.avatarColorSpec(cleanAvatarColorId)
    }
    val avatarTopOutlineColor = avatarColorSpec.ringColor

    val resolvedBannerUrl = remember(me.bannerUrl) {
        me.bannerUrl?.takeIf { it.isNotBlank() }?.let { TursoApiClient.resolveAbsoluteMediaUrl(it) }
    }

    val cardBgColor = when {
        palette.rootGradientBrush != null ->
            if (palette.isDark) palette.surface.copy(alpha = 0.84f) else Color.White.copy(alpha = 0.90f)
        palette.isDark -> palette.surface
        else -> Color.White
    }
    val cardBorderColor = if (palette.isDark) {
        palette.border.copy(alpha = 0.68f)
    } else {
        palette.border.copy(alpha = 0.42f)
    }
    val floatingPillBg = if (palette.isDark) {
        palette.surface.copy(alpha = 0.88f)
    } else {
        Color.White.copy(alpha = 0.92f)
    }

    val statusTopInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bannerHeight = statusTopInset + 132.dp
    val avatarSize = 108.dp
    val avatarHalf = 54.dp

    val accountEntry = YouSettingsMenuEntry(
        id = "profile",
        label = "Account",
        subtitleHint = "Profile, avatar, banner, bio & blocked users",
        keywords = "account profile avatar banner username display name pronouns bio sign out logout",
        icon = { tint -> SettingsAccountKeySvgIcon(tint = tint, modifier = Modifier.size(22.dp)) },
    )
    val appearanceEntry = YouSettingsMenuEntry(
        id = "appearance",
        label = "Appearance",
        subtitleHint = "Light, dark or automatic theme",
        keywords = "appearance chats theme dark light auto",
        icon = { tint -> SettingsChatsBubbleSvgIcon(tint = tint, modifier = Modifier.size(22.dp)) },
    )
    val notificationsEntry = YouSettingsMenuEntry(
        id = "audio",
        label = "Notifications",
        subtitleHint = "Alerts on or off",
        keywords = "notifications alerts push sound vibration",
        icon = { tint -> SettingsNotificationsBadgeSvgIcon(tint = tint, modifier = Modifier.size(22.dp)) },
    )
    val mainCardEntries = remember { listOf(accountEntry, appearanceEntry, notificationsEntry) }
    val activityEntries = remember(hasStarred) {
        buildList {
            add(
                YouSettingsMenuEntry(
                    id = "inbox",
                    label = "Inbox",
                    subtitleHint = "Reports, announcements & requests",
                    keywords = "inbox notifications requests",
                    icon = { tint -> Icon(Icons.Filled.Inbox, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp)) },
                ),
            )
            if (hasStarred) {
                add(
                    YouSettingsMenuEntry(
                        id = "starred",
                        label = "Starred messages",
                        subtitleHint = "Messages you starred",
                        keywords = "starred messages stars",
                        icon = { tint -> Icon(Icons.Filled.Star, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp)) },
                    ),
                )
            }
            add(
                YouSettingsMenuEntry(
                    id = "blocked",
                    label = "Blocked users",
                    subtitleHint = "People you blocked",
                    keywords = "blocked users block",
                    icon = { tint -> Icon(Icons.Filled.Block, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp)) },
                ),
            )
        }
    }
    val ownerEntries = remember {
        listOf(
            YouSettingsMenuEntry(
                id = "reports",
                label = "Reports",
                subtitleHint = "Review user reports",
                keywords = "reports moderation",
                labelColor = Color(0xFFEF4444),
                icon = { tint -> Icon(Icons.Filled.Flag, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp)) },
            ),
            YouSettingsMenuEntry(
                id = "announce",
                label = "Send announcement",
                subtitleHint = "Message every user",
                keywords = "announcement broadcast send",
                labelColor = Color(0xFFEF4444),
                icon = { tint -> Icon(Icons.Filled.Info, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp)) },
            ),
        )
    }

    val trimmedQuery = searchQuery.trim()
    val filteredEntries = remember(trimmedQuery, activityEntries, ownerEntries, isMod) {
        if (trimmedQuery.isBlank()) {
            emptyList()
        } else {
            val q = trimmedQuery.lowercase(Locale.ROOT)
            val allEntries = buildList {
                addAll(mainCardEntries)
                addAll(activityEntries)
                if (isMod) addAll(ownerEntries)
            }
            allEntries.filter { entry ->
                entry.label.lowercase(Locale.ROOT).contains(q) ||
                    entry.subtitleHint.lowercase(Locale.ROOT).contains(q) ||
                    entry.keywords.contains(q)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rootScroll),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        /* ---------- 1. Hero Banner + Top-Only Avatar Colour Outline + Search & QR Shortcuts ---------- */
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(bannerHeight + avatarHalf),
        ) {
            // Banner preview across the top
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(bannerHeight)
                    .background(
                        Brush.linearGradient(
                            colors = if (palette.isDark) {
                                listOf(
                                    avatarTopOutlineColor.copy(alpha = 0.24f),
                                    palette.bgTertiary,
                                )
                            } else {
                                listOf(
                                    Color(0xFFECEEF4),
                                    avatarTopOutlineColor.copy(alpha = 0.14f),
                                )
                            }
                        )
                    )
                    .clickable { onSelectSubpage("profile") },
            ) {
                if (resolvedBannerUrl.isNullOrBlank()) {
                    // Subtle ambient decorative pattern when user has not uploaded a custom banner yet
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        if (size.width <= 0f || size.height <= 0f) return@Canvas
                        val patternTint = if (palette.isDark) {
                            Color.White.copy(alpha = 0.055f)
                        } else {
                            Color.Black.copy(alpha = 0.045f)
                        }
                        val stroke = Stroke(width = 1.4.dp.toPx())
                        drawCircle(
                            color = patternTint,
                            radius = size.minDimension * 0.42f,
                            center = Offset(size.width * 0.18f, size.height * 0.35f),
                            style = stroke,
                        )
                        drawCircle(
                            color = patternTint,
                            radius = size.minDimension * 0.52f,
                            center = Offset(size.width * 0.84f, size.height * 0.28f),
                            style = stroke,
                        )
                        drawCircle(
                            color = patternTint,
                            radius = size.minDimension * 0.30f,
                            center = Offset(size.width * 0.52f, size.height * 0.18f),
                            style = stroke,
                        )
                    }
                } else {
                    AsyncImage(
                        model = resolvedBannerUrl,
                        contentDescription = "Profile banner",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            // Centered circular avatar overlapping banner bottom edge
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .size(avatarSize + 6.dp)
                    .clip(CircleShape)
                    .background(pageCanvasSolidColor)
                    .jaBouncyClick { onSelectSubpage("profile") },
                contentAlignment = Alignment.Center,
            ) {
                JaAvatar(
                    avatarUrl = me.avatarUrl,
                    displayName = me.displayName.ifBlank { me.username },
                    avatarColor = me.avatarColor,
                    size = avatarSize,
                    ringWidth = 0.dp,
                )
            }

            // Avatar colour outline ONLY AT TOP + horizontal banner split stroke (1:1 Settings Roadmap.png)
            Canvas(modifier = Modifier.matchParentSize()) {
                if (size.width <= 0f || size.height <= 0f) return@Canvas
                val splitY = bannerHeight.toPx()
                val cx = size.width / 2f
                val arcRadius = (avatarSize.toPx() / 2f) + 2.2.dp.toPx()
                val sw = 2.6.dp.toPx()

                val topOutlinePath = Path().apply {
                    moveTo(0f, splitY)
                    lineTo((cx - arcRadius).coerceAtLeast(0f), splitY)
                    arcTo(
                        rect = Rect(
                            left = cx - arcRadius,
                            top = splitY - arcRadius,
                            right = cx + arcRadius,
                            bottom = splitY + arcRadius,
                        ),
                        startAngleDegrees = 180f,
                        sweepAngleDegrees = 180f,
                        forceMoveTo = false,
                    )
                    lineTo(size.width, splitY)
                }
                drawPath(
                    path = topOutlinePath,
                    color = avatarTopOutlineColor,
                    style = Stroke(width = sw, cap = StrokeCap.Round),
                )
            }

            // Floating custom status thought-bubble on top of the account when set
            var statusBubbleExpanded by remember(me.customStatus) { mutableStateOf(false) }
            val myStatusText = me.customStatus.orEmpty().trim()
            val isLongMyStatus = myStatusText.length > 30 || myStatusText.contains('\n')
            androidx.compose.animation.AnimatedVisibility(
                visible = myStatusText.isNotEmpty(),
                enter = scaleIn(
                    animationSpec = spring(
                        dampingRatio = 0.68f,
                        stiffness = Spring.StiffnessMediumLow,
                    )
                ) + fadeIn(tween(180)),
                exit = scaleOut(tween(140)) + fadeOut(tween(120)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = avatarSize - 12.dp, start = if (statusBubbleExpanded) 18.dp else 64.dp, end = 14.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier.jaBouncyClick {
                        if (isLongMyStatus) {
                            statusBubbleExpanded = !statusBubbleExpanded
                        } else {
                            onOpenCustomStatusDialog()
                        }
                    },
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(min = 48.dp, max = if (statusBubbleExpanded) 276.dp else 196.dp)
                            .shadow(6.dp, RoundedCornerShape(16.dp))
                            .clip(RoundedCornerShape(16.dp))
                            .background(cardBgColor)
                            .border(1.dp, cardBorderColor, RoundedCornerShape(16.dp))
                            .animateContentSize()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = myStatusText,
                                color = palette.textPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = if (statusBubbleExpanded) 10 else 1,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 15.5.sp,
                            )
                            if (statusBubbleExpanded) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    Text(
                                        text = "Edit status",
                                        color = palette.accent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { onOpenCustomStatusDialog() }
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.padding(start = 10.dp, top = 2.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.5.dp)
                                .shadow(2.dp, CircleShape)
                                .clip(CircleShape)
                                .background(cardBgColor)
                                .border(0.8.dp, cardBorderColor, CircleShape)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .padding(start = 5.dp, top = 1.5.dp)
                            .size(4.5.dp)
                            .clip(CircleShape)
                            .background(cardBgColor)
                            .border(0.8.dp, cardBorderColor, CircleShape)
                    )
                }
            }

            // Top-left Search settings & Top-right Scan QR Code circular buttons
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .shadow(4.dp, CircleShape)
                        .clip(CircleShape)
                        .background(floatingPillBg)
                        .border(1.dp, cardBorderColor, CircleShape)
                        .jaBouncyClick { onToggleSearch() },
                    contentAlignment = Alignment.Center,
                ) {
                    SettingsSearchSvgIcon(
                        tint = palette.textPrimary,
                        modifier = Modifier.size(18.5.dp),
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onCloseModal != null) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .shadow(4.dp, CircleShape)
                                .clip(CircleShape)
                                .background(floatingPillBg)
                                .border(1.dp, cardBorderColor, CircleShape)
                                .jaBouncyClick { onCloseModal() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        /* ---------- 2. Display Name + Green (+) Custom Status Button ---------- */
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .jaBouncyClick { onOpenCustomStatusDialog() }
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = me.displayName.ifBlank { me.username },
                color = palette.textPrimary,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = SfProDisplayFontFamily,
                letterSpacing = (-0.3).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(6.dp))
            SettingsAddStatusPlusIcon(
                modifier = Modifier.size(20.dp),
                tint = Color(0xFF25D366),
            )
        }

        /* ---------- 3. Animated Live Settings Search Bar ---------- */
        AnimatedVisibility(
            visible = isSearching,
            enter = expandVertically(tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(190, easing = FastOutSlowInEasing)) + fadeOut(tween(140)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(cardBgColor)
                    .border(1.dp, cardBorderColor, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SettingsSearchSvgIcon(
                    tint = palette.textSecondary,
                    modifier = Modifier.size(17.dp),
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search settings...",
                            color = palette.textTertiary,
                            fontSize = 15.sp,
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        cursorBrush = SolidColor(if (palette.isDark) Color.White else Color(0xFF111318)),
                        textStyle = TextStyle(
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontFamily = SfProTextFontFamily,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFocusRequester),
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = palette.textSecondary,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { onSearchQueryChange("") },
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        /* ---------- 4. "Settings" Header + 1:1 Grouped Cards ---------- */
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = "Settings",
                color = palette.textSecondary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 6.dp, bottom = 7.dp),
            )

            if (trimmedQuery.isNotBlank()) {
                YouSettingsCard(
                    cardBgColor = cardBgColor,
                    cardBorderColor = cardBorderColor,
                ) {
                    if (filteredEntries.isEmpty()) {
                        Text(
                            text = "No matching settings found.",
                            color = palette.textSecondary,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp),
                        )
                    } else {
                        filteredEntries.forEachIndexed { idx, entry ->
                            YouSettingsRowItem(
                                entry = entry,
                                palette = palette,
                                showSubtitle = true,
                                trailingBadge = null,
                                onClick = { onSelectSubpage(entry.id) },
                            )
                            if (idx < filteredEntries.lastIndex) {
                                YouSettingsInsetDivider(palette = palette)
                            }
                        }
                    }
                }
            } else {
                // Account, Appearance, Notifications
                YouSettingsCard(
                    cardBgColor = cardBgColor,
                    cardBorderColor = cardBorderColor,
                ) {
                    mainCardEntries.forEachIndexed { idx, entry ->
                        YouSettingsRowItem(
                            entry = entry,
                            palette = palette,
                            showSubtitle = false,
                            trailingBadge = null,
                            onClick = { onSelectSubpage(entry.id) },
                        )
                        if (idx < mainCardEntries.lastIndex) {
                            YouSettingsInsetDivider(palette = palette)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                YouSettingsCard(
                    cardBgColor = cardBgColor,
                    cardBorderColor = cardBorderColor,
                ) {
                    activityEntries.forEachIndexed { idx, entry ->
                        YouSettingsRowItem(
                            entry = entry,
                            palette = palette,
                            showSubtitle = false,
                            trailingBadge = null,
                            onClick = { onSelectSubpage(entry.id) },
                        )
                        if (idx < activityEntries.lastIndex) {
                            YouSettingsInsetDivider(palette = palette)
                        }
                    }
                }

                if (isMod) {
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = "Owner Only",
                        color = Color(0xFFEF4444),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
                    )
                    YouSettingsCard(
                        cardBgColor = cardBgColor,
                        cardBorderColor = Color(0xFFEF4444).copy(alpha = if (palette.isDark) 0.42f else 0.30f),
                    ) {
                        ownerEntries.forEachIndexed { idx, entry ->
                            YouSettingsRowItem(
                                entry = entry,
                                palette = palette,
                                showSubtitle = false,
                                trailingBadge = null,
                                onClick = { onSelectSubpage(entry.id) },
                            )
                            if (idx < ownerEntries.lastIndex) {
                                YouSettingsInsetDivider(palette = palette)
                            }
                        }
                    }
                }

                // Sign out sits last: below Owner Only for moderators, below Blocked users otherwise.
                Spacer(Modifier.height(14.dp))
                YouSettingsCard(
                    cardBgColor = cardBgColor,
                    cardBorderColor = cardBorderColor,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSignOut() }
                            .padding(horizontal = 16.dp, vertical = 14.5.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Sign out",
                            color = Color(0xFFEF4444),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }

        Spacer(
            Modifier.height(
                if (embeddedInBottomBar) systemNavBottomPadding + 132.dp
                else 40.dp
            )
        )
    }
}

@Composable
private fun YouSettingsCard(
    cardBgColor: Color,
    cardBorderColor: Color,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cardBgColor)
            .border(0.8.dp, cardBorderColor, shape),
    ) {
        content()
    }
}

@Composable
private fun YouSettingsRowItem(
    entry: YouSettingsMenuEntry,
    palette: JaTextPalette,
    showSubtitle: Boolean,
    trailingBadge: String?,
    onClick: () -> Unit,
) {
    val resolvedRowColor = entry.labelColor ?: palette.textPrimary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(26.dp),
            contentAlignment = Alignment.Center,
        ) {
            entry.icon(resolvedRowColor)
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.label,
                color = resolvedRowColor,
                fontSize = 16.sp,
                fontWeight = if (entry.labelColor != null) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showSubtitle) {
                Text(
                    text = entry.subtitleHint,
                    color = palette.textSecondary,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!trailingBadge.isNullOrBlank()) {
            Text(
                text = trailingBadge,
                color = palette.textSecondary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(end = 6.dp),
            )
        }
        SettingsChevronRightSvgIcon(
            tint = palette.textTertiary,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun YouSettingsInsetDivider(palette: JaTextPalette) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 56.dp)
            .height(0.65.dp)
            .background(
                if (palette.isDark) palette.border.copy(alpha = 0.55f)
                else palette.border.copy(alpha = 0.48f)
            )
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CustomStatusBubbleEditDialog(
    me: JaUser,
    palette: JaTextPalette,
    onDismiss: () -> Unit,
    onSaveStatus: (String) -> Unit,
) {
    var draft by remember(me.customStatus) { mutableStateOf(me.customStatus.orEmpty()) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { focusRequester.requestFocus() }
    }

    val cardBg = if (palette.isDark) palette.surfaceElevated else Color.White
    val presets = remember {
        listOf("Available", "Busy", "Studying", "At work", "In a call", "Gaming")
    }

    Dialog(onDismissRequest = onDismiss) {
        NoDimDialogWindow()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(cardBg)
                .border(1.dp, palette.border, RoundedCornerShape(24.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Custom status",
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = SfProDisplayFontFamily,
                )
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close",
                    tint = palette.textSecondary,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable { onDismiss() },
                )
            }

            Text(
                text = "Appears as a status bubble above your avatar.",
                color = palette.textSecondary,
                fontSize = 13.sp,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (palette.isDark) palette.bgSecondary else palette.bgSecondary)
                    .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (draft.isEmpty()) {
                    Text(
                        text = "What's on your mind?",
                        color = palette.textTertiary,
                        fontSize = 15.sp,
                    )
                }
                BasicTextField(
                    value = draft,
                    onValueChange = { if (it.length <= 200) draft = it },
                    singleLine = false,
                    maxLines = 4,
                    cursorBrush = SolidColor(if (palette.isDark) Color.White else Color(0xFF111318)),
                    textStyle = TextStyle(
                        color = palette.textPrimary,
                        fontSize = 15.sp,
                        fontFamily = SfProTextFontFamily,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    text = "${draft.length}/200",
                    color = palette.textTertiary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.forEach { preset ->
                    val active = draft.trim().equals(preset, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (active) palette.accent.copy(alpha = 0.18f)
                                else palette.bgSecondary
                            )
                            .border(
                                1.dp,
                                if (active) palette.accent else palette.border,
                                RoundedCornerShape(999.dp),
                            )
                            .clickable { draft = preset }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = preset,
                            color = if (active) palette.accent else palette.textSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!me.customStatus.isNullOrBlank() || draft.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.danger.copy(alpha = 0.12f))
                            .clickable { onSaveStatus("") }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Clear",
                            color = palette.danger,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF25D366))
                        .jaBouncyClick { onSaveStatus(draft.trim()) }
                        .padding(horizontal = 20.dp, vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Save",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
