package com.jmrc.jatext

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun UpdateDialog(info: UpdateInfo, updater: Updater, dark: Boolean, onLater: () -> Unit) {
    val ctx = LocalContext.current
    val progress = updater.progress
    val muted = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
    GlassDialog(dark = dark, width = 380, onClose = onLater) { close ->
        Column(Modifier.fillMaxWidth().padding(24.dp)) {
            Text("Update JaText to the latest version!", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Text(
                "Your current version is v${BuildConfig.VERSION_NAME}. The new update is v${info.versionName}. " +
                    "Update now to get the latest version and performance with bug-free experience.",
                fontSize = 14.sp,
                color = muted,
            )
            if (progress != null) {
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = Blue)
                Spacer(Modifier.height(6.dp))
                Text("Downloading ${(progress * 100).toInt()}%", fontSize = 12.sp, color = muted)
            }
            updater.error?.let {
                Text(it, fontSize = 12.sp, color = Color(0xFFEF4444), modifier = Modifier.padding(top = 10.dp))
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 20.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = close, enabled = progress == null) {
                    Text("Maybe later", color = muted)
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { updater.startUpdate(ctx) },
                    enabled = progress == null,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Blue),
                ) {
                    Text("Update now", fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}
