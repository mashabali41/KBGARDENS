package com.kbgardens

import com.kbgardens.data.model.Announcement
import com.kbgardens.data.model.Bill
import com.kbgardens.data.model.Complaint
import com.kbgardens.data.model.ListingInquiry
import com.kbgardens.data.model.Payment
import com.kbgardens.notifications.CachedBillReminderInfo
import com.kbgardens.notifications.KbNotificationCategory
import com.kbgardens.notifications.KbNotificationEvaluator
import com.kbgardens.notifications.KbNotificationFilter
import com.kbgardens.notifications.KbNotificationItem
import com.kbgardens.notifications.KbNotificationPrefs
import com.kbgardens.notifications.KbNotificationRouting
import com.kbgardens.notifications.KbNotificationTargetType
import com.kbgardens.notifications.NotificationsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar
import java.util.TimeZone

class NotificationsLogicTest {

    private val dayMs = 24L * 60L * 60L * 1000L

    private fun utcMidnight(year: Int, monthZeroBased: Int, day: Int): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, monthZeroBased, day, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun resolveResFile(relativePath: String): File? {
        return listOf(
            File("src/main/res/$relativePath"),
            File("app/src/main/res/$relativePath")
        ).firstOrNull { it.exists() }
    }

    @Test
    fun evaluateBillDueReminders_coversUpcomingTomorrowTodayAndOverdueWithDeduplication() {
        val today = utcMidnight(2026, Calendar.DECEMBER, 18)
        val bills = listOf(
            CachedBillReminderInfo("b_due3", Bill.TYPE_WATER, "2026-12", 2500.0, today + 3 * dayMs, Bill.STATUS_UNPAID),
            CachedBillReminderInfo("b_due1", Bill.TYPE_GAS, "2026-12", 3200.0, today + dayMs, Bill.STATUS_UNPAID),
            CachedBillReminderInfo("b_today", Bill.TYPE_ELECTRICITY, "2026-12", 8500.0, today, Bill.STATUS_UNPAID),
            CachedBillReminderInfo("b_over", Bill.TYPE_MAINTENANCE, "2026-11", 4000.0, today - 2 * dayMs, Bill.STATUS_UNPAID),
            CachedBillReminderInfo("b_far", Bill.TYPE_WATER, "2026-12", 1500.0, today + 10 * dayMs, Bill.STATUS_UNPAID),
            CachedBillReminderInfo("b_paid", Bill.TYPE_WATER, "2026-11", 1500.0, today - dayMs, Bill.STATUS_PAID)
        )

        val firstPass = KbNotificationEvaluator.evaluateBillDueReminders(
            bills = bills,
            nowMillis = today + 9 * 60 * 60 * 1000L,
            leadDays = 3,
            notifiedKeys = emptySet()
        )

        assertEquals(4, firstPass.size)
        val byId = firstPass.associateBy { it.item.targetId }
        assertEquals("Bill Due in 3 Days", byId["b_due3"]?.item?.title)
        assertEquals("Gas Bill Due Tomorrow", byId["b_due1"]?.item?.title)
        assertEquals("Electricity Bill Due Today", byId["b_today"]?.item?.title)
        assertEquals("Overdue Maintenance Bill", byId["b_over"]?.item?.title)
        assertTrue(byId["b_over"]?.item?.body?.contains("2 day(s) overdue") == true)
        assertEquals(KbNotificationTargetType.BILL_DETAIL, byId["b_due3"]?.item?.targetType)

        // Same day re-run should suppress duplicates
        val keys = firstPass.map { it.eventKey }.toSet()
        val sameDayRepeat = KbNotificationEvaluator.evaluateBillDueReminders(
            bills = bills,
            nowMillis = today + 18 * 60 * 60 * 1000L,
            leadDays = 3,
            notifiedKeys = keys
        )
        assertTrue(sameDayRepeat.isEmpty())

        // Next day: overdue bill triggers a fresh daily reminder; due-today becomes overdue
        val nextDay = KbNotificationEvaluator.evaluateBillDueReminders(
            bills = listOf(bills[3]),
            nowMillis = today + dayMs,
            leadDays = 3,
            notifiedKeys = keys
        )
        assertEquals(1, nextDay.size)
        assertTrue(nextDay.first().item.body.contains("3 day(s) overdue"))
    }

    @Test
    fun evaluateNewBills_respectsBaselineAndUnpaidStatus() {
        val bill = Bill(
            "bill_1", "st1_p4", "4", "St#1", "u1",
            Bill.TYPE_ELECTRICITY, "2026-12", 5400.0, utcMidnight(2026, Calendar.DECEMBER, 25),
            Bill.STATUS_UNPAID, 1000L, 0L, ""
        )
        val paidBill = Bill(
            "bill_2", "st1_p4", "4", "St#1", "u1",
            Bill.TYPE_WATER, "2026-12", 1200.0, utcMidnight(2026, Calendar.DECEMBER, 25),
            Bill.STATUS_PAID, 1000L, 2000L, ""
        )

        assertTrue(
            KbNotificationEvaluator.evaluateNewBills(
                bills = listOf(bill),
                baselineInitialized = false,
                seenBillIds = emptySet(),
                notifiedKeys = emptySet(),
                nowMillis = 5000L
            ).isEmpty()
        )

        val evaluated = KbNotificationEvaluator.evaluateNewBills(
            bills = listOf(bill, paidBill),
            baselineInitialized = true,
            seenBillIds = emptySet(),
            notifiedKeys = emptySet(),
            nowMillis = 5000L
        )
        assertEquals(1, evaluated.size)
        assertEquals("New Electricity Bill", evaluated.first().item.title)
        assertEquals("bill_1", evaluated.first().item.targetId)
    }

    @Test
    fun evaluatePaymentsComplaintsAndAnnouncements_produceExpectedItems() {
        val paymentApproved = Payment().apply {
            id = "pay_1"
            billId = "bill_1"
            utilityType = Bill.TYPE_WATER
            amountPkr = 2000.0
            status = Payment.STATUS_APPROVED
            receiptNumber = "KBG-101"
            reviewedAt = 9000L
        }
        val paymentRejected = Payment().apply {
            id = "pay_2"
            billId = "bill_2"
            utilityType = Bill.TYPE_GAS
            amountPkr = 3000.0
            status = Payment.STATUS_REJECTED
            rejectionReason = "Blurry slip"
            reviewedAt = 9100L
        }

        val paymentAlerts = KbNotificationEvaluator.evaluateResidentPaymentUpdates(
            payments = listOf(paymentApproved, paymentRejected),
            baselineInitialized = true,
            previousStatuses = mapOf("pay_1" to Payment.STATUS_PENDING, "pay_2" to Payment.STATUS_PENDING),
            notifiedKeys = emptySet(),
            nowMillis = 9500L
        )
        assertEquals(2, paymentAlerts.size)
        assertEquals("Payment Approved", paymentAlerts[0].item.title)
        assertTrue(paymentAlerts[0].item.body.contains("KBG-101"))
        assertEquals("Payment Rejected", paymentAlerts[1].item.title)
        assertTrue(paymentAlerts[1].item.body.contains("Blurry slip"))

        val complaint = Complaint().apply {
            id = "comp_1"
            category = Complaint.CATEGORY_ELECTRICITY
            status = Complaint.STATUS_RESOLVED
            adminRemarks = "Streetlight fuse replaced."
            updatedAt = 9900L
        }
        val complaintAlerts = KbNotificationEvaluator.evaluateResidentComplaintUpdates(
            complaints = listOf(complaint),
            baselineInitialized = true,
            previousStatuses = mapOf("comp_1" to Complaint.STATUS_IN_PROGRESS),
            notifiedKeys = emptySet(),
            nowMillis = 9950L
        )
        assertEquals(1, complaintAlerts.size)
        assertEquals("Complaint RESOLVED", complaintAlerts.first().item.title)
        assertEquals("Streetlight fuse replaced.", complaintAlerts.first().item.body)

        val urgentNotice = Announcement(
            "ann_1", "Water Tank Maintenance", "Supply off 2-5 PM",
            Announcement.CATEGORY_MAINTENANCE, Announcement.PRIORITY_URGENT, false, "admin_1", "Admin", 10_000L
        )
        val residentNotices = KbNotificationEvaluator.evaluateAnnouncements(
            announcements = listOf(urgentNotice),
            baselineInitialized = true,
            seenIds = emptySet(),
            notifiedKeys = emptySet(),
            isAdmin = false,
            nowMillis = 10_100L
        )
        assertEquals(1, residentNotices.size)
        assertEquals("[URGENT] Water Tank Maintenance", residentNotices.first().item.title)
        assertEquals(KbNotificationTargetType.HOME, residentNotices.first().item.targetType)
    }

    @Test
    fun evaluateAdminAlerts_detectsPaymentsComplaintsAndInquiries() {
        val pendingPayment = Payment().apply {
            id = "p_admin"
            street = "St#3"
            plotNumber = "7"
            utilityType = Bill.TYPE_MAINTENANCE
            amountPkr = 3500.0
            status = Payment.STATUS_PENDING
            submittedAt = 12_000L
        }
        val openComplaint = Complaint().apply {
            id = "c_admin"
            street = "St#5"
            plotNumber = "2"
            category = Complaint.CATEGORY_WATER
            urgency = Complaint.URGENCY_HIGH
            description = "Pipe leaking near gate"
            status = Complaint.STATUS_OPEN
            createdAt = 13_000L
        }
        val newInquiry = ListingInquiry().apply {
            id = "i_admin"
            listingId = "lst_1"
            street = "St#2"
            plotNumber = "9"
            residentName = "Bilal"
            message = "Interested in 5 Marla corner plot"
            status = ListingInquiry.STATUS_NEW
            createdAt = 14_000L
        }

        assertEquals(
            KbNotificationTargetType.ADMIN_PAYMENTS,
            KbNotificationEvaluator.evaluateAdminPendingPayments(
                listOf(pendingPayment), true, emptySet(), emptySet(), 15_000L
            ).single().item.targetType
        )
        assertEquals(
            KbNotificationTargetType.ADMIN_COMPLAINTS,
            KbNotificationEvaluator.evaluateAdminNewComplaints(
                listOf(openComplaint), true, emptySet(), emptySet(), 15_000L
            ).single().item.targetType
        )
        assertEquals(
            KbNotificationTargetType.INVEST_INQUIRIES,
            KbNotificationEvaluator.evaluateAdminNewInquiries(
                listOf(newInquiry), true, emptySet(), emptySet(), 15_000L
            ).single().item.targetType
        )
    }

    @Test
    fun routingPreferencesAndFiltering_behaveAsExpected() {
        val (target, category) = KbNotificationRouting.resolveForFcmType("BILL_REMINDER", "b_12", isAdmin = false)
        assertEquals(KbNotificationTargetType.BILL_DETAIL, target)
        assertEquals(KbNotificationCategory.BILL, category)

        val key = KbNotificationRouting.buildDeterministicEventKey(
            mapOf("type" to "PAYMENT_REVIEWED", "paymentId" to "p9", "status" to "PAID")
        )
        assertEquals("payment_p9_PAID", key)

        val prefs = KbNotificationPrefs(enabled = true, billsAndDueReminders = false, announcements = true)
        assertFalse(prefs.isCategoryEnabled(KbNotificationCategory.BILL))
        assertTrue(prefs.isCategoryEnabled(KbNotificationCategory.ANNOUNCEMENT))

        val items = listOf(
            KbNotificationItem("1", "Bill", "Due", KbNotificationCategory.BILL, KbNotificationTargetType.BILL_DETAIL, "b1", 10L),
            KbNotificationItem("2", "Notice", "Info", KbNotificationCategory.ANNOUNCEMENT, KbNotificationTargetType.HOME, null, 20L)
        )
        assertEquals(1, NotificationsViewModel.applyFilter(items, KbNotificationFilter.BILL).size)
        assertEquals(2, NotificationsViewModel.applyFilter(items, KbNotificationFilter.ALL).size)
    }

    @Test
    fun notificationStringsExistInEnglishAndUrdu() {
        val enStrings = resolveResFile("values/strings.xml")!!.readText()
        val urStrings = resolveResFile("values-ur/strings.xml")!!.readText()

        listOf(
            "notifications_title",
            "notification_settings_title",
            "cd_notifications",
            "mark_all_read",
            "clear_all_notifications",
            "empty_notifications_title",
            "notification_permission_title",
            "allow_notifications"
        ).forEach { key ->
            assertTrue("Missing $key in values/strings.xml", enStrings.contains("name=\"$key\""))
            assertTrue("Missing $key in values-ur/strings.xml", urStrings.contains("name=\"$key\""))
        }
    }
}
