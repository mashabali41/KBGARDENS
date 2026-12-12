package com.kbgardens.notifications

import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.kbgardens.data.repo.FirestoreRepository

/**
 * Handles Firebase Cloud Messaging token refreshes and incoming foreground
 * push notifications for announcements, bills, complaints, and reminders.
 */
class KbFirebaseMessagingService : FirebaseMessagingService() {

    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        if (FirebaseApp.getApps(applicationContext).isEmpty()) {
            return
        }
        val currentUser = FirebaseAuth.getInstance().currentUser ?: return
        FirestoreRepository().updateUserFcmToken(currentUser.uid, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.notification?.title
            ?: message.data["title"]
            ?: "KB Gardens"
        val body = message.notification?.body
            ?: message.data["body"]
            ?: return

        KbNotificationHelper.showNotification(
            context = applicationContext,
            title = title,
            body = body
        )
    }
}
