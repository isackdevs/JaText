package com.jmrc.jatext

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.ui.draw.paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * A chat bubble style: a sticker picture drawn behind the text, and the text colour that
 * reads on it. Same keys and order as web utils/bubbleStyles.ts. Null key = default blue.
 */
data class BubbleStyleInfo(val key: String, val label: String, val ink: Color, val res: Int)

private val DarkInk = Color(0xFF1D1D1F)
private val LightInk = Color(0xFFFFFFFF)

val BUBBLE_STYLES: List<BubbleStyleInfo> = listOf(
    BubbleStyleInfo("heart_pepe", "Heart Pepe", DarkInk, R.drawable.bubble_heart_pepe),
    BubbleStyleInfo("pig_shark", "Pig shark", DarkInk, R.drawable.bubble_pig_shark),
    BubbleStyleInfo("doge", "Doge", DarkInk, R.drawable.bubble_doge),
    BubbleStyleInfo("frog_chick", "Frog chick", DarkInk, R.drawable.bubble_frog_chick),
    BubbleStyleInfo("hungry_dog", "Hungry dog", DarkInk, R.drawable.bubble_hungry_dog),
    BubbleStyleInfo("dino", "Dino", DarkInk, R.drawable.bubble_dino),
    BubbleStyleInfo("dachshund", "Dachshund", LightInk, R.drawable.bubble_dachshund),
    BubbleStyleInfo("hungry_frog", "Hungry frog", DarkInk, R.drawable.bubble_hungry_frog),
    BubbleStyleInfo("screamer", "Screamer", DarkInk, R.drawable.bubble_screamer),
    BubbleStyleInfo("chimney_santa", "Chimney Santa", DarkInk, R.drawable.bubble_chimney_santa),
    BubbleStyleInfo("spider", "Spider", LightInk, R.drawable.bubble_spider),
    BubbleStyleInfo("ghost", "Ghost", DarkInk, R.drawable.bubble_ghost),
    BubbleStyleInfo("pumpkin", "Pumpkin", LightInk, R.drawable.bubble_pumpkin),
    BubbleStyleInfo("moon_2", "Moon_2", DarkInk, R.drawable.bubble_moon_2),
    BubbleStyleInfo("moon_1", "Moon_1", DarkInk, R.drawable.bubble_moon_1),
)

fun bubbleStyleOf(key: String?): BubbleStyleInfo? =
    if (key == null) null else BUBBLE_STYLES.firstOrNull { it.key == key }

/** Bubble background for a styled message: the sticker picture, stretched to the bubble. */
@Composable
fun stickerBubbleModifier(style: BubbleStyleInfo): Modifier =
    Modifier
        .defaultMinSize(minWidth = 110.dp, minHeight = 44.dp)
        .paint(painterResource(style.res), contentScale = ContentScale.FillBounds)

private const val PREVIEW_TEXT =
    "Did you know you can change your bubble style and all your chats get the new look? So cool!"

/**
 * Pick a chat bubble style. Saved on your profile; each message you send copies it,
 * so both people see it on messages sent from now on. Shows a live preview.
 */
@Composable
fun BubbleStyleDialog(
    userId: String,
    current: String?,
    dark: Boolean,
    onSaved: (String?) -> Unit,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var pick by remember { mutableStateOf(current) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val canSave = pick != current
    val fill = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f)
    val previewStyle = bubbleStyleOf(pick)
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)

    GlassDialog(dark = dark, width = 400, onClose = onClose) { close ->
        fun save() {
            if (!canSave || busy) return
            busy = true
            err = null
            scope.launch {
                try {
                    Repo.setBubbleStyle(userId, pick)
                    onSaved(pick)
                    close()
                } catch (e: Exception) {
                    err = "Could not save. Try again."
                    busy = false
                }
            }
        }

        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "Select bubble style",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(14.dp))

            // Live preview, shown the way a message you sent looks.
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(fill)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                Box(
                    Modifier
                        .widthIn(max = 240.dp)
                        .then(
                            if (previewStyle != null) stickerBubbleModifier(previewStyle)
                            else Modifier.clip(RoundedCornerShape(18.dp)).background(BlueBrush)
                        )
                        .padding(
                            horizontal = if (previewStyle != null) 20.dp else 14.dp,
                            vertical = if (previewStyle != null) 14.dp else 8.dp,
                        ),
                ) {
                    Text(PREVIEW_TEXT, fontSize = 15.sp, color = previewStyle?.ink ?: Color.White)
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                "Suggested",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = muted,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))

            val tiles: List<BubbleStyleInfo?> = listOf(null) + BUBBLE_STYLES
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 340.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                tiles.chunked(3).forEach { rowTiles ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowTiles.forEach { s ->
                            StyleTile(
                                style = s,
                                selected = pick == s?.key,
                                fill = fill,
                                modifier = Modifier.weight(1f),
                            ) { pick = s?.key }
                        }
                        // Keep a short last row at the same tile width.
                        repeat(3 - rowTiles.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }

            err?.let {
                Text(
                    it,
                    fontSize = 13.sp,
                    color = Color(0xFFFF3B30),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }

            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Cancel", MaterialTheme.colorScheme.onSurface, fill, Modifier.weight(1f)) { close() }
                PillButton(
                    if (busy) "Saving…" else "Save",
                    Color.White,
                    if (canSave && !busy) Blue else Blue.copy(alpha = 0.35f),
                    Modifier.weight(1f),
                ) { save() }
            }
        }
    }
}

@Composable
private fun StyleTile(
    style: BubbleStyleInfo?,
    selected: Boolean,
    fill: Color,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(fill)
                .then(if (selected) Modifier.border(2.dp, Blue, RoundedCornerShape(12.dp)) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (style == null) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(BlueBrush)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Text("Blue", fontSize = 12.sp, color = Color.White)
                }
            } else {
                Image(
                    painter = painterResource(style.res),
                    contentDescription = null,
                    modifier = Modifier.fillMaxWidth(0.9f).height(52.dp),
                    contentScale = ContentScale.Fit,
                )
            }
            if (selected) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Blue),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            style?.label ?: "Default",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
