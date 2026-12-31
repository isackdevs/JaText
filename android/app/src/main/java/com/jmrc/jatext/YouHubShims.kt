package com.jmrc.jatext

import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp

// Small types the ported You screen (YouHub.kt) reads. They map JaText's own data onto the
// shapes that screen was written against, so YouHub.kt itself stays a straight copy.

/** The account fields the You screen reads. Built from [ProfileRow] in YouTab. */
data class JaUser(
    val id: String,
    val email: String?,
    val username: String,
    val displayName: String,
    val avatarUrl: String?,
    val bannerUrl: String?,
    val avatarColor: String?,
    val customStatus: String?,
    val isOwner: Boolean,
)

/** Colours for the You screen, picked for light or dark mode in YouTab. */
class JaTextPalette(
    val isDark: Boolean,
    val accent: Color,
    val bgSecondary: Color,
    val bgTertiary: Color,
    val border: Color,
    val danger: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val rootGradientBrush: Brush?,
)

class AvatarColorSpec(val ringColor: Color)

/** JaText avatars have no colour theme, so the banner outline uses the accent. */
object JaTextThemeManager {
    fun stripProfileMetaFromColorId(id: String?): String? = id

    fun avatarColorSpec(id: String?): AvatarColorSpec = AvatarColorSpec(Blue)
}

/** Our media URLs are already absolute. */
object TursoApiClient {
    fun resolveAbsoluteMediaUrl(url: String): String = url
}

/** One row of the You screen. [icon] draws in the row's tint. */
data class YouSettingsMenuEntry(
    val id: String,
    val label: String,
    val subtitleHint: String,
    val keywords: String,
    val labelColor: Color? = null,
    val icon: @Composable (Color) -> Unit,
)

/** The avatar used on the You screen, drawn with JaText's own avatar. */
@Composable
fun JaAvatar(avatarUrl: String?, displayName: String, avatarColor: String?, size: Dp, ringWidth: Dp) {
    Avatar(url = avatarUrl, name = displayName, size = size.value.toInt())
}

/** Tap target for the You screen's round buttons. */
fun Modifier.jaBouncyClick(onClick: () -> Unit): Modifier = this.clickable(onClick = onClick)

/** The app uses the system font, so the SF families map to the default. */
val SfProDisplayFontFamily: FontFamily = FontFamily.Default
val SfProTextFontFamily: FontFamily = FontFamily.Default
