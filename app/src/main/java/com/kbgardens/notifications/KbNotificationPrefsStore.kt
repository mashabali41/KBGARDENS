package com.kbgardens.notifications

import android.content.Context

/**
 * SharedPreferences-backed store for notification channel/category preferences.
 * Safe to read from UI ViewModels, FirebaseMessagingService, and JobService.
 */
object KbNotificationPrefsStore {

    private const val PREFS_NAME = "kb_gardens_notification_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_BILLS = "bills_due_reminders"
    private const val KEY_BILL_LEAD_DAYS = "bill_reminder_days_before"
    private const val KEY_PAYMENTS = "payments"
    private const val KEY_COMPLAINTS = "complaints"
    private const val KEY_ANNOUNCEMENTS = "announcements"
    private const val KEY_ADMIN_ALERTS = "admin_alerts"

    fun load(context: Context): KbNotificationPrefs {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val leadDays = prefs.getInt(KEY_BILL_LEAD_DAYS, 3).coerceIn(1, 7)
        return KbNotificationPrefs(
            enabled = prefs.getBoolean(KEY_ENABLED, true),
            billsAndDueReminders = prefs.getBoolean(KEY_BILLS, true),
            billReminderDaysBefore = leadDays,
            payments = prefs.getBoolean(KEY_PAYMENTS, true),
            complaints = prefs.getBoolean(KEY_COMPLAINTS, true),
            announcements = prefs.getBoolean(KEY_ANNOUNCEMENTS, true),
            adminAlerts = prefs.getBoolean(KEY_ADMIN_ALERTS, true)
        )
    }

    fun save(context: Context, value: KbNotificationPrefs) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, value.enabled)
            .putBoolean(KEY_BILLS, value.billsAndDueReminders)
            .putInt(KEY_BILL_LEAD_DAYS, value.billReminderDaysBefore.coerceIn(1, 7))
            .putBoolean(KEY_PAYMENTS, value.payments)
            .putBoolean(KEY_COMPLAINTS, value.complaints)
            .putBoolean(KEY_ANNOUNCEMENTS, value.announcements)
            .putBoolean(KEY_ADMIN_ALERTS, value.adminAlerts)
            .apply()
    }
}
