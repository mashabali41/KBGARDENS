package com.kbgardens.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kbgardens.MainActivity
import com.kbgardens.R
import kotlin.random.Random

/**
 * Helper managing Android notification channels, deep-link PendingIntents,
 * permission checks, and dispatching local/foreground notifications.
 */
object KbNotificationHelper {

    const val CHANNEL_ID = "kb_gardens_alerts"
    const val CHANNEL_BILLS = "kb_gardens_bills"
    const val CHANNEL_PAYMENTS = "kb_gardens_payments"
    const val CHANNEL_COMPLAINTS = "kb_gardens_complaints"
    const val CHANNEL_ANNOUNCEMENTS = "kb_gardens_announcements"
    const val CHANNEL_ADMIN = "kb_gardens_admin"

    const val EXTRA_TARGET_TYPE = "kb_target_type"
    const val EXTRA_TARGET_ID = "kb_target_id"
    const val EXTRA_NOTIFICATION_ID = "kb_notification_id"

    fun ensureNotificationChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val channels = listOf(
            NotificationChannel(
                CHANNEL_ID,
                "KB Gardens Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "General KB Gardens society push alerts and reminders."
            },
            NotificationChannel(
                CHANNEL_BILLS,
                "Utility Bills & Due Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "New utility bills, upcoming due-date reminders, and overdue alerts."
            },
            NotificationChannel(
                CHANNEL_PAYMENTS,
                "Payments & Receipts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Online payment confirmations and manual receipt verification updates."
            },
            NotificationChannel(
                CHANNEL_COMPLAINTS,
                "Complaints & Maintenance Updates",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Status updates and admin replies for your society complaints."
            },
            NotificationChannel(
                CHANNEL_ANNOUNCEMENTS,
                "Society Announcements",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Official notices and urgent alerts from society administration."
            },
            NotificationChannel(
                CHANNEL_ADMIN,
                "Administration Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "New resident payment receipts, complaints, and listing inquiries."
            }
        )

        channels.forEach { channel ->
            if (manager.getNotificationChannel(channel.id) == null) {
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun channelIdForCategory(category: KbNotificationCategory): String = when (category) {
        KbNotificationCategory.BILL -> CHANNEL_BILLS
        KbNotificationCategory.PAYMENT -> CHANNEL_PAYMENTS
        KbNotificationCategory.COMPLAINT -> CHANNEL_COMPLAINTS
        KbNotificationCategory.ANNOUNCEMENT -> CHANNEL_ANNOUNCEMENTS
        KbNotificationCategory.ADMIN_ALERT -> CHANNEL_ADMIN
        KbNotificationCategory.GENERAL -> CHANNEL_ID
    }

    fun hasPostNotificationsPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun openSystemNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun showNotification(
        context: Context,
        title: String,
        body: String,
        category: KbNotificationCategory = KbNotificationCategory.GENERAL,
        targetType: KbNotificationTargetType = KbNotificationTargetType.HOME,
        targetId: String? = null,
        notificationId: String? = null
    ) {
        ensureNotificationChannel(context)

        if (!hasPostNotificationsPermission(context)) {
            return
        }

        val channelId = channelIdForCategory(category)
        val requestCode = notificationId?.hashCode() ?: Random.nextInt()

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_TARGET_TYPE, targetType.name)
            if (!targetId.isNullOrBlank()) {
                putExtra(EXTRA_TARGET_ID, targetId)
            }
            if (!notificationId.isNullOrBlank()) {
                putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val priority = if (category == KbNotificationCategory.COMPLAINT) {
            NotificationCompat.PRIORITY_DEFAULT
        } else {
            NotificationCompat.PRIORITY_HIGH
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_kb_gardens_logo)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(priority)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(requestCode, notification)
    }

    fun extractDeepLink(intent: Intent?, isAdmin: Boolean): KbNotificationDeepLink? {
        val extras = intent?.extras ?: return null

        val rawTargetType = extras.getString(EXTRA_TARGET_TYPE)?.trim()
        if (!rawTargetType.isNullOrEmpty()) {
            val targetType = runCatching {
                KbNotificationTargetType.valueOf(rawTargetType)
            }.getOrNull() ?: return null
            val targetId = extras.getString(EXTRA_TARGET_ID)?.trim()?.takeIf { it.isNotEmpty() }
            val notifId = extras.getString(EXTRA_NOTIFICATION_ID)?.trim()?.takeIf { it.isNotEmpty() }
            return KbNotificationDeepLink(
                targetType = targetType,
                targetId = targetId,
                notificationId = notifId
            )
        }

        // Handle background FCM system-tray tap extras (`type`, `billId`, `paymentId`, etc.)
        val fcmType = extras.getString("type")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val dataMap = buildMap<String, String> {
            for (key in extras.keySet()) {
                val value = extras.getString(key)
                if (!value.isNullOrBlank()) {
                    put(key, value)
                }
            }
        }
        val targetId = KbNotificationRouting.extractTargetId(dataMap)
        val (targetType, _) = KbNotificationRouting.resolveForFcmType(fcmType, targetId, isAdmin)
        val deterministicKey = KbNotificationRouting.buildDeterministicEventKey(dataMap)
        return KbNotificationDeepLink(
            targetType = targetType,
            targetId = targetId,
            notificationId = deterministicKey
        )
    }

    fun clearDeepLinkExtras(intent: Intent?) {
        if (intent == null) return
        intent.removeExtra(EXTRA_TARGET_TYPE)
        intent.removeExtra(EXTRA_TARGET_ID)
        intent.removeExtra(EXTRA_NOTIFICATION_ID)
        intent.removeExtra("type")
        intent.removeExtra("billId")
        intent.removeExtra("paymentId")
        intent.removeExtra("complaintId")
        intent.removeExtra("announcementId")
        intent.removeExtra("inquiryId")
        intent.removeExtra("listingId")
    }
}
