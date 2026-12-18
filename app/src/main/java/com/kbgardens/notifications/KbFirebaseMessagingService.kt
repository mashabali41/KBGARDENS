package com.kbgardens.notifications

import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.kbgardens.data.repo.FirestoreRepository

/**
 * Handles Firebase Cloud Messaging token refreshes and incoming push notifications
 * for bills, due-date reminders, payments, complaints, announcements, and admin alerts.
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
        val data = message.data
        val title = message.notification?.title?.takeIf { it.isNotBlank() }
            ?: data["title"]?.takeIf { it.isNotBlank() }
            ?: "KB Gardens"
        val body = message.notification?.body?.takeIf { it.isNotBlank() }
            ?: data["body"]?.takeIf { it.isNotBlank() }
            ?: return

        val activeUid = KbNotificationStore.getActiveUid(applicationContext)
            ?: runCatching {
                if (FirebaseApp.getApps(applicationContext).isNotEmpty()) {
                    FirebaseAuth.getInstance().currentUser?.uid
                } else {
                    null
                }
            }.getOrNull()
        val isAdmin = KbNotificationStore.isActiveAdmin(applicationContext)
        val targetId = KbNotificationRouting.extractTargetId(data)
        val (targetType, category) = KbNotificationRouting.resolveForFcmType(
            rawType = data["type"],
            targetId = targetId,
            isAdmin = isAdmin
        )
        val eventKey = KbNotificationRouting.buildDeterministicEventKey(data)
            ?: "fcm_${message.messageId ?: System.currentTimeMillis()}"

        if (!activeUid.isNullOrBlank()) {
            val item = KbNotificationItem(
                id = eventKey,
                title = title,
                body = body,
                category = category,
                targetType = targetType,
                targetId = targetId,
                createdAtMillis = message.sentTime.takeIf { it > 0L } ?: System.currentTimeMillis()
            )
            KbNotificationStore.addOrUpdateInboxItems(applicationContext, activeUid, listOf(item))
            KbNotificationStore.addNotifiedKeys(applicationContext, activeUid, listOf(eventKey))
        }

        val prefs = KbNotificationPrefsStore.load(applicationContext)
        if (!prefs.isCategoryEnabled(category)) {
            return
        }

        KbNotificationHelper.showNotification(
            context = applicationContext,
            title = title,
            body = body,
            category = category,
            targetType = targetType,
            targetId = targetId,
            notificationId = eventKey
        )
    }
}
