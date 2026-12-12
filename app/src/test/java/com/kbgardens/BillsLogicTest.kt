package com.kbgardens

import com.kbgardens.data.model.Bill
import com.kbgardens.data.model.Plot
import com.kbgardens.ui.bills.AdminBillsUiState
import com.kbgardens.ui.bills.AdminBillsViewModel
import com.kbgardens.ui.bills.BillFormatters
import com.kbgardens.ui.bills.BillFormState
import com.kbgardens.ui.bills.BulkBillFormState
import com.kbgardens.ui.bills.BulkBillScope
import com.kbgardens.ui.bills.ResidentBillsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for utility bill overdue rules, filtering, sorting, bulk scope resolution,
 * form validation, and resident dashboard summary aggregation.
 */
class BillsLogicTest {

    private val plot1 = Plot("st1_p1", "1", "St#1", "25x50 ft", 5.0, Plot.STATUS_OCCUPIED, "u1", "Ali")
    private val plot2 = Plot("st2_p1", "1", "St#2", "25x50 ft", 5.0, Plot.STATUS_VACANT, null, null)
    private val plots = listOf(plot1, plot2)

    @Test
    fun isBillOverdue_detectsOnlyUnpaidBillsBeforeToday() {
        val now = 1_765_152_000_000L // fixed timestamp
        val todayMidnight = BillFormatters.todayUtcMidnight(now)
        val yesterday = todayMidnight - 86_400_000L
        val tomorrow = todayMidnight + 86_400_000L

        val overdueUnpaid = Bill("b1", "st1_p1", "1", "St#1", "u1", Bill.TYPE_WATER, "2026-12", 1200.0, yesterday, Bill.STATUS_UNPAID, 1L, 0L, "")
        val dueTodayUnpaid = Bill("b2", "st1_p1", "1", "St#1", "u1", Bill.TYPE_GAS, "2026-12", 1500.0, todayMidnight, Bill.STATUS_UNPAID, 1L, 0L, "")
        val futureUnpaid = Bill("b3", "st1_p1", "1", "St#1", "u1", Bill.TYPE_ELECTRICITY, "2026-12", 3000.0, tomorrow, Bill.STATUS_UNPAID, 1L, 0L, "")
        val oldPaid = Bill("b4", "st1_p1", "1", "St#1", "u1", Bill.TYPE_MAINTENANCE, "2026-11", 2000.0, yesterday, Bill.STATUS_PAID, 1L, 2L, "")
        val oldPending = Bill("b5", "st1_p1", "1", "St#1", "u1", Bill.TYPE_MAINTENANCE, "2026-11", 2000.0, yesterday, Bill.STATUS_PENDING, 1L, 0L, "")

        assertTrue(BillFormatters.isBillOverdue(overdueUnpaid, now))
        assertFalse(BillFormatters.isBillOverdue(dueTodayUnpaid, now))
        assertFalse(BillFormatters.isBillOverdue(futureUnpaid, now))
        assertFalse(BillFormatters.isBillOverdue(oldPaid, now))
        assertFalse(BillFormatters.isBillOverdue(oldPending, now))
    }

    @Test
    fun filterAndSortBills_filtersByStatusTypeStreetAndSortsByDueDate() {
        val bLate = Bill("b1", "st1_p1", "1", "St#1", "u1", Bill.TYPE_WATER, "2026-12", 1000.0, 3000L, Bill.STATUS_UNPAID, 10L, 0L, "")
        val bEarly = Bill("b2", "st1_p1", "1", "St#1", "u1", Bill.TYPE_WATER, "2026-11", 1000.0, 1000L, Bill.STATUS_UNPAID, 20L, 0L, "")
        val bOtherStreet = Bill("b3", "st2_p1", "1", "St#2", null, Bill.TYPE_WATER, "2026-12", 1000.0, 2000L, Bill.STATUS_PAID, 30L, 40L, "")

        val filtered = AdminBillsViewModel.filterAndSortBills(
            bills = listOf(bLate, bEarly, bOtherStreet),
            statusFilter = Bill.STATUS_UNPAID,
            typeFilter = Bill.TYPE_WATER,
            streetFilter = "St#1"
        )
        assertEquals(listOf(bEarly, bLate), filtered)

        val allSorted = AdminBillsViewModel.filterAndSortBills(
            bills = listOf(bLate, bEarly, bOtherStreet),
            statusFilter = AdminBillsUiState.FILTER_ALL,
            typeFilter = AdminBillsUiState.FILTER_ALL,
            streetFilter = AdminBillsUiState.FILTER_ALL
        )
        assertEquals(listOf(bEarly, bOtherStreet, bLate), allSorted)
    }

    @Test
    fun bulkCreateResolutionAndValidation_handlesScopesAndErrors() {
        val allScope = BulkBillFormState(scope = BulkBillScope.ALL_PLOTS, occupiedPlotsOnly = false)
        assertEquals(2, AdminBillsViewModel.resolveBulkTargetPlots(plots, allScope).size)

        val occupiedOnly = BulkBillFormState(scope = BulkBillScope.ALL_PLOTS, occupiedPlotsOnly = true)
        assertEquals(listOf(plot1), AdminBillsViewModel.resolveBulkTargetPlots(plots, occupiedOnly))

        val streetScope = BulkBillFormState(scope = BulkBillScope.CHOSEN_STREET, selectedStreet = "St#2")
        assertEquals(listOf(plot2), AdminBillsViewModel.resolveBulkTargetPlots(plots, streetScope))

        val invalidSingle = AdminBillsViewModel.validateSingleBillForm(
            BillFormState(amountText = "0", billingMonth = "12-2026", selectedPlotId = ""),
            plots
        )
        assertNotNull(invalidSingle.amountError)
        assertNotNull(invalidSingle.monthError)
        assertNotNull(invalidSingle.plotError)

        val validSingle = AdminBillsViewModel.validateSingleBillForm(
            BillFormState(amountText = "2500", billingMonth = "2026-12", selectedPlotId = "st1_p1"),
            plots
        )
        assertNull(validSingle.amountError)
        assertNull(validSingle.monthError)
        assertNull(validSingle.plotError)
    }

    @Test
    fun residentComputeSummary_aggregatesDueOverdueAndNextDueDate() {
        val now = 1_765_152_000_000L
        val today = BillFormatters.todayUtcMidnight(now)
        val yesterday = today - 86_400_000L
        val nextWeek = today + 7 * 86_400_000L

        val bills = listOf(
            Bill("b1", "st1_p1", "1", "St#1", "u1", Bill.TYPE_WATER, "2026-11", 1000.0, yesterday, Bill.STATUS_UNPAID, 1L, 0L, ""),
            Bill("b2", "st1_p1", "1", "St#1", "u1", Bill.TYPE_GAS, "2026-12", 2500.0, nextWeek, Bill.STATUS_UNPAID, 2L, 0L, ""),
            Bill("b3", "st1_p1", "1", "St#1", "u1", Bill.TYPE_ELECTRICITY, "2026-12", 4000.0, today, Bill.STATUS_PENDING, 3L, 0L, ""),
            Bill("b4", "st1_p1", "1", "St#1", "u1", Bill.TYPE_MAINTENANCE, "2026-10", 1500.0, yesterday, Bill.STATUS_PAID, 4L, 5L, "")
        )

        val summary = ResidentBillsViewModel.computeSummary(bills, now)
        assertEquals(3500.0, summary.totalDuePkr, 0.01)
        assertEquals(4000.0, summary.pendingTotalPkr, 0.01)
        assertEquals(1, summary.overdueCount)
        assertEquals(yesterday, summary.nextDueDateMillis)
    }
}
