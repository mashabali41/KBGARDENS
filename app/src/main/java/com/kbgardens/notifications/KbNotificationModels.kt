package com.kbgardens.notifications

import com.kbgardens.data.model.Bill

/**
 * Notification categories for Android channel routing and in-app filtering.
 */
enum class KbNotificationCategory {
    BILL,
    PAYMENT,
    COMPLAINT,
    ANNOUNCEMENT,
    ADMIN_ALERT,
    GENERAL
}

/**
 * Deep-link destinations when tapping an OS notification or an in-app notification row.
 */
enum class KbNotificationTargetType {
    BILL_DETAIL,
    BILLS_LIST,
    PAYMENT_HISTORY,
    ADMIN_PAYMENTS,
    RESIDENT_COMPLAINTS,
    ADMIN_COMPLAINTS,
    ANNOUNCEMENTS_FEED,
    INVEST_INQUIRIES,
    HOME
}

/**
 * Persisted in-app notification item displayed in the Notification Center.
 */
data class KbNotificationItem(
    val id: String,
    val title: String,
    val body: String,
    val category: KbNotificationCategory,
    val targetType: KbNotificationTargetType,
    val targetId: String? = null,
    val createdAtMillis: Long,
    val isRead: Boolean = false
)

/**
 * User-configurable notification preferences persisted locally per device.
 */
data class KbNotificationPrefs(
    val enabled: Boolean = true,
    val billsAndDueReminders: Boolean = true,
    val billReminderDaysBefore: Int = 3,
    val payments: Boolean = true,
    val complaints: Boolean = true,
    val announcements: Boolean = true,
    val adminAlerts: Boolean = true
) {
    fun isCategoryEnabled(category: KbNotificationCategory): Boolean {
        if (!enabled) return false
        return when (category) {
            KbNotificationCategory.BILL -> billsAndDueReminders
            KbNotificationCategory.PAYMENT -> payments
            KbNotificationCategory.COMPLAINT -> complaints
            KbNotificationCategory.ANNOUNCEMENT -> announcements
            KbNotificationCategory.ADMIN_ALERT -> adminAlerts
            KbNotificationCategory.GENERAL -> true
        }
    }
}

/**
 * Parsed deep-link payload extracted from a notification intent or inbox item tap.
 */
data class KbNotificationDeepLink(
    val targetType: KbNotificationTargetType,
    val targetId: String? = null,
    val notificationId: String? = null
)

/**
 * Lightweight unpaid-bill snapshot cached locally so daily background bill reminder
 * checks can run offline or on the free Firebase Spark plan.
 */
data class CachedBillReminderInfo(
    val id: String,
    val utilityType: String,
    val billingMonth: String,
    val amountPkr: Double,
    val dueDateMillis: Long,
    val status: String
) {
    companion object {
        fun fromBill(bill: Bill): CachedBillReminderInfo? {
            val id = bill.id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return CachedBillReminderInfo(
                id = id,
                utilityType = bill.utilityType ?: Bill.TYPE_MAINTENANCE,
                billingMonth = bill.billingMonth.orEmpty(),
                amountPkr = bill.amountPkr,
                dueDateMillis = bill.dueDate,
                status = bill.status ?: Bill.STATUS_UNPAID
            )
        }
    }
}

/**
 * Maps FCM `data.type` values to an internal category and deep-link target.
 */
object KbNotificationRouting {

    fun resolveForFcmType(
        rawType: String?,
        targetId: String?,
        isAdmin: Boolean
    ): Pair<KbNotificationTargetType, KbNotificationCategory> {
        val type = rawType?.trim()?.uppercase().orEmpty()
        val hasTargetId = !targetId.isNullOrBlank()
        return when (type) {
            "BILL", "BILL_REMINDER", "BILL_OVERDUE", "BILL_UPDATED" -> {
                val target = if (hasTargetId && !isAdmin) {
                    KbNotificationTargetType.BILL_DETAIL
                } else {
                    KbNotificationTargetType.BILLS_LIST
                }
                target to KbNotificationCategory.BILL
            }
            "PAYMENT_REVIEWED" -> KbNotificationTargetType.PAYMENT_HISTORY to KbNotificationCategory.PAYMENT
            "PAYMENT_SUBMITTED" -> KbNotificationTargetType.ADMIN_PAYMENTS to KbNotificationCategory.ADMIN_ALERT
            "COMPLAINT" -> KbNotificationTargetType.RESIDENT_COMPLAINTS to KbNotificationCategory.COMPLAINT
            "COMPLAINT_SUBMITTED" -> KbNotificationTargetType.ADMIN_COMPLAINTS to KbNotificationCategory.ADMIN_ALERT
            "ANNOUNCEMENT" -> {
                val target = if (isAdmin) {
                    KbNotificationTargetType.ANNOUNCEMENTS_FEED
                } else {
                    KbNotificationTargetType.HOME
                }
                target to KbNotificationCategory.ANNOUNCEMENT
            }
            "LISTING_INQUIRY" -> KbNotificationTargetType.INVEST_INQUIRIES to KbNotificationCategory.ADMIN_ALERT
            else -> KbNotificationTargetType.HOME to KbNotificationCategory.GENERAL
        }
    }

    fun buildDeterministicEventKey(data: Map<String, String>): String? {
        val type = data["type"]?.trim()?.uppercase().orEmpty()
        return when (type) {
            "BILL" -> data["billId"]?.takeIf { it.isNotBlank() }?.let { "bill_new_$it" }
            "BILL_REMINDER" -> data["billId"]?.takeIf { it.isNotBlank() }?.let { "bill_due_3d_$it" }
            "BILL_OVERDUE" -> data["billId"]?.takeIf { it.isNotBlank() }?.let { "bill_overdue_$it" }
            "PAYMENT_REVIEWED" -> {
                val paymentId = data["paymentId"]?.takeIf { it.isNotBlank() }
                val status = data["status"]?.takeIf { it.isNotBlank() }
                if (paymentId != null && status != null) "payment_${paymentId}_$status" else null
            }
            "PAYMENT_SUBMITTED" -> data["paymentId"]?.takeIf { it.isNotBlank() }?.let { "admin_payment_$it" }
            "COMPLAINT" -> {
                val complaintId = data["complaintId"]?.takeIf { it.isNotBlank() }
                val status = data["status"]?.takeIf { it.isNotBlank() }
                if (complaintId != null && status != null) "complaint_${complaintId}_$status" else null
            }
            "COMPLAINT_SUBMITTED" -> data["complaintId"]?.takeIf { it.isNotBlank() }?.let { "admin_complaint_$it" }
            "ANNOUNCEMENT" -> data["announcementId"]?.takeIf { it.isNotBlank() }?.let { "announcement_$it" }
            "LISTING_INQUIRY" -> data["inquiryId"]?.takeIf { it.isNotBlank() }?.let { "admin_inquiry_$it" }
            else -> null
        }
    }

    fun extractTargetId(data: Map<String, String>): String? {
        return data["billId"]?.takeIf { it.isNotBlank() }
            ?: data["paymentId"]?.takeIf { it.isNotBlank() }
            ?: data["complaintId"]?.takeIf { it.isNotBlank() }
            ?: data["announcementId"]?.takeIf { it.isNotBlank() }
            ?: data["inquiryId"]?.takeIf { it.isNotBlank() }
            ?: data["listingId"]?.takeIf { it.isNotBlank() }
    }
}
