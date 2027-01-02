package com.jmrc.jatext

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.delay
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import io.ktor.http.ContentType
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.Serializable
import java.io.File
import java.util.UUID
import io.github.jan.supabase.storage.storage

const val ATTACH_BUCKET = "chat-attachments"
const val ATTACH_MAX_IMAGES = 5
const val ATTACH_MAX_BYTES = 1024L * 1024L * 1024L

/** One file in a message. Mirrors the web's attachment shape in the messages.attachments column. */
@Serializable
data class AttachmentRow(
    val kind: String,
    val url: String = "",
    val name: String = "",
    val mime: String = "",
    val size: Long = 0,
    val duration: Double? = null,
)

@Serializable
data class NewAttachedMessage(
    val conversation_id: String,
    val sender_id: String,
    val content: String,
    val reply_to: String? = null,
    val attachments: List<AttachmentRow>,
)

/** A file picked for the next message, not yet uploaded. */
data class PickedFile(
    val id: String,
    val uri: Uri,
    val name: String,
    val mime: String,
    val size: Long,
    val kind: String,
)

/** One file going into a message: where it shows locally, how to read it, and how to upload it. */
class Outgoing(
    val kind: String,
    val name: String,
    val mime: String,
    val size: Long,
    val localUri: String,
    val duration: Double?,
    val read: () -> ByteArray,
)

fun pickedFrom(context: Context, uri: Uri): PickedFile {
    val cr = context.contentResolver
    val mime = cr.getType(uri) ?: "application/octet-stream"
    var name = "file"
    var size = 0L
    cr.query(uri, null, null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (n >= 0) name = c.getString(n) ?: name
            val s = c.getColumnIndex(OpenableColumns.SIZE)
            if (s >= 0) size = c.getLong(s)
        }
    }
    val kind = when {
        mime.startsWith("image/") -> "image"
        mime.startsWith("audio/") -> "audio"
        else -> "file"
    }
    return PickedFile(UUID.randomUUID().toString(), uri, name, mime, size, kind)
}

/** A message for these files, or null when they fit the limits. */
fun attachLimitError(files: List<PickedFile>): String? {
    if (files.count { it.kind == "image" } > ATTACH_MAX_IMAGES) return "You can send up to $ATTACH_MAX_IMAGES pictures at once."
    if (files.sumOf { it.size } > ATTACH_MAX_BYTES) return "Attachments can be up to 1 GB combined."
    return null
}

fun humanSize(n: Long): String = when {
    n < 1024 -> "$n B"
    n < 1024L * 1024 -> "${n / 1024} KB"
    n < 1024L * 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f MB", n / (1024.0 * 1024))
    else -> String.format(java.util.Locale.US, "%.2f GB", n / (1024.0 * 1024 * 1024))
}

fun mmss(seconds: Double): String {
    val s = seconds.toInt().coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

/** Uploads one file to the user's own folder in the chat-attachments bucket. */
suspend fun uploadAttachment(
    uid: String,
    bytes: ByteArray,
    name: String,
    mime: String,
    kind: String,
    duration: Double?,
): AttachmentRow {
    val safe = name.replace(Regex("[^A-Za-z0-9._-]+"), "_").take(80).ifEmpty { "file" }
    val path = "$uid/${UUID.randomUUID()}-$safe"
    supabase.storage.from(ATTACH_BUCKET).upload(path, bytes) {
        contentType = ContentType.parse(mime)
    }
    return AttachmentRow(
        kind = kind,
        url = supabase.storage.from(ATTACH_BUCKET).publicUrl(path),
        name = name,
        mime = mime,
        size = bytes.size.toLong(),
        duration = duration,
    )
}

suspend fun sendAttachedMessage(
    conversationId: String,
    senderId: String,
    content: String,
    replyTo: String?,
    attachments: List<AttachmentRow>,
): MessageRow =
    supabase.from("messages")
        .insert(NewAttachedMessage(conversationId, senderId, content, replyTo, attachments)) { select() }
        .decodeSingle<MessageRow>()
        .also { Push.notifyRecipients(it.id) }

/**
 * Records a voice note with the platform recorder (AAC in MP4) into the app cache.
 * The caller asks for the microphone permission first.
 */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    @Suppress("DEPRECATION")
    fun start(): Boolean {
        val f = File(context.cacheDir, "voice-${UUID.randomUUID()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        return try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64_000)
            r.setAudioSamplingRate(44_100)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            file = f
            startedAt = System.currentTimeMillis()
            true
        } catch (e: Exception) {
            runCatching { r.release() }
            f.delete()
            false
        }
    }

    fun startedAtMs(): Long = startedAt

    /** Stops recording. Returns the file, or null when nothing usable was captured. */
    fun stop(): File? {
        val r = recorder ?: return null
        val f = file
        recorder = null
        file = null
        return try {
            r.stop()
            r.release()
            f?.takeIf { it.exists() && it.length() > 0 }
        } catch (e: Exception) {
            runCatching { r.release() }
            f?.delete()
            null
        }
    }

    fun discard(f: File?) {
        f?.delete()
    }
}

/** Dot sizes for the waveform. The same voice note always gets the same dots. */
private fun voiceBars(seed: String): FloatArray {
    val rnd = java.util.Random(seed.hashCode().toLong())
    return FloatArray(24) { 0.2f + 0.8f * rnd.nextFloat() }
}

/**
 * Voice note pill. Its colours come from the chat bubble it sits in: a tint of the blue
 * bubble for my notes, a tint of the grey bubble for theirs. Tap or drag the waveform to
 * move through the note. Progress glides while it plays. Right-click or hold still opens
 * Transcribe on the bubble.
 */
@Composable
fun VoiceNotePlayer(url: String, duration: Double?, mine: Boolean) {
    var playing by remember(url) { mutableStateOf(false) }
    var ready by remember(url) { mutableStateOf(false) }
    var totalMs by remember(url) { mutableIntStateOf(((duration ?: 0.0) * 1000).toInt()) }
    var posMs by remember(url) { mutableIntStateOf(0) }
    var dragFrac by remember(url) { mutableStateOf<Float?>(null) }
    var widthPx by remember(url) { mutableFloatStateOf(1f) }
    val bars = remember(url) { voiceBars(url) }
    val player = remember(url) { MediaPlayer() }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val ink = if (mine) Color.White else MaterialTheme.colorScheme.onSurface
    val pillFill = when {
        mine -> Color.White.copy(alpha = 0.16f)
        dark -> Color.White.copy(alpha = 0.08f)
        else -> Color.Black.copy(alpha = 0.05f)
    }
    val discFill = if (mine) Color.White else Blue
    val discIcon = if (mine) Blue else Color.White

    DisposableEffect(url) {
        runCatching {
            player.setDataSource(url)
            player.setOnCompletionListener {
                playing = false
                posMs = 0
                runCatching { player.seekTo(0) }
            }
            player.setOnPreparedListener {
                ready = true
                if (totalMs <= 0) totalMs = player.duration.coerceAtLeast(0)
            }
            player.prepareAsync()
        }
        onDispose { runCatching { player.release() } }
    }

    // Read the position while it plays, about 30 times a second, so the progress moves smoothly.
    LaunchedEffect(playing, url) {
        while (playing) {
            if (dragFrac == null) posMs = runCatching { player.currentPosition }.getOrDefault(posMs)
            delay(33)
        }
    }

    fun seekTo(frac: Float) {
        if (!ready || totalMs <= 0) {
            dragFrac = null
            return
        }
        val target = (frac.coerceIn(0f, 1f) * totalMs).toInt()
        runCatching { player.seekTo(target) }
        posMs = target
        dragFrac = null
    }

    val fraction = dragFrac ?: if (totalMs > 0) (posMs.toFloat() / totalMs).coerceIn(0f, 1f) else 0f
    val shownFrac by animateFloatAsState(
        fraction,
        animationSpec = if (dragFrac != null) snap<Float>() else tween(120),
        label = "voiceProgress",
    )
    val shownMs = if (playing || posMs > 0) posMs else totalMs

    Row(
        Modifier
            .width(200.dp)
            .height(44.dp)
            .clip(CircleShape)
            .background(pillFill)
            .padding(start = 6.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(discFill)
                .clickable(enabled = ready) {
                    if (playing) {
                        runCatching { player.pause() }
                        playing = false
                    } else {
                        runCatching { player.start() }
                        playing = true
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (playing) "Pause" else "Play",
                tint = discIcon,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Canvas(
            Modifier
                .weight(1f)
                .height(32.dp)
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(url) {
                    detectTapGestures(onTap = { o -> seekTo(o.x / widthPx) })
                }
                .pointerInput(url) {
                    detectHorizontalDragGestures(
                        onDragStart = { o -> dragFrac = (o.x / widthPx).coerceIn(0f, 1f) },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            dragFrac = (change.position.x / widthPx).coerceIn(0f, 1f)
                        },
                        onDragEnd = { seekTo(dragFrac ?: 0f) },
                        onDragCancel = { dragFrac = null },
                    )
                },
        ) {
            val n = bars.size
            val step = size.width / n
            val cy = size.height / 2f
            for (i in 0 until n) {
                val played = (i + 0.5f) / n <= shownFrac
                drawCircle(
                    color = ink.copy(alpha = if (played) 1f else 0.35f),
                    radius = (1.6f + 1.4f * bars[i]).dp.toPx(),
                    center = Offset(step * i + step / 2f, cy),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            mmss(shownMs / 1000.0),
            color = ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** Pictures in a grid, voice notes as players, other files as rows that open the file. */
@Composable
fun AttachmentBlock(items: List<AttachmentRow>, mine: Boolean) {
    val context = LocalContext.current
    val images = items.filter { it.kind == "image" && it.url.isNotEmpty() }
    val others = items.filter { it.kind != "image" }
    val ink = if (mine) Color.White else MaterialTheme.colorScheme.onSurface
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (images.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                images.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        pair.forEach { img ->
                            AsyncImage(
                                model = img.url,
                                contentDescription = img.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp)),
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        others.forEach { a ->
            if (a.kind == "audio") {
                VoiceNotePlayer(url = a.url, duration = a.duration, mine = mine)
            } else {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (mine) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.05f))
                        .clickable(enabled = a.url.isNotEmpty()) {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(a.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.InsertDriveFile, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        a.name,
                        color = ink,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(humanSize(a.size), color = ink.copy(alpha = 0.7f), fontSize = 11.sp)
                }
            }
        }
    }
}

/** The files picked for the next message, above the input bar. Each one can be removed. */
@Composable
fun PickedTray(items: List<PickedFile>, dark: Boolean, onRemove: (String) -> Unit) {
    val fill = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(fill)
            .padding(8.dp),
    ) {
        items.forEach { p ->
            Row(
                Modifier
                    .padding(end = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(fill)
                    .padding(start = 8.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (p.kind == "image") {
                    AsyncImage(
                        model = p.uri,
                        contentDescription = p.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)),
                    )
                } else {
                    Icon(
                        Icons.Filled.InsertDriveFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Column(Modifier.width(96.dp)) {
                    Text(p.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
                    Text(humanSize(p.size), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                }
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.12f))
                        .clickable { onRemove(p.id) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Remove", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(12.dp))
                }
            }
        }
    }
}

/** Animates the tray in and out as files are added or sent. */
@Composable
fun PickedTrayAnimated(items: List<PickedFile>, dark: Boolean, onRemove: (String) -> Unit) {
    AnimatedVisibility(
        visible = items.isNotEmpty(),
        enter = fadeIn(androidx.compose.animation.core.tween(180)) + expandVertically(androidx.compose.animation.core.tween(180)),
        exit = fadeOut(androidx.compose.animation.core.tween(140)) + shrinkVertically(androidx.compose.animation.core.tween(140)),
    ) {
        PickedTray(items = items, dark = dark, onRemove = onRemove)
    }
}
