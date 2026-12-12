package com.kbgardens.ui.bills

import com.kbgardens.data.model.Bill
import kotlin.math.roundToInt

/**
 * Result when a bill exceeds 40% above the plot's 3-month average for that utility.
 */
data class BillAnomalyAlert(
    val billId: String?,
    val baselineAveragePkr: Double,
    val percentAboveAverage: Double,
    val sampleCount: Int
) {
    fun formatBannerText(): String {
        val pct = percentAboveAverage.roundToInt()
        return "Anomaly Alert: +$pct% above this plot's $sampleCount-month average (${BillFormatters.formatPkr(baselineAveragePkr)})"
    }
}

/**
 * Pure-Kotlin bill anomaly detector flagging bills more than 40% above a plot's
 * 3-month rolling average for the same utility type.
 */
object BillAnomalyDetector {

    const val ANOMALY_MULTIPLIER_THRESHOLD = 1.40

    fun findAnomalousBills(bills: List<Bill>): Map<String, BillAnomalyAlert> {
        val result = HashMap<String, BillAnomalyAlert>()
        for (bill in bills) {
            val id = bill.id ?: continue
            val alert = analyzeBill(bill, bills)
            if (alert != null) {
                result[id] = alert
            }
        }
        return result
    }

    fun analyzeBill(targetBill: Bill, allBills: List<Bill>): BillAnomalyAlert? {
        val plotId = targetBill.plotId?.takeIf { it.isNotBlank() } ?: return null
        val utilityType = targetBill.utilityType?.takeIf { it.isNotBlank() } ?: return null
        if (targetBill.amountPkr <= 0.0) return null

        val targetMonth = targetBill.billingMonth?.trim().orEmpty()
        val priorBills = allBills.filter { candidate ->
            candidate.id != targetBill.id &&
                candidate.plotId == plotId &&
                candidate.utilityType.equals(utilityType, ignoreCase = true) &&
                candidate.amountPkr > 0.0 &&
                isStrictlyPrior(candidate, targetBill, targetMonth)
        }.sortedWith(
            compareByDescending<Bill> { it.billingMonth ?: "" }
                .thenByDescending { it.dueDate }
                .thenByDescending { it.createdAt }
        ).take(3)

        return evaluateAgainstBaseline(
            billId = targetBill.id,
            amountPkr = targetBill.amountPkr,
            priorBills = priorBills
        )
    }

    fun analyzeProposedAmount(
        plotId: String,
        utilityType: String,
        billingMonth: String,
        proposedAmountPkr: Double,
        allBills: List<Bill>,
        excludeBillId: String? = null
    ): BillAnomalyAlert? {
        if (plotId.isBlank() || utilityType.isBlank() || proposedAmountPkr <= 0.0) return null
        val normalizedMonth = billingMonth.trim()

        val priorBills = allBills.filter { candidate ->
            candidate.id != excludeBillId &&
                candidate.plotId == plotId &&
                candidate.utilityType.equals(utilityType, ignoreCase = true) &&
                candidate.amountPkr > 0.0 &&
                (normalizedMonth.isEmpty() || candidate.billingMonth.orEmpty() < normalizedMonth)
        }.sortedWith(
            compareByDescending<Bill> { it.billingMonth ?: "" }
                .thenByDescending { it.dueDate }
                .thenByDescending { it.createdAt }
        ).take(3)

        return evaluateAgainstBaseline(
            billId = excludeBillId,
            amountPkr = proposedAmountPkr,
            priorBills = priorBills
        )
    }

    private fun isStrictlyPrior(candidate: Bill, target: Bill, targetMonth: String): Boolean {
        val candidateMonth = candidate.billingMonth?.trim().orEmpty()
        if (targetMonth.isNotEmpty() && candidateMonth.isNotEmpty()) {
            if (candidateMonth != targetMonth) {
                return candidateMonth < targetMonth
            }
        }
        if (target.dueDate > 0L && candidate.dueDate > 0L && candidate.dueDate != target.dueDate) {
            return candidate.dueDate < target.dueDate
        }
        return candidate.createdAt < target.createdAt
    }

    private fun evaluateAgainstBaseline(
        billId: String?,
        amountPkr: Double,
        priorBills: List<Bill>
    ): BillAnomalyAlert? {
        if (priorBills.isEmpty()) return null
        val average = priorBills.map { it.amountPkr }.average()
        if (average <= 0.0) return null

        if (amountPkr > average * ANOMALY_MULTIPLIER_THRESHOLD) {
            val pctAbove = ((amountPkr - average) / average) * 100.0
            return BillAnomalyAlert(
                billId = billId,
                baselineAveragePkr = average,
                percentAboveAverage = pctAbove,
                sampleCount = priorBills.size
            )
        }
        return null
    }
}
