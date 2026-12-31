package com.jmrc.jatext

import android.Manifest
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    // Result of the one-time notification prompt. Granted means register this device.
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { Push.register(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Push.createChannel(this)
        Drafts.init(this)
        CrashReport.install(this)
        // Dark status and nav bars that match the canvas, with the clock visible.
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val dark = vm.isDark(systemDark)
        val barColor = if (dark) 0xFF0A0D12.toInt() else 0xFFF1F5F9.toInt()
        enableEdgeToEdge(
            statusBarStyle = if (dark) SystemBarStyle.dark(barColor) else SystemBarStyle.light(barColor, barColor),
            navigationBarStyle = if (dark) SystemBarStyle.dark(barColor) else SystemBarStyle.light(barColor, barColor),
        )
        vm.handleDeeplink(intent)

        setContent {
            val dark2 = vm.isDark(isSystemInDarkTheme())
            // A crash from the last run, shown once with its error text.
            val pendingCrash = remember { mutableStateOf(CrashReport.take(this@MainActivity)) }
            JaTextTheme(dark = dark2) {
                Box(Modifier.fillMaxSize().background(canvasBrush(dark2))) {
                    when (vm.auth) {
                        AuthState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Blue)
                        }
                        AuthState.SignedOut -> LoginScreen(dark2)
                        AuthState.SignedIn -> MainScreen(vm, dark2)
                    }
                    vm.updater.update?.takeIf { !vm.updater.dismissed }?.let { info ->
                        UpdateDialog(info, vm.updater, dark2) { vm.updater.dismissed = true }
                    }
                    pendingCrash.value?.let { text ->
                        CrashDialog(text, dark2) { pendingCrash.value = null }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.updater.resumeIfPending(this)
        askNotificationsOnce()
    }

    // Android 13+ shows the permission prompt once, after sign-in. Later changes happen in system Settings.
    private fun askNotificationsOnce() {
        if (vm.auth != AuthState.SignedIn) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || Push.canPost(this)) return
        val prefs = getSharedPreferences("jatext", MODE_PRIVATE)
        if (prefs.getBoolean("notification_prompt_shown", false)) return
        prefs.edit().putBoolean("notification_prompt_shown", true).apply()
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // Presence follows the foreground: leaving it shows me offline, returning shows me online.
    override fun onStart() {
        super.onStart()
        PresenceControl.setActive(true)
    }

    override fun onStop() {
        PresenceControl.setActive(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        vm.handleDeeplink(intent)
    }
}
