package com.kbgardens

import com.kbgardens.data.model.Bill
import com.kbgardens.data.model.Payment
import com.kbgardens.data.model.PaymentAccountSettings
import com.kbgardens.data.repo.ImageCompressionHelper
import com.kbgardens.data.repo.PaymentRepository
import com.kbgardens.ui.payments.AdminPaymentSettingsViewModel
import com.kbgardens.ui.payments.AdminPaymentsUiState
import com.kbgardens.ui.payments.AdminPaymentsViewModel
import com.kbgardens.ui.payments.PaymentFormatters
import com.kbgardens.ui.payments.PaymentSettingsFormState
import com.kbgardens.ui.payments.ResidentPaymentsUiState
import com.kbgardens.ui.payments.ResidentPaymentsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for manual payment account settings validation, payment submission validation,
 * admin queue filtering/rejection validation, receipt number formatting, and resident payment history summary.
 */
class PaymentsLogicTest {

    @Test
    fun paymentSettingsValidation_requiresAtLeastOneCompleteChannel() {
        val empty = AdminPaymentSettingsViewModel.validateForm(PaymentSettingsFormState())
        assertNotNull(empty.generalError)

        val partialBank = AdminPaymentSettingsViewModel.validateForm(
            PaymentSettingsFormState(bankName = "HBL")
        )
        assertNotNull(partialBank.bankError)

        val partialWallet = AdminPaymentSettingsViewModel.validateForm(
            PaymentSettingsFormState(walletProvider = "EasyPaisa")
        )
        assertNotNull(partialWallet.walletError)

        val valid = AdminPaymentSettingsViewModel.validateForm(
            PaymentSettingsFormState(
                bankName = "Meezan Bank",
                bankAccountTitle = "KB Gardens",
                bankAccountNumber = "0102030405",
                raastId = "03001234567",
                walletProvider = "EasyPaisa",
                walletNumber = "03001234567"
            )
        )
        assertNull(valid.bankError)
        assertNull(valid.raastError)
        assertNull(valid.walletError)
        assertNull(valid.generalError)
    }

    @Test
    fun manualPaymentFormValidation_requiresTransactionIdAndReceipt() {
        val (tidErr1, receiptErr1) = ResidentPaymentsViewModel.validatePaymentForm("", hasReceipt = false)
        assertNotNull(tidErr1)
        assertNotNull(receiptErr1)

        val (tidErr2, receiptErr2) = ResidentPaymentsViewModel.validatePaymentForm("12", hasReceipt = true)
        assertNotNull(tidErr2)
        assertNull(receiptErr2)

        val (tidErr3, receiptErr3) = ResidentPaymentsViewModel.validatePaymentForm("TID-998877", hasReceipt = true)
        assertNull(tidErr3)
        assertNull(receiptErr3)
    }

    @Test
    fun adminRejectValidation_requiresClearReason() {
        assertNotNull(AdminPaymentsViewModel.validateRejectReason(""))
        assertNotNull(AdminPaymentsViewModel.validateRejectReason("no"))
        assertNull(AdminPaymentsViewModel.validateRejectReason("Receipt image is blurry"))
    }

    @Test
    fun adminPaymentsFilterAndSearch_matchesStatusQueryAndPlot() {
        val p1 = Payment(
            "pay1", "bill1", "st1_p1", "1", "St#1", "u1", "Ali Khan",
            Bill.TYPE_WATER, "2026-12", 1500.0, Payment.METHOD_RAAST, "TID-1111",
            "https://example.com/1.jpg", Payment.STATUS_PENDING, 100L, 0L, null, null, "", null, 0L
        )
        val p2 = Payment(
            "pay2", "bill2", "st2_p4", "4", "St#2", "u2", "Sara Ahmed",
            Bill.TYPE_GAS, "2026-12", 3000.0, Payment.METHOD_BANK_TRANSFER, "TID-2222",
            "https://example.com/2.jpg", Payment.STATUS_APPROVED, 200L, 250L, "admin1", "Admin", "", "KBG-20261212-PAY200", 250L
        )
        val p3 = Payment(
            "pay3", "bill3", "st1_p1", "1", "St#1", "u1", "Ali Khan",
            Bill.TYPE_ELECTRICITY, "2026-11", 4200.0, Payment.METHOD_MOBILE_WALLET, "TID-3333",
            "https://example.com/3.jpg", Payment.STATUS_REJECTED, 300L, 350L, "admin1", "Admin", "Amount mismatch", null, 0L
        )
        val all = listOf(p1, p2, p3)

        val pending = AdminPaymentsViewModel.filterPayments(all, Payment.STATUS_PENDING, "")
        assertEquals(listOf(p1), pending)

        val byTid = AdminPaymentsViewModel.filterPayments(all, AdminPaymentsUiState.FILTER_ALL, "2222")
        assertEquals(listOf(p2), byTid)

        val byPlot = AdminPaymentsViewModel.filterPayments(all, AdminPaymentsUiState.FILTER_ALL, "", plotIdFilter = "st1_p1")
        assertEquals(listOf(p3, p1), byPlot)
    }

    @Test
    fun residentHistorySummaryAndBillMatching_calculatesCorrectly() {
        val bill1 = Bill("b1", "st1_p1", "1", "St#1", "u1", Bill.TYPE_WATER, "2026-12", 1200.0, 1000L, Bill.STATUS_UNPAID, 1L, 0L, "")
        val pRejected = Payment(
            "payOld", "b1", "st1_p1", "1", "St#1", "u1", "Ali",
            Bill.TYPE_WATER, "2026-12", 1200.0, Payment.METHOD_RAAST, "TID-001",
            "url", Payment.STATUS_REJECTED, 100L, 120L, "admin1", "Admin", "Wrong TID", null, 0L
        )
        val pApproved = Payment(
            "payOk", "b2", "st1_p1", "1", "St#1", "u1", "Ali",
            Bill.TYPE_MAINTENANCE, "2026-11", 2500.0, Payment.METHOD_BANK_TRANSFER, "TID-002",
            "url2", Payment.STATUS_APPROVED, 200L, 220L, "admin1", "Admin", "", "KBG-20261212-PAYOK0", 220L
        )
        val pPending = Payment(
            "payPend", "b3", "st1_p1", "1", "St#1", "u1", "Ali",
            Bill.TYPE_GAS, "2026-12", 1800.0, Payment.METHOD_MOBILE_WALLET, "TID-003",
            "url3", Payment.STATUS_PENDING, 300L, 0L, null, null, "", null, 0L
        )
        val payments = listOf(pRejected, pApproved, pPending)

        val summary = ResidentPaymentsViewModel.computeSummary(payments)
        assertEquals(2500.0, summary.totalApprovedPkr, 0.01)
        assertEquals(1, summary.approvedCount)
        assertEquals(1, summary.pendingCount)
        assertEquals(1, summary.rejectedCount)

        assertEquals(listOf(pPending, pApproved, pRejected), ResidentPaymentsViewModel.filterHistory(payments, ResidentPaymentsUiState.FILTER_ALL))
        assertEquals(listOf(pApproved), ResidentPaymentsViewModel.filterHistory(payments, Payment.STATUS_APPROVED))
        assertEquals(pRejected, PaymentFormatters.latestRejectedPaymentForBill(payments, bill1))
    }

    @Test
    fun receiptNumberAndSettingsHelpers_formatAsExpected() {
        val receiptNo = PaymentRepository.buildReceiptNumber("ab12cd34ef", 1_797_120_000_000L)
        assertTrue(receiptNo.startsWith("KBG-"))
        assertTrue(receiptNo.endsWith("-AB12CD"))

        val emptySettings = PaymentAccountSettings()
        assertFalse(PaymentFormatters.hasAnyConfiguredAccount(emptySettings))

        val raastOnly = PaymentAccountSettings().apply { raastId = "03001112233" }
        assertTrue(PaymentFormatters.hasAnyConfiguredAccount(raastOnly))
        assertEquals(
            Payment.METHOD_RAAST,
            ResidentPaymentsViewModel.resolvePreferredMethod(raastOnly, Payment.METHOD_BANK_TRANSFER)
        )
    }

    @Test
    fun gatewayPaidAndFailedStatuses_areHandledInFormattersAndSummary() {
        val gatewayPaid = Payment(
            "gw1", "bill_gw1", "st1_p1", "1", "St#1", "u1", "Ali",
            Bill.TYPE_WATER, "2026-12", 1800.0, Payment.METHOD_GATEWAY, "KBG-GW-1",
            null, Payment.STATUS_PAID, 100L, 110L, "GATEWAY_WEBHOOK", "HOSTED_GATEWAY",
            "", "KBG-20261212-GW1000", 110L
        )
        val gatewayFailed = Payment(
            "gw2", "bill_gw2", "st1_p1", "1", "St#1", "u1", "Ali",
            Bill.TYPE_GAS, "2026-12", 2200.0, Payment.METHOD_GATEWAY, "KBG-GW-2",
            null, Payment.STATUS_FAILED, 200L, 210L, "GATEWAY_WEBHOOK", "HOSTED_GATEWAY",
            "Cancelled by user", null, 0L
        )

        assertTrue(PaymentFormatters.isSettled(gatewayPaid))
        assertFalse(PaymentFormatters.isSettled(gatewayFailed))
        assertEquals(gatewayPaid, PaymentFormatters.approvedPaymentForBill(listOf(gatewayPaid, gatewayFailed), "bill_gw1"))
        assertEquals("Online Gateway", PaymentFormatters.methodDisplayName(Payment.METHOD_GATEWAY))

        val summary = ResidentPaymentsViewModel.computeSummary(listOf(gatewayPaid, gatewayFailed))
        assertEquals(1800.0, summary.totalApprovedPkr, 0.01)
        assertEquals(1, summary.approvedCount)
        assertEquals(0, summary.pendingCount)
        assertEquals(1, summary.rejectedCount)
    }

    @Test
    fun gatewayServerUrlValidation_acceptsHttpsOrBlankAndRejectsInsecureHttp() {
        val validHttps = AdminPaymentSettingsViewModel.validateForm(
            PaymentSettingsFormState(gatewayServerUrl = "https://kb-gardens-pay.onrender.com/")
        )
        assertNull(validHttps.gatewayServerUrlError)
        assertNull(validHttps.generalError)
        assertEquals(
            "https://kb-gardens-pay.onrender.com",
            AdminPaymentSettingsViewModel.toModel(validHttps).gatewayServerUrl
        )

        val invalidHttp = AdminPaymentSettingsViewModel.validateForm(
            PaymentSettingsFormState(
                raastId = "03001234567",
                gatewayServerUrl = "http://example.com/pay"
            )
        )
        assertNotNull(invalidHttp.gatewayServerUrlError)

        val localEmulator = AdminPaymentSettingsViewModel.validateForm(
            PaymentSettingsFormState(gatewayServerUrl = "http://10.0.2.2:8080")
        )
        assertNull(localEmulator.gatewayServerUrlError)
        assertEquals(
            "https://kb-gardens-safepay.onrender.com",
            PaymentRepository.normalizeBaseUrl("https://kb-gardens-safepay.onrender.com/health/")
        )
    }

    @Test
    fun imageCompressionHelper_encodesFirestoreJpegDataUri() {
        val sampleBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02, 0xFF.toByte(), 0xD9.toByte())
        val dataUri = ImageCompressionHelper.encodeJpegDataUri(sampleBytes)
        assertTrue(dataUri.startsWith("data:image/jpeg;base64,"))
        assertTrue(dataUri.length > "data:image/jpeg;base64,".length)
    }
}
