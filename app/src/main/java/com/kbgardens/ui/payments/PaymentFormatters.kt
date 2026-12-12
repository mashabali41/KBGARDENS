package com.kbgardens.ui.payments

import com.kbgardens.data.model.Bill
import com.kbgardens.data.model.Payment
import com.kbgardens.data.model.PaymentAccountSettings
import com.kbgardens.data.repo.PaymentRepository
import com.kbgardens.ui.bills.BillFormatters
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shared formatting, validation, and status helpers for manual payments and receipts.
 */
object PaymentFormatters {

    val MANUAL_METHODS = listOf(
        Payment.METHOD_BANK_TRANSFER,
        Payment.METHOD_RAAST,
        Payment.METHOD_MOBILE_WALLET
    )

    val PAYMENT_STATUSES = listOf(
        Payment.STATUS_PENDING,
        Payment.STATUS_APPROVED,
        Payment.STATUS_PAID,
        Payment.STATUS_REJECTED,
        Payment.STATUS_FAILED
    )

    fun isSettled(payment: Payment): Boolean =
        payment.status == Payment.STATUS_APPROVED || payment.status == Payment.STATUS_PAID

    fun methodDisplayName(method: String?): String = when (method) {
        Payment.METHOD_BANK_TRANSFER -> "Bank Transfer"
        Payment.METHOD_RAAST -> "Raast"
        Payment.METHOD_MOBILE_WALLET -> "Mobile Wallet"
        Payment.METHOD_GATEWAY -> "Online Gateway"
        else -> method?.takeIf { it.isNotBlank() } ?: "Manual Transfer"
    }

    fun formatDateTimeLocal(millis: Long): String {
        if (millis <= 0L) return "—"
        val formatter = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)
        return formatter.format(Date(millis))
    }

    fun resolveReceiptNumber(payment: Payment): String {
        val existing = payment.receiptNumber?.trim().orEmpty()
        if (existing.isNotEmpty()) return existing
        val id = payment.id?.takeIf { it.isNotBlank() } ?: "RECEIPT"
        val ts = when {
            payment.receiptGeneratedAt > 0L -> payment.receiptGeneratedAt
            payment.reviewedAt > 0L -> payment.reviewedAt
            payment.submittedAt > 0L -> payment.submittedAt
            else -> System.currentTimeMillis()
        }
        return PaymentRepository.buildReceiptNumber(id, ts)
    }

    fun formatPlotDisplay(payment: Payment): String {
        val street = payment.street?.trim().orEmpty()
        val plotNumber = payment.plotNumber?.trim().orEmpty()
        return when {
            street.isNotEmpty() && plotNumber.isNotEmpty() -> "$street • Plot $plotNumber"
            !payment.plotId.isNullOrBlank() -> payment.plotId
            else -> "—"
        }
    }

    fun formatBillLabel(payment: Payment): String {
        val utility = payment.utilityType?.takeIf { it.isNotBlank() }
            ?.let { BillFormatters.utilityDisplayName(it) }
            ?: "Utility"
        val month = payment.billingMonth?.takeIf { it.isNotBlank() }
        return if (month != null) "$utility ($month)" else utility
    }

    fun hasBankDetails(settings: PaymentAccountSettings?): Boolean {
        if (settings == null) return false
        return !settings.bankName.isNullOrBlank() ||
            !settings.bankAccountNumber.isNullOrBlank() ||
            !settings.bankIban.isNullOrBlank()
    }

    fun hasRaastDetails(settings: PaymentAccountSettings?): Boolean {
        if (settings == null) return false
        return !settings.raastId.isNullOrBlank()
    }

    fun hasWalletDetails(settings: PaymentAccountSettings?): Boolean {
        if (settings == null) return false
        return !settings.walletNumber.isNullOrBlank() ||
            !settings.walletProvider.isNullOrBlank()
    }

    fun hasAnyConfiguredAccount(settings: PaymentAccountSettings?): Boolean {
        return hasBankDetails(settings) || hasRaastDetails(settings) || hasWalletDetails(settings)
    }

    /**
     * Returns the latest payment submission for a specific bill, or null if none.
     */
    fun latestPaymentForBill(payments: List<Payment>, billId: String?): Payment? {
        if (billId.isNullOrBlank()) return null
        return payments
            .filter { it.billId == billId }
            .maxByOrNull { it.submittedAt }
    }

    /**
     * Returns the latest approved/paid payment for a specific bill, if any.
     */
    fun approvedPaymentForBill(payments: List<Payment>, billId: String?): Payment? {
        if (billId.isNullOrBlank()) return null
        return payments
            .filter { it.billId == billId && isSettled(it) }
            .maxByOrNull { it.reviewedAt.coerceAtLeast(it.submittedAt) }
    }

    /**
     * Returns the latest rejected payment for an UNPAID bill so residents can see why it was rejected.
     */
    fun latestRejectedPaymentForBill(payments: List<Payment>, bill: Bill): Payment? {
        if (bill.id.isNullOrBlank() || bill.status != Bill.STATUS_UNPAID) return null
        return latestPaymentForBill(payments, bill.id)
            ?.takeIf { it.status == Payment.STATUS_REJECTED }
    }
}
