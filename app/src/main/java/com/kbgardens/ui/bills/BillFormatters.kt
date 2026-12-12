package com.kbgardens.ui.bills

import com.kbgardens.data.model.Bill
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Shared formatting, sorting, and overdue calculation helpers for KB Gardens utility bills.
 */
object BillFormatters {

    val UTILITY_TYPES = listOf(
        Bill.TYPE_WATER,
        Bill.TYPE_ELECTRICITY,
        Bill.TYPE_GAS,
        Bill.TYPE_MAINTENANCE
    )

    val BILL_STATUSES = listOf(
        Bill.STATUS_UNPAID,
        Bill.STATUS_PENDING,
        Bill.STATUS_PAID
    )

    /**
     * Returns UTC midnight (00:00:00.000Z) corresponding to the local calendar date
     * of {@code nowMillis}, matching Material 3 DatePicker UTC midnight timestamps.
     */
    fun todayUtcMidnight(nowMillis: Long = System.currentTimeMillis()): Long {
        val localCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(
                localCal.get(Calendar.YEAR),
                localCal.get(Calendar.MONTH),
                localCal.get(Calendar.DAY_OF_MONTH),
                0,
                0,
                0
            )
            set(Calendar.MILLISECOND, 0)
        }
        return utcCal.timeInMillis
    }

    /**
     * Returns a default due date 14 days from today at UTC midnight.
     */
    fun defaultDueDateMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = todayUtcMidnight(nowMillis)
            add(Calendar.DAY_OF_MONTH, 14)
        }
        return utcCal.timeInMillis
    }

    /**
     * Returns the current billing month formatted as {@code yyyy-MM}.
     */
    fun defaultBillingMonth(nowMillis: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("yyyy-MM", Locale.US)
        return formatter.format(Date(nowMillis))
    }

    /**
     * A bill is overdue when it is unpaid and its due date is strictly before today.
     */
    fun isBillOverdue(bill: Bill, nowMillis: Long = System.currentTimeMillis()): Boolean {
        return bill.status == Bill.STATUS_UNPAID &&
            bill.dueDate > 0L &&
            bill.dueDate < todayUtcMidnight(nowMillis)
    }

    fun formatDateUtc(millis: Long): String {
        if (millis <= 0L) return "Not set"
        val formatter = SimpleDateFormat("dd MMM yyyy", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return formatter.format(Date(millis))
    }

    fun formatDateLocal(millis: Long): String {
        if (millis <= 0L) return "Not set"
        val formatter = SimpleDateFormat("dd MMM yyyy", Locale.US)
        return formatter.format(Date(millis))
    }

    fun formatPkr(amount: Double): String {
        val numberFormat = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = if (amount % 1.0 == 0.0) 0 else 2
            maximumFractionDigits = 2
        }
        return "PKR ${numberFormat.format(amount)}"
    }

    fun utilityDisplayName(utilityType: String?): String = when (utilityType) {
        Bill.TYPE_WATER -> "Water"
        Bill.TYPE_ELECTRICITY -> "Electricity"
        Bill.TYPE_GAS -> "Gas"
        Bill.TYPE_MAINTENANCE -> "Maintenance"
        else -> utilityType ?: "Utility"
    }
}
