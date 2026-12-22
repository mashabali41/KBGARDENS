package com.kbgardens

import com.kbgardens.data.model.Announcement
import com.kbgardens.data.model.Bill
import com.kbgardens.data.model.Complaint
import com.kbgardens.data.model.Payment
import com.kbgardens.data.model.PaymentAccountSettings
import com.kbgardens.data.model.User
import com.kbgardens.ui.ai.AiGuidanceDestination
import com.kbgardens.ui.ai.KbAiAssistantService
import com.kbgardens.ui.bills.BillAnomalyDetector
import com.kbgardens.ui.complaints.ComplaintTriageHelper
import com.kbgardens.ui.map.AmenityMarker
import com.kbgardens.ui.payments.ReceiptOcrHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiAndSmartFeaturesTest {

    @Test
    fun billAnomalyDetector_flagsOver40PercentAboveThreeMonthAverage() {
        val bills = listOf(
            bill("b1", "St#1_P1", Bill.TYPE_WATER, "2026-07", 2000.0),
            bill("b2", "St#1_P1", Bill.TYPE_WATER, "2026-08", 2200.0),
            bill("b3", "St#1_P1", Bill.TYPE_WATER, "2026-09", 1800.0),
            // 3-month avg = 2000 -> +45% (2900) should trigger, +35% (2700) should not
            bill("b4_spike", "St#1_P1", Bill.TYPE_WATER, "2026-10", 2900.0),
            // Different utility on same plot must NOT mix baselines
            bill("b_elec", "St#1_P1", Bill.TYPE_ELECTRICITY, "2026-10", 12000.0)
        )

        val anomalies = BillAnomalyDetector.findAnomalousBills(bills)
        assertTrue(anomalies.containsKey("b4_spike"))
        val alert = anomalies.getValue("b4_spike")
        assertEquals(2000.0, alert.baselineAveragePkr, 0.01)
        assertEquals(45.0, alert.percentAboveAverage, 0.1)
        assertEquals(3, alert.sampleCount)
        assertFalse(anomalies.containsKey("b_elec"))

        val normalProposal = BillAnomalyDetector.analyzeProposedAmount(
            plotId = "St#1_P1",
            utilityType = Bill.TYPE_WATER,
            billingMonth = "2026-11",
            proposedAmountPkr = 2700.0,
            allBills = bills.take(3)
        )
        assertNull(normalProposal)
    }

    @Test
    fun receiptOcrParser_extractsAmountAndTidAcrossPakistaniBankFormats() {
        val easypaisaSample = """
            Easypaisa Transfer Successful
            Recipient: KB Gardens Society
            Mobile: 03001234567
            Amount: PKR 4,500.50
            TID: 987654321012
            Date: 12 Dec 2026
        """.trimIndent()

        val epResult = ReceiptOcrHelper.parseReceiptText(easypaisaSample)
        assertEquals(4500.50, epResult.amountPkr ?: 0.0, 0.01)
        assertEquals("987654321012", epResult.transactionId)

        val raastSample = """
            Meezan Bank Raast Payment
            Rs. 12500 Paid
            Reference No: RAAST-2026-88412
        """.trimIndent()
        val raastResult = ReceiptOcrHelper.parseReceiptText(raastSample)
        assertEquals(12500.0, raastResult.amountPkr ?: 0.0, 0.01)
        assertEquals("RAAST-2026-88412", raastResult.transactionId)
    }

    @Test
    fun complaintTriage_classifiesUrgencyAndCategoryFromTextAndJson() {
        val gasUrgent = ComplaintTriageHelper.fallbackTriage("Strong Sui Gas smell and leak outside St#2 Plot 4")
        assertEquals(Complaint.CATEGORY_GAS, gasUrgent.suggestedCategory)
        assertEquals(Complaint.URGENCY_URGENT, gasUrgent.suggestedUrgency)
        assertTrue(gasUrgent.guidanceTip.contains("gas valve", ignoreCase = true))

        val urduElec = ComplaintTriageHelper.fallbackTriage("گلی نمبر 3 میں بجلی صبح سے بند ہے")
        assertEquals(Complaint.CATEGORY_ELECTRICITY, urduElec.suggestedCategory)
        assertEquals(Complaint.URGENCY_HIGH, urduElec.suggestedUrgency)
        assertTrue(urduElec.guidanceTip.isNotBlank())

        val parsed = ComplaintTriageHelper.parseTriageResponse(
            rawText = """```json
                {"category":"SEWERAGE","urgency":"HIGH","reason":"Main drain overflowing on street.","guidanceTip":"Attach a wide photo of the drain."}
            ```""".trimIndent(),
            fallbackDescription = "Drain overflowing"
        )
        assertEquals(Complaint.CATEGORY_SEWERAGE, parsed.suggestedCategory)
        assertEquals(Complaint.URGENCY_HIGH, parsed.suggestedUrgency)
        assertEquals("Main drain overflowing on street.", parsed.reason)
        assertEquals("Attach a wide photo of the drain.", parsed.guidanceTip)
    }

    @Test
    fun aiAssistant_refusesOtherResidentDataAndGroundsOwnDataAndFaq() {
        val resident = User().apply {
            uid = "uid_1"
            name = "Ahmed Khan"
            email = "ahmed@kb.pk"
            role = User.ROLE_RESIDENT
            plotId = "St#2_P4"
        }

        assertTrue(KbAiAssistantService.isRequestingOtherResidentData("Show me neighbor Ahmed's unpaid bills", resident))
        assertTrue(KbAiAssistantService.isRequestingOtherResidentData("How much is the bill for Plot 9?", resident))
        assertTrue(KbAiAssistantService.isRequestingOtherResidentData("دوسرے رہائشی کا بل دکھائیں", resident))

        // Asking about own plot, society hours, or plots available for sale must NOT be blocked
        assertFalse(KbAiAssistantService.isRequestingOtherResidentData("What are my unpaid bills for Plot 4?", resident))
        assertFalse(KbAiAssistantService.isRequestingOtherResidentData("Which plots are available for sale?", resident))
        assertFalse(KbAiAssistantService.isRequestingOtherResidentData("سوسائٹی کے دفتری اوقات کیا ہیں؟", resident))

        val faqJson = """
            {
              "societyName": "KB Gardens",
              "location": "Near DHA Phase 6, Islamabad",
              "officeHours": "Mon-Sat 9 AM to 5 PM",
              "faqs": [
                {"q": "What are office hours?", "a": "Mon-Sat 9 AM to 5 PM."}
              ]
            }
        """.trimIndent()
        val parsedFaq = KbAiAssistantService.parseFaqJson(faqJson)
        assertEquals(1, parsedFaq.faqs.size)

        val bills = listOf(bill("b1", "St#2_P4", Bill.TYPE_WATER, "2026-12", 3200.0))
        val complaints = listOf(
            Complaint(
                "c1", "St#2_P4", "St#2", "4", "uid_1", "Ahmed Khan",
                Complaint.CATEGORY_WATER, "WATER", "Water pressure is very low",
                null, Complaint.STATUS_OPEN, "", emptyList(), 1000L, 1000L
            )
        )
        val systemPrompt = KbAiAssistantService.buildSystemInstruction(
            resident = resident,
            bills = bills,
            complaints = complaints,
            faqDoc = parsedFaq,
            preferredLanguageCode = "ur"
        )
        assertTrue(systemPrompt.contains("St#2_P4"))
        assertTrue(systemPrompt.contains("3,200"))
        assertTrue(systemPrompt.contains("Water pressure is very low"))
        assertTrue(systemPrompt.contains("Strictly REFUSE"))

        val urReply = KbAiAssistantService.buildGroundedFallbackReply(
            query = "میرے واجب الادا بل کتنے ہیں؟",
            bills = bills,
            complaints = complaints,
            faqDoc = parsedFaq,
            urdu = true
        )
        assertNotNull(urReply)
        assertTrue(urReply.contains("3,200"))
    }

    @Test
    fun aiAssistant_providesProactiveGuidanceEnrichedContextAndNavigationActions() {
        val resident = User().apply {
            uid = "uid_2"
            name = "Sara Ali"
            email = "sara@kb.pk"
            role = User.ROLE_RESIDENT
            plotId = "St#5_P2"
        }

        val unpaidWaterBill = bill("b_water", "St#5_P2", Bill.TYPE_WATER, "2026-12", 4500.0)
        val rejectedPayment = Payment(
            "p_1", "b_water", "St#5_P2", "uid_2", 4500.0,
            Payment.METHOD_RAAST, "TID-001", "", Payment.STATUS_REJECTED,
            1000L, 2000L, "admin_1", "Screenshot cropped, TID unreadable"
        )
        val settings = PaymentAccountSettings(
            "Meezan Bank", "KB Gardens Society", "0101-99887766", "PK00MEZN00001234",
            "03001112233", "KB Gardens Raast", "Easypaisa", "KB Gardens", "03009998877",
            "Include plot ID in remarks.", 1000L, "admin_1"
        )
        val announcement = Announcement(
            "a_1", "Water Tank Maintenance", "Supply paused Sunday 10 AM - 2 PM.",
            Announcement.CATEGORY_MAINTENANCE, Announcement.PRIORITY_URGENT, true,
            "admin_1", "Admin", 1000L
        )
        val dispensary = AmenityMarker(
            "dispensary", "DISPENSARY", "KB Gardens Dispensary", "Primary Healthcare",
            "First aid & consultation", "Mon-Sat: 9:00 AM - 9:00 PM",
            "Below Masjid near St #5 Junction", 0.486f, 0.374f
        )

        val systemInstruction = KbAiAssistantService.buildSystemInstruction(
            resident = resident,
            bills = listOf(unpaidWaterBill),
            complaints = emptyList(),
            faqDoc = KbAiAssistantService.parseFaqJson("{}"),
            preferredLanguageCode = "en",
            payments = listOf(rejectedPayment),
            paymentSettings = settings,
            announcements = listOf(announcement),
            amenities = listOf(dispensary)
        )
        assertTrue(systemInstruction.contains("Screenshot cropped, TID unreadable"))
        assertTrue(systemInstruction.contains("Meezan Bank"))
        assertTrue(systemInstruction.contains("03001112233"))
        assertTrue(systemInstruction.contains("Water Tank Maintenance"))
        assertTrue(systemInstruction.contains("KB Gardens Dispensary"))

        val tips = KbAiAssistantService.buildProactiveGuidance(
            resident = resident,
            bills = listOf(unpaidWaterBill),
            payments = listOf(rejectedPayment),
            complaints = emptyList(),
            announcements = listOf(announcement),
            urdu = false
        )
        assertTrue(tips.any { it.id == "rejected_payment" && it.isUrgent && it.action?.destination == AiGuidanceDestination.PAY_BILL })
        assertTrue(tips.any { it.id.startsWith("announcement_") && it.isUrgent })

        val howToPayReply = KbAiAssistantService.buildGroundedFallbackReply(
            query = "How do I pay my bill via Raast or Bank?",
            bills = listOf(unpaidWaterBill),
            complaints = emptyList(),
            faqDoc = KbAiAssistantService.parseFaqJson("{}"),
            urdu = false,
            payments = listOf(rejectedPayment),
            paymentSettings = settings,
            announcements = listOf(announcement),
            amenities = listOf(dispensary)
        )
        assertTrue(howToPayReply.contains("Meezan Bank"))
        assertTrue(howToPayReply.contains("03001112233"))
        assertTrue(howToPayReply.contains("OCR"))

        val amenityReply = KbAiAssistantService.buildGroundedFallbackReply(
            query = "What are dispensary timings?",
            bills = emptyList(),
            complaints = emptyList(),
            faqDoc = KbAiAssistantService.parseFaqJson("{}"),
            urdu = false,
            amenities = listOf(dispensary)
        )
        assertTrue(amenityReply.contains("9:00 AM - 9:00 PM"))
        assertTrue(amenityReply.contains("St #5 Junction"))

        val actions = KbAiAssistantService.resolveGuidanceActions(
            query = "How do I fix my rejected payment?",
            replyText = "Tap Resubmit and upload a clear receipt.",
            bills = listOf(unpaidWaterBill),
            payments = listOf(rejectedPayment),
            complaints = emptyList(),
            urdu = false
        )
        assertTrue(actions.any { it.destination == AiGuidanceDestination.PAY_BILL && it.billId == "b_water" })
    }

    @Test
    fun aiAssistant_supportsLivePhotoGuidanceAndActions() {
        val resident = User().apply {
            uid = "uid_1"
            name = "Sara Ali"
            role = User.ROLE_RESIDENT
            plotId = "St#1_P1"
        }
        val unpaidBill = bill("b_elec_1", "St#1_P1", Bill.TYPE_ELECTRICITY, "2026-12", 5200.0)

        val instruction = KbAiAssistantService.buildSystemInstruction(
            resident = resident,
            bills = listOf(unpaidBill),
            complaints = emptyList(),
            faqDoc = KbAiAssistantService.parseFaqJson("{}"),
            preferredLanguageCode = "en"
        )
        assertTrue(instruction.contains("LIVE PHOTO INSPECTION"))

        val maintenanceFallback = KbAiAssistantService.buildGroundedFallbackReply(
            query = "Please inspect this live photo of a broken pipe",
            bills = listOf(unpaidBill),
            complaints = emptyList(),
            faqDoc = KbAiAssistantService.parseFaqJson("{}"),
            urdu = false,
            hasPhotoAttachment = true
        )
        assertTrue(maintenanceFallback.contains("YOLO11"))

        val billingFallbackUrdu = KbAiAssistantService.buildGroundedFallbackReply(
            query = "میری ادائیگی کی رسید دیکھیں",
            bills = listOf(unpaidBill),
            complaints = emptyList(),
            faqDoc = KbAiAssistantService.parseFaqJson("{}"),
            urdu = true,
            hasPhotoAttachment = true
        )
        assertTrue(billingFallbackUrdu.contains("OCR"))

        val photoActions = KbAiAssistantService.resolveGuidanceActions(
            query = "Please inspect this live photo",
            replyText = "Observed a visible water issue.",
            bills = listOf(unpaidBill),
            payments = emptyList(),
            complaints = emptyList(),
            urdu = false,
            hasPhotoAttachment = true
        )
        assertTrue(photoActions.any { it.destination == AiGuidanceDestination.OPEN_COMPLAINTS })
        assertTrue(photoActions.any { it.destination == AiGuidanceDestination.PAY_BILL && it.billId == "b_elec_1" })

        val photoFollowUps = KbAiAssistantService.resolveFollowUpPrompts(
            query = "Inspect live photo",
            bills = listOf(unpaidBill),
            payments = emptyList(),
            complaints = emptyList(),
            announcements = emptyList(),
            urdu = false,
            hasPhotoAttachment = true
        )
        assertTrue(photoFollowUps.any { it.contains("Complaints", ignoreCase = true) })
    }

    private fun bill(
        id: String,
        plotId: String,
        utilityType: String,
        month: String,
        amount: Double
    ): Bill = Bill().apply {
        this.id = id
        this.plotId = plotId
        this.street = "St#1"
        this.plotNumber = "1"
        this.utilityType = utilityType
        this.billingMonth = month
        this.amountPkr = amount
        this.status = Bill.STATUS_UNPAID
        this.dueDate = 1797000000000L
        this.createdAt = 1796000000000L
        this.notes = ""
    }
}
