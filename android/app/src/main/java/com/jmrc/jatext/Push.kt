package com.jmrc.jatext

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessaging
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.postgrest
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.coroutines.resume

/**
 * Push notifications for new messages, delivered through Firebase Cloud Messaging.
 * The server half is the `notify` edge function, which sends to every registered device.
 * Without google-services.json (Firebase not configured) every call here is a quiet no-op.
 */
object Push {
    /** Must match `android.notification.channel_id` in the notify function. */
    const val CHANNEL_ID = "messages"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun createChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Messages", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "New chat messages"
            },
        )
    }

    /** Android 13+ needs the user's permission before any notification shows. */
    fun canPost(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /** Stores this install's token for the signed-in user. Safe to call again. */
    fun register(ctx: Context) {
        if (!canPost(ctx)) return
        scope.launch {
            val token = currentToken() ?: return@launch
            storeToken(token)
        }
    }

    /** Called before sign-out so this device stops getting the account's messages. */
    suspend fun unregister() {
        val token = currentToken() ?: return
        runCatching {
            supabase.postgrest.rpc("unregister_push_endpoint", buildJsonObject { put("p_endpoint", token) })
        }
    }

    /** A push reached this device: the message is Delivered for its sender. */
    fun markDelivered(conversationId: String) {
        scope.launch { runCatching { Repo.markDelivered(conversationId) } }
    }

    /** FCM rotated the token. Store the new one if someone is signed in. */
    fun onNewToken(token: String) {
        scope.launch {
            if (supabase.auth.currentSessionOrNull() != null) storeToken(token)
        }
    }

    /** Fire-and-forget: asks the server to notify the other participants of a new message. */
    fun notifyRecipients(messageId: String) {
        scope.launch {
            runCatching {
                supabase.functions.invoke("notify") {
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject { put("message_id", messageId) }.toString())
                }
            }
        }
    }

    private suspend fun storeToken(token: String) {
        runCatching {
            supabase.postgrest.rpc("register_push_endpoint", buildJsonObject {
                put("p_platform", "android")
                put("p_endpoint", token)
            })
        }
    }

    private suspend fun currentToken(): String? = suspendCancellableCoroutine { cont ->
        try {
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
        } catch (_: Throwable) {
            // Firebase is not configured in this build.
            if (cont.isActive) cont.resume(null)
        }
    }
}
