package com.kbgardens.notifications

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context

/**
 * Periodic Android JobService that evaluates cached unpaid bills for upcoming due dates
 * and overdue alerts even when Cloud Functions are unavailable (Firebase Spark plan) or
 * the app UI is closed.
 */
class KbBillReminderJobService : JobService() {

    override fun onStartJob(params: JobParameters?): Boolean {
        runCatching {
            val uid = KbNotificationStore.getActiveUid(applicationContext)
            val isAdmin = KbNotificationStore.isActiveAdmin(applicationContext)
            if (!uid.isNullOrBlank() && !isAdmin) {
                val prefs = KbNotificationPrefsStore.load(applicationContext)
                if (prefs.enabled && prefs.billsAndDueReminders) {
                    val cachedBills = KbNotificationStore.getCachedBillsForReminders(applicationContext, uid)
                    val notifiedKeys = KbNotificationStore.getNotifiedKeys(applicationContext, uid)
                    val evaluated = KbNotificationEvaluator.evaluateBillDueReminders(
                        bills = cachedBills,
                        nowMillis = System.currentTimeMillis(),
                        leadDays = prefs.billReminderDaysBefore,
                        notifiedKeys = notifiedKeys
                    )
                    if (evaluated.isNotEmpty()) {
                        KbNotificationStore.addOrUpdateInboxItems(
                            context = applicationContext,
                            uid = uid,
                            newItems = evaluated.map { it.item }
                        )
                        KbNotificationStore.addNotifiedKeys(
                            context = applicationContext,
                            uid = uid,
                            keys = evaluated.map { it.eventKey }
                        )
                        evaluated.filter { it.showSystemNotification }.forEach { entry ->
                            KbNotificationHelper.showNotification(
                                context = applicationContext,
                                title = entry.item.title,
                                body = entry.item.body,
                                category = entry.item.category,
                                targetType = entry.item.targetType,
                                targetId = entry.item.targetId,
                                notificationId = entry.item.id
                            )
                        }
                    }
                }
            }
        }
        jobFinished(params, false)
        return false
    }

    override fun onStopJob(params: JobParameters?): Boolean = false
}

/**
 * Schedules or cancels the persisted periodic bill-reminder job using Android's built-in JobScheduler.
 */
object KbBillReminderScheduler {

    private const val JOB_ID = 4102
    private const val INTERVAL_MS = 12L * 60L * 60L * 1000L

    fun schedulePeriodicReminders(context: Context) {
        val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
            ?: return
        val existing = scheduler.getPendingJob(JOB_ID)
        if (existing != null) return

        val component = ComponentName(context, KbBillReminderJobService::class.java)
        val jobInfo = JobInfo.Builder(JOB_ID, component)
            .setPeriodic(INTERVAL_MS)
            .setPersisted(true)
            .setRequiresCharging(false)
            .setRequiresDeviceIdle(false)
            .build()

        runCatching { scheduler.schedule(jobInfo) }
    }

    fun cancelReminders(context: Context) {
        val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
            ?: return
        runCatching { scheduler.cancel(JOB_ID) }
    }
}
