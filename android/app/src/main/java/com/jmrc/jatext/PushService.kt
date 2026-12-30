package com.jmrc.jatext

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives FCM pushes. The server sends data-only messages, so this service always runs
 * (even when the app is closed) and does two things:
 *  1. marks the message Delivered for its sender, because the device has it now;
 *  2. shows the notification itself, unless the app is open (realtime already shows the chat).
 */
class PushService : FirebaseMessagingService() {
    override fun onCreate() {
        super.onCreate()
        Push.createChannel(this)
    }

    override fun onNewToken(token: String) {
        Push.onNewToken(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val conversationId = message.data["conversation_id"]
        if (!conversationId.isNullOrEmpty()) Push.markDelivered(conversationId)
        if (PresenceControl.isForeground) return
        show(
            title = message.data["title"] ?: "JaText",
            body = message.data["body"] ?: "New message",
            conversationId = conversationId,
        )
    }

    @SuppressLint("MissingPermission")
    private fun show(title: String, body: String, conversationId: String?) {
        if (!Push.canPost(this)) return
        // Tapping the notification opens the app.
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, Push.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        // One notification per chat: a newer message from the same chat replaces the old one.
        NotificationManagerCompat.from(this).notify(conversationId ?: "jatext", 1, notification)
    }
}
