package com.jmrc.jatext

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.navigation.IosCallsNavIcon
import com.kyant.backdrop.navigation.IosChatsNavIcon
import com.kyant.backdrop.navigation.IosGroupsNavIcon
import com.kyant.backdrop.navigation.IosUpdatesNavIcon
import com.kyant.backdrop.navigation.LiquidBottomTab
import com.kyant.backdrop.navigation.LiquidBottomTabs
import com.kyant.backdrop.navigation.LocalLiquidBottomTabContentColor

/** Tab indexes for the phone's bottom bar, left to right. Chats is the default. */
object PhoneTab {
    const val Updates = 0
    const val Calls = 1
    const val Community = 2
    const val Chats = 3
    const val You = 4
}

/** Room the floating bar needs above the bottom edge (bar height plus its margins). */
val PHONE_NAV_INSET = 84.dp

private val NavWeights = listOf(0.94f, 0.86f, 1.46f, 0.94f, 0.80f)

/**
 * The floating Liquid Glass bar at the bottom of the phone: Updates, Calls, Community, Chats, You.
 * [backdrop] is the layer behind the bar that the glass refracts.
 */
@Composable
fun PhoneBottomNav(
    selected: Int,
    onSelect: (Int) -> Unit,
    backdrop: Backdrop,
    dark: Boolean,
    me: ProfileRow?,
    modifier: Modifier = Modifier,
) {
    val activeTint = if (dark) Color.White else Color(0xFF1C1C1E)
    val inactiveTint = if (dark) Color(0xFFE5E5EA).copy(alpha = 0.86f) else Color(0xFF2C2C2E).copy(alpha = 0.88f)
    LiquidBottomTabs(
        selectedTabIndex = { selected },
        onTabSelected = onSelect,
        backdrop = backdrop,
        tabsCount = 5,
        tabWeights = NavWeights,
        modifier = modifier.navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth(),
        isLightTheme = !dark,
        accentColor = activeTint,
        inactiveColor = inactiveTint,
    ) {
        LiquidBottomTab(weight = NavWeights[0], onClick = { onSelect(PhoneTab.Updates) }) {
            val tint = LocalLiquidBottomTabContentColor.current
            val sel = selected == PhoneTab.Updates
            IosUpdatesNavIcon(tint = tint, selected = sel, size = 23.dp)
            NavLabel("Updates", tint, sel)
        }
        LiquidBottomTab(weight = NavWeights[1], onClick = { onSelect(PhoneTab.Calls) }) {
            val tint = LocalLiquidBottomTabContentColor.current
            val sel = selected == PhoneTab.Calls
            IosCallsNavIcon(tint = tint, selected = sel, size = 22.dp)
            NavLabel("Calls", tint, sel)
        }
        LiquidBottomTab(weight = NavWeights[2], onClick = { onSelect(PhoneTab.Community) }) {
            val tint = LocalLiquidBottomTabContentColor.current
            val sel = selected == PhoneTab.Community
            IosGroupsNavIcon(tint = tint, selected = sel, size = 24.dp)
            NavLabel("Community", tint, sel)
        }
        LiquidBottomTab(weight = NavWeights[3], onClick = { onSelect(PhoneTab.Chats) }) {
            val tint = LocalLiquidBottomTabContentColor.current
            val sel = selected == PhoneTab.Chats
            IosChatsNavIcon(tint = tint, selected = sel, size = 24.dp)
            NavLabel("Chats", tint, sel)
        }
        LiquidBottomTab(weight = NavWeights[4], onClick = { onSelect(PhoneTab.You) }) {
            val tint = LocalLiquidBottomTabContentColor.current
            val sel = selected == PhoneTab.You
            val ring = when {
                sel -> tint
                dark -> Color.White.copy(alpha = 0.40f)
                else -> Color.Black.copy(alpha = 0.25f)
            }
            // My avatar in a ring. The unread dot shows here, since Settings lives under You.
            Box(
                Modifier
                    .size(25.dp)
                    .clip(CircleShape)
                    .border(if (sel) 1.7.dp else 1.25.dp, ring, CircleShape)
                    .padding(1.5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Avatar(url = me?.avatar_url, name = displayName(me), size = 22)
                InboxUnreadDot()
            }
            NavLabel("You", tint, sel)
        }
    }
}

@Composable
private fun NavLabel(text: String, tint: Color, selected: Boolean) {
    Text(
        text = text,
        color = tint,
        fontSize = 10.5.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
    )
}

/** Placeholder for the tabs that are not built yet. */
@Composable
fun WipPage(dark: Boolean) {
    Box(
        Modifier.fillMaxSize().background(canvasBrush(dark)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "Oops, this page is WIP! Check back later for new updates.",
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp),
        )
    }
}
