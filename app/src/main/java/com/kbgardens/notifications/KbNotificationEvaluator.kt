package com.kbgardens.notifications

import com.kbgardens.data.model.Announcement
import com.kbgardens.data.model.Bill
import com.kbgardens.data.model.Complaint
import com.kbgardens.data.model.ListingInquiry
import com.kbgardens.data.model.Payment
import com.kbgardens.ui.bills.BillFormatters
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class EvaluatedNotification(
    val eventKey: String,
    val item: KbNotificationItem,
    val showSystemNotification: Boolean = true
)

/**
 * Pure Kotlin notification evaluator converting bills, due dates, payments, complaints,
 * announcements, and admin queues into deduplicated notifications.
 */
object KbNotificationEvaluator {

    private const val DAY_MS = 24L * 60L * 60L * 1000L

    fun evaluateBillDueReminders(
        bills: List<CachedBillReminderInfo>,
        nowMillis: Long,
        leadDays: Int,
        notifiedKeys: Set<String>
    ): List<EvaluatedNotification> {
        val normalizedLead = leadDays.coerceIn(1, 7)
        val todayStartUtc = BillFormatters.todayUtcMidnight(nowMillis)
        val todayIso = formatUtcIsoDate(todayStartUtc)
        val results = mutableListOf<EvaluatedNotification>()

        for (bill in bills) {
            if (bill.status != Bill.STATUS_UNPAID || bill.dueDateMillis <= 0L || bill.id.isBlank()) {
                continue
            }

            val dueDayUtc = utcMidnightOfTimestamp(bill.dueDateMillis)
            val diffDays = ((dueDayUtc - todayStartUtc) / DAY_MS).toInt()
            val utilityName = BillFormatters.utilityDisplayName(bill.utilityType)
            val amountLabel = BillFormatters.formatPkr(bill.amountPkr)
            val monthSuffix = bill.billingMonth.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
            val dueStr = BillFormatters.formatDateUtc(bill.dueDateMillis)

            val (eventKey, title, body) = when {
                diffDays < 0 -> {
                    val overdueDays = -diffDays
                    Triple(
                        "bill_overdue_${bill.id}_$todayIso",
                        "Overdue $utilityName Bill",
                        "$amountLabel$monthSuffix was due on $dueStr ($overdueDays day(s) overdue)."
                    )
                }
                diffDays == 0 -> Triple(
                    "bill_due_today_${bill.id}",
                    "$utilityName Bill Due Today",
                    "Your $utilityName bill ($amountLabel$monthSuffix) is due today."
                )
                diffDays == 1 -> Triple(
                    "bill_due_1d_${bill.id}",
                    "$utilityName Bill Due Tomorrow",
                    "Reminder: Your $utilityName bill ($amountLabel$monthSuffix) is due tomorrow ($dueStr)."
                )
                diffDays in 2..normalizedLead -> Triple(
                    "bill_due_${normalizedLead}d_${bill.id}",
                    "Bill Due in $diffDays Days",
                    "Reminder: Your $utilityName bill ($amountLabel$monthSuffix) is due on $dueStr."
                )
                else -> continue
            }

            if (notifiedKeys.contains(eventKey)) continue

            results.add(
                EvaluatedNotification(
                    eventKey = eventKey,
                    item = KbNotificationItem(
                        id = eventKey,
                        title = title,
                        body = body,
                        category = KbNotificationCategory.BILL,
                        targetType = KbNotificationTargetType.BILL_DETAIL,
                        targetId = bill.id,
                        createdAtMillis = nowMillis
                    )
                )
            )
        }

        return results
    }

    fun evaluateNewBills(
        bills: List<Bill>,
        baselineInitialized: Boolean,
        seenBillIds: Set<String>,
        notifiedKeys: Set<String>,
        nowMillis: Long
    ): List<EvaluatedNotification> {
        if (!baselineInitialized) return emptyList()

        val results = mutableListOf<EvaluatedNotification>()
        for (bill in bills) {
            val id = bill.id?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            if (seenBillIds.contains(id) || bill.status != Bill.STATUS_UNPAID) continue

            val eventKey = "bill_new_$id"
            if (notifiedKeys.contains(eventKey)) continue

            val utilityName = BillFormatters.utilityDisplayName(bill.utilityType)
            val amountLabel = BillFormatters.formatPkr(bill.amountPkr)
            val monthSuffix = bill.billingMonth?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
            val dueStr = BillFormatters.formatDateUtc(bill.dueDate)

            results.add(
                EvaluatedNotification(
                    eventKey = eventKey,
                    item = KbNotificationItem(
                        id = eventKey,
                        title = "New $utilityName Bill",
                        body = "$amountLabel$monthSuffix is due on $dueStr.",
                        category = KbNotificationCategory.BILL,
                        targetType = KbNotificationTargetType.BILL_DETAIL,
                        targetId = id,
                        createdAtMillis = bill.createdAt.takeIf { it > 0L } ?: nowMillis
                    )
                )
            )
        }
        return results
    }

    fun evaluateResidentPaymentUpdates(
        payments: List<Payment>,
        baselineInitialized: Boolean,
        previousStatuses: Map<String, String>,
        notifiedKeys: Set<String>,
        nowMillis: Long
    ): List<EvaluatedNotification> {
        if (!baselineInitialized) return emptyList()

        val results = mutableListOf<EvaluatedNotification>()
        for (payment in payments) {
            val id = payment.id?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val status = payment.status?.trim()?.uppercase().orEmpty()
            if (status !in setOf(Payment.STATUS_APPROVED, Payment.STATUS_PAID, Payment.STATUS_REJECTED, Payment.STATUS_FAILED)) {
                continue
            }
            val prevStatus = previousStatuses[id]?.trim()?.uppercase()
            if (prevStatus == status) continue

            val eventKey = "payment_${id}_$status"
            if (notifiedKeys.contains(eventKey)) continue

            val amountLabel = BillFormatters.formatPkr(payment.amountPkr)
            val utilityName = BillFormatters.utilityDisplayName(payment.utilityType)
            val isSettled = status == Payment.STATUS_APPROVED || status == Payment.STATUS_PAID
            val title = when (status) {
                Payment.STATUS_PAID -> "Online Payment Confirmed"
                Payment.STATUS_APPROVED -> "Payment Approved"
                Payment.STATUS_FAILED -> "Online Payment Failed"
                else -> "Payment Rejected"
            }
            val body = if (isSettled) {
                val receiptSuffix = payment.receiptNumber?.takeIf { it.isNotBlank() }?.let { " (Receipt $it)" }.orEmpty()
                "$amountLabel for $utilityName is now PAID$receiptSuffix."
            } else {
                val reason = payment.rejectionReason?.takeIf { it.isNotBlank() } ?: "Please review and retry."
                val action = if (status == Payment.STATUS_FAILED) "not completed" else "rejected"
                "Your $amountLabel $utilityName payment was $action: $reason"
            }

            results.add(
                EvaluatedNotification(
                    eventKey = eventKey,
                    item = KbNotificationItem(
                        id = eventKey,
                        title = title,
                        body = body,
                        category = KbNotificationCategory.PAYMENT,
                        targetType = KbNotificationTargetType.PAYMENT_HISTORY,
                        targetId = payment.billId?.takeIf { it.isNotBlank() } ?: id,
                        createdAtMillis = payment.reviewedAt.takeIf { it > 0L } ?: nowMillis
                    )
                )
            )
        }
        return results
    }

    fun evaluateResidentComplaintUpdates(
        complaints: List<Complaint>,
        baselineInitialized: Boolean,
        previousStatuses: Map<String, String>,
        notifiedKeys: Set<String>,
        nowMillis: Long
    ): List<EvaluatedNotification> {
        if (!baselineInitialized) return emptyList()

        val results = mutableListOf<EvaluatedNotification>()
        for (complaint in complaints) {
            val id = complaint.id?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val status = complaint.status?.trim()?.uppercase().orEmpty()
            if (status.isEmpty()) continue
            val prevStatus = previousStatuses[id]?.trim()?.uppercase()
            if (prevStatus == status) continue
            if (prevStatus == null && status == Complaint.STATUS_OPEN) continue

            val eventKey = "complaint_${id}_$status"
            if (notifiedKeys.contains(eventKey)) continue

            val categoryName = BillFormatters.utilityDisplayName(complaint.category)
            val remarks = complaint.adminRemarks?.trim().orEmpty()
            val body = if (remarks.isNotEmpty()) {
                remarks
            } else {
                "Your $categoryName complaint is now $status."
            }

            results.add(
                EvaluatedNotification(
                    eventKey = eventKey,
                    item = KbNotificationItem(
                        id = eventKey,
                        title = "Complaint $status",
                        body = body,
                        category = KbNotificationCategory.COMPLAINT,
                        targetType = KbNotificationTargetType.RESIDENT_COMPLAINTS,
                        targetId = id,
                        createdAtMillis = complaint.updatedAt.takeIf { it > 0L } ?: nowMillis
                    )
                )
            )
        }
        return results
    }

    fun evaluateAnnouncements(
        announcements: List<Announcement>,
        baselineInitialized: Boolean,
        seenIds: Set<String>,
        notifiedKeys: Set<String>,
        isAdmin: Boolean,
        nowMillis: Long
    ): List<EvaluatedNotification> {
        if (!baselineInitialized) return emptyList()

        val results = mutableListOf<EvaluatedNotification>()
        for (announcement in announcements) {
            val id = announcement.id?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            if (seenIds.contains(id)) continue

            val eventKey = "announcement_$id"
            if (notifiedKeys.contains(eventKey)) continue

            val priority = announcement.priority?.trim()?.uppercase() ?: Announcement.PRIORITY_NORMAL
            val prefix = when (priority) {
                Announcement.PRIORITY_URGENT -> "[URGENT] "
                Announcement.PRIORITY_IMPORTANT -> "[Important] "
                else -> ""
            }
            val title = "$prefix${announcement.title?.takeIf { it.isNotBlank() } ?: "Society Announcement"}"
            val body = announcement.body?.takeIf { it.isNotBlank() } ?: "Tap to view society notice."

            results.add(
                EvaluatedNotification(
                    eventKey = eventKey,
                    item = KbNotificationItem(
                        id = eventKey,
                        title = title,
                        body = body,
                        category = KbNotificationCategory.ANNOUNCEMENT,
                        targetType = if (isAdmin) {
                            KbNotificationTargetType.ANNOUNCEMENTS_FEED
                        } else {
                            KbNotificationTargetType.HOME
                        },
                        targetId = id,
                        createdAtMillis = announcement.createdAt.takeIf { it > 0L } ?: nowMillis
                    )
                )
            )
        }
        return results
    }

    fun evaluateAdminPendingPayments(
        payments: List<Payment>,
        baselineInitialized: Boolean,
        seenPaymentIds: Set<String>,
        notifiedKeys: Set<String>,
        nowMillis: Long
    ): List<EvaluatedNotification> {
        if (!baselineInitialized) return emptyList()

        val results = mutableListOf<EvaluatedNotification>()
        for (payment in payments) {
            val id = payment.id?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            if (seenPaymentIds.contains(id) || payment.status != Payment.STATUS_PENDING) continue

            val eventKey = "admin_payment_$id"
            if (notifiedKeys.contains(eventKey)) continue

            val plotLabel = formatPlotLabel(payment.street, payment.plotNumber, payment.plotId)
            val amountLabel = BillFormatters.formatPkr(payment.amountPkr)
            val utilityLabel = BillFormatters.utilityDisplayName(payment.utilityType)

            results.add(
                EvaluatedNotification(
                    eventKey = eventKey,
                    item = KbNotificationItem(
                        id = eventKey,
                        title = "New Payment Receipt Submitted",
                        body = "$plotLabel: $amountLabel ($utilityLabel) awaiting verification.",
                        category = KbNotificationCategory.ADMIN_ALERT,
                        targetType = KbNotificationTargetType.ADMIN_PAYMENTS,
                        targetId = id,
                        createdAtMillis = payment.submittedAt.takeIf { it > 0L } ?: nowMillis
                    )
                )
            )
        }
        return results
    }

    fun evaluateAdminNewComplaints(
        complaints: List<Complaint>,
        baselineInitialized: Boolean,
        seenComplaintIds: Set<String>,
        notifiedKeys: Set<String>,
        nowMillis: Long
    ): List<EvaluatedNotification> {
        if (!baselineInitialized) return emptyList()

        val results = mutableListOf<EvaluatedNotification>()
        for (complaint in complaints) {
            val id = complaint.id?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            if (seenComplaintIds.contains(id) || complaint.status != Complaint.STATUS_OPEN) continue

            val eventKey = "admin_complaint_$id"
            if (notifiedKeys.contains(eventKey)) continue

            val plotLabel = formatPlotLabel(complaint.street, complaint.plotNumber, complaint.plotId)
            val categoryLabel = BillFormatters.utilityDisplayName(complaint.category)
            val urgency = complaint.urgency?.takeIf { it.isNotBlank() } ?: Complaint.URGENCY_MEDIUM
            val desc = complaint.description?.trim().orEmpty()

            results.add(
                EvaluatedNotification(
                    eventKey = eventKey,
                    item = KbNotificationItem(
                        id = eventKey,
                        title = "New $categoryLabel Complaint ($urgency)",
                        body = "$plotLabel: ${desc.ifBlank { "New complaint submitted." }}",
                        category = KbNotificationCategory.ADMIN_ALERT,
                        targetType = KbNotificationTargetType.ADMIN_COMPLAINTS,
                        targetId = id,
                        createdAtMillis = complaint.createdAt.takeIf { it > 0L } ?: nowMillis
                    )
                )
            )
        }
        return results
    }

    fun evaluateAdminNewInquiries(
        inquiries: List<ListingInquiry>,
        baselineInitialized: Boolean,
        seenInquiryIds: Set<String>,
        notifiedKeys: Set<String>,
        nowMillis: Long
    ): List<EvaluatedNotification> {
        if (!baselineInitialized) return emptyList()

        val results = mutableListOf<EvaluatedNotification>()
        for (inquiry in inquiries) {
            val id = inquiry.id?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            if (seenInquiryIds.contains(id) || inquiry.status != ListingInquiry.STATUS_NEW) continue

            val eventKey = "admin_inquiry_$id"
            if (notifiedKeys.contains(eventKey)) continue

            val plotLabel = formatPlotLabel(inquiry.street, inquiry.plotNumber, inquiry.plotId)
            val sender = inquiry.residentName?.takeIf { it.isNotBlank() } ?: "Resident"

            results.add(
                EvaluatedNotification(
                    eventKey = eventKey,
                    item = KbNotificationItem(
                        id = eventKey,
                        title = "New Listing Inquiry ($plotLabel)",
                        body = "$sender: ${inquiry.message?.ifBlank { "Interested in listing." } ?: "Interested in listing."}",
                        category = KbNotificationCategory.ADMIN_ALERT,
                        targetType = KbNotificationTargetType.INVEST_INQUIRIES,
                        targetId = inquiry.listingId?.takeIf { it.isNotBlank() } ?: id,
                        createdAtMillis = inquiry.createdAt.takeIf { it > 0L } ?: nowMillis
                    )
                )
            )
        }
        return results
    }

    private fun formatPlotLabel(street: String?, plotNumber: String?, plotId: String?): String {
        val st = street?.trim().orEmpty()
        val num = plotNumber?.trim().orEmpty()
        return if (st.isNotEmpty() && num.isNotEmpty()) {
            "$st Plot $num"
        } else {
            plotId?.takeIf { it.isNotBlank() } ?: "Resident Plot"
        }
    }

    private fun utcMidnightOfTimestamp(millis: Long): Long {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return utcCal.timeInMillis
    }

    private fun formatUtcIsoDate(utcMidnightMillis: Long): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return formatter.format(Date(utcMidnightMillis))
    }
}
