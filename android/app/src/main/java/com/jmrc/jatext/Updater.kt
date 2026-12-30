package com.jmrc.jatext

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

// CI publishes these two files to the rolling android-latest release on every build.
private const val RELEASE_BASE = "https://github.com/isackdevs/JaText/releases/download/android-latest"
private const val VERSION_URL = "$RELEASE_BASE/version.json"
private const val APK_URL = "$RELEASE_BASE/JaText.apk"

data class UpdateInfo(val versionCode: Int, val versionName: String)

/** Checks for a newer build, downloads it, and hands it to the system installer. */
class Updater(private val app: Application, private val scope: CoroutineScope) {
    var update by mutableStateOf<UpdateInfo?>(null)
    /** Set by "Maybe later". Lives in memory only, so the prompt returns after an app restart. */
    var dismissed by mutableStateOf(false)
    /** 0..1 while downloading, null otherwise. */
    var progress by mutableStateOf<Float?>(null)
    var error by mutableStateOf<String?>(null)
    private var installPending = false

    init {
        scope.launch { check() }
    }

    private suspend fun check() {
        val info = withContext(Dispatchers.IO) {
            runCatching {
                val conn = URL(VERSION_URL).openConnection() as HttpURLConnection
                try {
                    conn.connectTimeout = 10_000
                    conn.readTimeout = 10_000
                    val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                    UpdateInfo(json.getInt("versionCode"), json.getString("versionName"))
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }
        if (info != null && info.versionCode > BuildConfig.VERSION_CODE) update = info
    }

    fun startUpdate(ctx: Context) {
        if (update == null || progress != null) return
        if (!app.packageManager.canRequestPackageInstalls()) {
            // Send the user to "Install unknown apps" for JaText. onResume picks up from here.
            installPending = true
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        scope.launch {
            error = null
            progress = 0f
            // Download and install fail for different reasons, so each gets its own message.
            // The detail line shows the real cause, so a failure can be traced.
            val file = try {
                withContext(Dispatchers.IO) { download { p -> progress = p } }
            } catch (e: Exception) {
                progress = null
                error = "Download failed. Check your connection and try again.\n${describe(e)}"
                return@launch
            }
            progress = null
            try {
                install(file)
            } catch (e: Exception) {
                error = "Could not open the installer.\n${describe(e)}"
            }
        }
    }

    /** Called when the activity resumes, so the install continues after the settings screen. */
    fun resumeIfPending(ctx: Context) {
        if (installPending && app.packageManager.canRequestPackageInstalls()) {
            installPending = false
            startUpdate(ctx)
        }
    }

    private fun download(onProgress: (Float) -> Unit): File {
        val dir = File(app.cacheDir, "updates").apply { mkdirs() }
        val out = File(dir, "JaText.apk")
        val conn = URL(APK_URL).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.instanceFollowRedirects = true
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress(done.toFloat() / total)
                    }
                    output.flush()
                    // A cut-off download must never reach the installer.
                    if (total > 0 && done != total) error("Incomplete download: $done of $total bytes")
                }
            }
            // An APK is a zip file. Anything else (an HTML error page, for example) is rejected here.
            if (out.length() < 1024 || out.inputStream().use { it.read() != 'P'.code || it.read() != 'K'.code }) {
                error("Downloaded file is not an APK")
            }
        } finally {
            conn.disconnect()
        }
        return out
    }

    /** Short, readable cause for an error message. */
    private fun describe(e: Exception): String =
        "${e.javaClass.simpleName}: ${e.message ?: "no details"}"

    private fun install(file: File) {
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        app.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
