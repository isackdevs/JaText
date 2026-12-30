package com.jmrc.jatext

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

const val CHAT_THEME_TITLE = "Choose your chat theme"
const val CHAT_THEME_NOTE = "All chat themes will be shown for both side, so choose wisely!"

/** Largest album image accepted as a chat theme. */
private const val CHAT_THEME_IMAGE_MAX_BYTES = 8 * 1024 * 1024

private val ThemeError = Color(0xFFFF3B30)

/**
 * The other person's bubble in dark mode. A dark glass tint, so white text stays readable
 * over a light chat theme. Translucent white made the text vanish on white wallpapers.
 */
internal val OtherBubbleDark = Color(0xFF1C1F24).copy(alpha = 0.82f)

/** Text on the black reply quote and the black name pill. */
internal val ReplyQuoteText = Color.White.copy(alpha = 0.8f)

/** Mobile input bar in dark mode: grey, frosted. Translucent so the chat shows through. */
internal val ComposerFrost = Color(0xFF2B2E35).copy(alpha = 0.78f)

/**
 * A chat's theme. [key] is the database key. [url] is the saved album image.
 * [uri] is an album image picked on this phone that is not saved yet.
 */
data class ThemePick(val key: String, val url: String? = null, val uri: Uri? = null)

data class PresetTheme(val key: String, val label: String, val mobile: String)

private const val ASSETS =
    "https://raw.githubusercontent.com/isackdevs/JaText-essential-stuffs/refs/heads/main/"

/** Phones use the mobile image. The web app uses the desktop image on wide windows. */
val PRESET_THEMES = listOf(
    PresetTheme("meadow", "Meadow Nap", "${ASSETS}meadownapmobile.jpg"),
    PresetTheme("space", "Space", "${ASSETS}spacemobile.jpg"),
    PresetTheme("cat_collage", "Cat Collage", "${ASSETS}download%20(3).jpg"),
    PresetTheme("raining_cats", "Raining Cats", "${ASSETS}download%20(4).jpg"),
    PresetTheme("cotton_candy", "Cotton Candy", "${ASSETS}whatsapp-chat-pink-blue-clouds-wurebhpedbuq0uur.jpg"),
)

/** What to draw behind the chat for [pick]. Null means the default, with no image. */
fun themeModel(pick: ThemePick?): Any? {
    if (pick == null) return null
    return when (pick.key) {
        "custom" -> pick.uri ?: pick.url
        "default", "" -> null
        else -> PRESET_THEMES.firstOrNull { it.key == pick.key }?.mobile
    }
}

/** Chat background layer. Fades when the theme changes. Draws nothing for the default. */
@Composable
fun ChatBackground(model: Any?) {
    Crossfade(targetState = model, animationSpec = tween(300), label = "chatTheme") { m ->
        if (m != null) {
            AsyncImage(
                model = m,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private data class ThemeTile(val key: String, val label: String)

/**
 * Pop-up to pick the chat theme. Shared by both people in the chat.
 * [pick] is the current selection; [onPick] updates it so the chat behind previews it.
 */
@Composable
fun ChatThemeDialog(
    conversationId: String,
    userId: String,
    dark: Boolean,
    saved: ThemePick,
    pick: ThemePick,
    onPick: (ThemePick) -> Unit,
    onSaved: (key: String, url: String?) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    val fill = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f)

    val albumPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            err = null
            onPick(ThemePick(key = "custom", uri = uri))
        }
    }

    val canSave = if (pick.key == "custom") pick.uri != null else pick.key != saved.key

    fun save(close: () -> Unit) {
        if (!canSave || busy) return
        busy = true
        err = null
        scope.launch {
            try {
                val uri = pick.uri
                if (pick.key == "custom" && uri != null) {
                    val resolver = context.contentResolver
                    val mime = resolver.getType(uri) ?: "image/jpeg"
                    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Could not read that image.")
                    if (bytes.size > CHAT_THEME_IMAGE_MAX_BYTES) {
                        throw IllegalStateException("The image must be smaller than 8 MB.")
                    }
                    val url = Repo.uploadChatTheme(userId, bytes, mime)
                    Repo.setChatTheme(conversationId, "custom", url)
                    onSaved("custom", url)
                } else {
                    Repo.setChatTheme(conversationId, pick.key, null)
                    onSaved(pick.key, null)
                }
                busy = false
                close()
            } catch (e: Exception) {
                busy = false
                err = e.message ?: "Could not set the chat theme."
            }
        }
    }

    val tiles = buildList {
        add(ThemeTile("custom", "Album"))
        add(ThemeTile("default", "Default"))
        PRESET_THEMES.forEach { add(ThemeTile(it.key, it.label)) }
    }

    GlassDialog(dark = dark, width = 400, onClose = onClose) { close ->
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(CHAT_THEME_TITLE, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(
                CHAT_THEME_NOTE,
                fontSize = 13.sp,
                color = muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(14.dp))

            tiles.chunked(3).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    row.forEach { t ->
                        val selected = pick.key == t.key
                        ThemeTileView(
                            modifier = Modifier.weight(1f),
                            label = t.label,
                            selected = selected,
                            muted = muted,
                            key = t.key,
                            album = if (t.key == "custom") (pick.uri ?: pick.url) else null,
                            onTap = {
                                when (t.key) {
                                    "custom" -> albumPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                    "default" -> onPick(ThemePick("default"))
                                    else -> onPick(ThemePick(t.key))
                                }
                            },
                        )
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            err?.let {
                Text(
                    it,
                    fontSize = 13.sp,
                    color = ThemeError,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
            }

            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Cancel", MaterialTheme.colorScheme.onSurface, fill, Modifier.weight(1f)) { close() }
                PillButton(
                    if (busy) "Saving…" else "Save",
                    Color.White,
                    if (canSave && !busy) Blue else Blue.copy(alpha = 0.35f),
                    Modifier.weight(1f),
                ) { save(close) }
            }
        }
    }
}

@Composable
private fun ThemeTileView(
    modifier: Modifier,
    label: String,
    selected: Boolean,
    muted: Color,
    key: String,
    album: Any?,
    onTap: () -> Unit,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        PressBox(
            Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(RoundedCornerShape(16.dp))
                .then(if (selected) Modifier.border(2.dp, Blue, RoundedCornerShape(16.dp)) else Modifier),
            onClick = onTap,
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
                when (key) {
                    "default" -> Box(Modifier.fillMaxSize().background(Color.Black))
                    "custom" -> if (album != null) {
                        AsyncImage(
                            model = album,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(
                            Modifier.fillMaxSize().background(Color(0xFF3A3A3C)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Photo, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                        }
                    }
                    else -> AsyncImage(
                        model = PRESET_THEMES.firstOrNull { it.key == key }?.mobile,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (selected) {
                    Box(
                        Modifier
                            .padding(6.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Blue),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                    }
                }
            }
        }
        Text(
            label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            lineHeight = 14.sp,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
