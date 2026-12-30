package com.jmrc.jatext

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives FCM events. When the app is in the background the system shows the
 * notification by itself (the server sends a notification payload), so nothing
 * is needed here for that. When the app is open, the realtime chat channel already
 * shows the message, so no second notification is raised.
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
        // Intentionally empty. See the class comment.
    }
}
