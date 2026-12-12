package com.kbgardens

import com.kbgardens.data.model.Bill
import com.kbgardens.data.model.Complaint
import com.kbgardens.data.model.User
import com.kbgardens.ui.ai.KbAiAssistantService
import com.kbgardens.ui.bills.BillAnomalyDetector
import com.kbgardens.ui.complaints.ComplaintTriageHelper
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

        val urduElec = ComplaintTriageHelper.fallbackTriage("گلی نمبر 3 میں بجلی صبح سے بند ہے")
        assertEquals(Complaint.CATEGORY_ELECTRICITY, urduElec.suggestedCategory)
        assertEquals(Complaint.URGENCY_HIGH, urduElec.suggestedUrgency)

        val parsed = ComplaintTriageHelper.parseTriageResponse(
            rawText = """```json
                {"category":"SEWERAGE","urgency":"HIGH","reason":"Main drain overflowing on street."}
            ```""".trimIndent(),
            fallbackDescription = "Drain overflowing"
        )
        assertEquals(Complaint.CATEGORY_SEWERAGE, parsed.suggestedCategory)
        assertEquals(Complaint.URGENCY_HIGH, parsed.suggestedUrgency)
        assertEquals("Main drain overflowing on street.", parsed.reason)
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
