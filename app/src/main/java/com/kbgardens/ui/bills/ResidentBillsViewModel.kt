package com.kbgardens.ui.bills

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kbgardens.data.model.Bill
import com.kbgardens.data.repo.BillRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Aggregated resident billing summary shown on the Resident Dashboard.
 */
data class ResidentBillingSummary(
    val totalDuePkr: Double = 0.0,
    val pendingTotalPkr: Double = 0.0,
    val overdueCount: Int = 0,
    val nextDueDateMillis: Long? = null
)

data class ResidentBillsUiState(
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val plotId: String? = null,
    val allBills: List<Bill> = emptyList(),
    val unpaidBills: List<Bill> = emptyList(),
    val pendingBills: List<Bill> = emptyList(),
    val paidBills: List<Bill> = emptyList(),
    val anomalyAlerts: Map<String, BillAnomalyAlert> = emptyMap(),
    val summary: ResidentBillingSummary = ResidentBillingSummary(),
    val errorMessage: String? = null
)

/**
 * ViewModel maintaining a live Firestore snapshot listener on the signed-in
 * resident's plot bills, feeding the Resident Dashboard, Bills tabs, and Bill Detail.
 */
class ResidentBillsViewModel @JvmOverloads constructor(
    private val billRepository: BillRepository = BillRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(ResidentBillsUiState())
    val uiState: StateFlow<ResidentBillsUiState> = _uiState.asStateFlow()

    private var listenerJob: Job? = null
    private var observedPlotId: String? = null

    /**
     * Attaches a live snapshot listener for {@code plotId}. Re-attaches only if
     * the resident's assigned plot changes.
     */
    fun observePlotBills(plotId: String?) {
        val normalized = plotId?.trim()?.takeIf { it.isNotEmpty() }
        if (normalized == null) {
            listenerJob?.cancel()
            observedPlotId = null
            _uiState.value = ResidentBillsUiState(isLoading = false, plotId = null)
            return
        }

        if (normalized == observedPlotId && listenerJob?.isActive == true) {
            return
        }

        attachBillsListener(normalized, showInitialLoader = true)
    }

    fun refresh() {
        val plotId = observedPlotId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }
            attachBillsListener(plotId, showInitialLoader = false)
            delay(450)
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    private fun attachBillsListener(normalized: String, showInitialLoader: Boolean) {
        observedPlotId = normalized
        listenerJob?.cancel()
        listenerJob = viewModelScope.launch {
            if (showInitialLoader) {
                _uiState.update { it.copy(isLoading = true, plotId = normalized, errorMessage = null) }
            }

            callbackFlow {
                val registration = billRepository.listenToBillsForPlot(
                    normalized,
                    object : BillRepository.BillsListener {
                        override fun onBillsUpdated(bills: MutableList<Bill>) {
                            trySend(Result.success(bills.toList()))
                        }

                        override fun onError(exception: Exception) {
                            trySend(Result.failure(exception))
                        }
                    }
                )
                awaitClose { registration.remove() }
            }.collect { result ->
                result.fold(
                    onSuccess = { bills ->
                        val sorted = bills.sortedWith(
                            compareBy<Bill> { it.dueDate }.thenByDescending { it.createdAt }
                        )
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                plotId = normalized,
                                allBills = sorted,
                                unpaidBills = sorted.filter { b -> b.status == Bill.STATUS_UNPAID },
                                pendingBills = sorted.filter { b -> b.status == Bill.STATUS_PENDING },
                                paidBills = sorted.filter { b -> b.status == Bill.STATUS_PAID },
                                anomalyAlerts = BillAnomalyDetector.findAnomalousBills(sorted),
                                summary = computeSummary(sorted),
                                errorMessage = null
                            )
                        }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                errorMessage = error.localizedMessage ?: "Unable to load bills."
                            )
                        }
                    }
                )
            }
        }
    }

    fun getBillById(billId: String): Bill? =
        _uiState.value.allBills.firstOrNull { it.id == billId }

    companion object {
        internal fun computeSummary(
            bills: List<Bill>,
            nowMillis: Long = System.currentTimeMillis()
        ): ResidentBillingSummary {
            val unpaid = bills.filter { it.status == Bill.STATUS_UNPAID }
            val pending = bills.filter { it.status == Bill.STATUS_PENDING }
            val totalDue = unpaid.sumOf { it.amountPkr }
            val pendingTotal = pending.sumOf { it.amountPkr }
            val overdueCount = unpaid.count { BillFormatters.isBillOverdue(it, nowMillis) }
            val nextDue = unpaid
                .map { it.dueDate }
                .filter { it > 0L }
                .minOrNull()

            return ResidentBillingSummary(
                totalDuePkr = totalDue,
                pendingTotalPkr = pendingTotal,
                overdueCount = overdueCount,
                nextDueDateMillis = nextDue
            )
        }
    }
}
