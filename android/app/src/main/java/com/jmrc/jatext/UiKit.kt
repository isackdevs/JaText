package com.jmrc.jatext

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

// Palette copied from the web app: canvas slate-100 to zinc-100, iMessage blue.
val Blue = Color(0xFF007AFF)
val BlueTop = Color(0xFF1A88FF)
val Ink = Color(0xFF1D1D1F)
val BlueBrush = Brush.verticalGradient(listOf(BlueTop, Blue))
val DarkSurface = Color(0xFF16181D)

@Composable
fun JaTextTheme(dark: Boolean, content: @Composable () -> Unit) {
    val scheme = if (dark) {
        darkColorScheme(
            background = Color(0xFF0A0D12),
            onBackground = Color(0xFFF5F5F7),
            surface = DarkSurface,
            onSurface = Color(0xFFF5F5F7),
            onSurfaceVariant = Color(0x99FFFFFF),
            primary = Blue,
            onPrimary = Color.White,
        )
    } else {
        lightColorScheme(
            background = Color(0xFFF1F5F9),
            onBackground = Ink,
            surface = Color.White,
            onSurface = Ink,
            onSurfaceVariant = Color(0x8C1D1D1F),
            primary = Blue,
            onPrimary = Color.White,
        )
    }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalContentColor provides scheme.onBackground, content = content)
    }
}

/** Pulls the element up by [overlap] inside normal layout flow, so content below is not pushed down. */
fun Modifier.negativeTop(overlap: Dp): Modifier = this.layout { measurable, constraints ->
    val px = overlap.roundToPx()
    val p = measurable.measure(constraints)
    layout(p.width, (p.height - px).coerceAtLeast(0)) { p.place(0, -px) }
}

fun canvasBrush(dark: Boolean): Brush =
    Brush.verticalGradient(
        if (dark) listOf(Color(0xFF0A0D12), Color(0xFF14161A))
        else listOf(Color(0xFFF1F5F9), Color(0xFFF4F4F5))
    )

/** Translucent glass panel with a 1px specular edge, like the web's liquid glass. */
fun Modifier.glass(shape: Shape, dark: Boolean, alpha: Float = 0.72f): Modifier =
    this
        .clip(shape)
        .background(
            if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = alpha),
            shape,
        )
        .border(
            1.dp,
            if (dark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.8f),
            shape,
        )

@Composable
fun Avatar(url: String?, name: String, size: Int, modifier: Modifier = Modifier) {
    if (!url.isNullOrBlank()) {
        AsyncImage(
            model = url,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size.dp).clip(CircleShape),
        )
    } else {
        Box(
            modifier = modifier
                .size(size.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFF94A3B8), Color(0xFF64748B)))),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initials(name),
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = (size * 0.38f).sp,
            )
        }
    }
}

fun initials(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return parts.take(2).joinToString("") { it.first().toString() }.uppercase().ifEmpty { "?" }
}

fun displayName(p: ProfileRow?): String {
    val full = p?.full_name?.trim().orEmpty()
    if (full.isNotEmpty()) return full
    val email = p?.email.orEmpty()
    if (email.contains("@")) return email.substringBefore("@")
    return "Unnamed"
}

fun handleOf(p: ProfileRow?): String {
    val username = p?.username.orEmpty()
    if (username.isNotEmpty()) return "@$username"
    val email = p?.email.orEmpty()
    if (email.contains("@")) return "@" + email.substringBefore("@")
    return ""
}

fun parseMs(iso: String): Long =
    runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrDefault(0L)

fun localDate(ms: Long): LocalDate =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

fun timeText(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))

/** Sidebar stamp: time today, Yesterday, weekday this week, else a short date. */
fun sidebarStamp(ms: Long): String {
    val days = ChronoUnit.DAYS.between(localDate(ms), LocalDate.now())
    return when {
        days == 0L -> timeText(ms)
        days == 1L -> "Yesterday"
        days < 7 -> localDate(ms).dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US)
        else -> localDate(ms).format(DateTimeFormatter.ofPattern("M/d/yy", Locale.US))
    }
}

/** Divider above a message after a gap: "Today 2:14 PM", "Yesterday 9:00 AM", or a date. */
fun dividerText(ms: Long): String {
    val days = ChronoUnit.DAYS.between(localDate(ms), LocalDate.now())
    val day = when {
        days == 0L -> "Today"
        days == 1L -> "Yesterday"
        days < 7 -> localDate(ms).dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US)
        else -> localDate(ms).format(DateTimeFormatter.ofPattern("M/d/yyyy", Locale.US))
    }
    return "$day ${timeText(ms)}"
}
