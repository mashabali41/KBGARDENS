package com.kbgardens.ui.bills

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.kbgardens.data.model.Bill
import com.kbgardens.data.model.Plot
import com.kbgardens.data.repo.BillRepository
import com.kbgardens.data.repo.FirestoreRepository
import com.kbgardens.data.repo.ResidentRepository
import com.kbgardens.ui.admin.AdminResidentsUiState
import com.kbgardens.ui.admin.AdminResidentsViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

enum class BulkBillScope {
    ALL_PLOTS,
    CHOSEN_STREET
}

data class BillFormState(
    val isEditing: Boolean = false,
    val editingBillId: String? = null,
    val utilityType: String = Bill.TYPE_MAINTENANCE,
    val selectedStreet: String = "St#1",
    val selectedPlotId: String = "",
    val amountText: String = "",
    val billingMonth: String = BillFormatters.defaultBillingMonth(),
    val dueDateMillis: Long = BillFormatters.defaultDueDateMillis(),
    val status: String = Bill.STATUS_UNPAID,
    val notes: String = "",
    val amountError: String? = null,
    val monthError: String? = null,
    val plotError: String? = null,
    val anomalyWarning: BillAnomalyAlert? = null
)

data class BulkBillFormState(
    val utilityType: String = Bill.TYPE_MAINTENANCE,
    val scope: BulkBillScope = BulkBillScope.ALL_PLOTS,
    val selectedStreet: String = "St#1",
    val occupiedPlotsOnly: Boolean = false,
    val amountText: String = "",
    val billingMonth: String = BillFormatters.defaultBillingMonth(),
    val dueDateMillis: Long = BillFormatters.defaultDueDateMillis(),
    val notes: String = "",
    val amountError: String? = null,
    val monthError: String? = null,
    val targetError: String? = null
)

data class BillSnackbarEvent(
    val message: String,
    val isError: Boolean = false
)

data class AdminBillsUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isSaving: Boolean = false,
    val allBills: List<Bill> = emptyList(),
    val filteredBills: List<Bill> = emptyList(),
    val anomalyAlerts: Map<String, BillAnomalyAlert> = emptyMap(),
    val allPlots: List<Plot> = emptyList(),
    val streets: List<String> = AdminResidentsUiState.DEFAULT_STREETS,
    val statusFilter: String = FILTER_ALL,
    val typeFilter: String = FILTER_ALL,
    val streetFilter: String = FILTER_ALL,
    val showSingleFormDialog: Boolean = false,
    val singleForm: BillFormState = BillFormState(),
    val showBulkFormDialog: Boolean = false,
    val bulkForm: BulkBillFormState = BulkBillFormState(),
    val billPendingDelete: Bill? = null,
    val loadError: String? = null
) {
    companion object {
        const val FILTER_ALL = "ALL"
    }
}

/**
 * ViewModel for Admin utility billing: live Firestore bill stream, filtering by
 * status/type/street, single and bulk bill creation, editing, and deletion.
 */
class AdminBillsViewModel @JvmOverloads constructor(
    application: Application,
    private val firestoreRepository: FirestoreRepository = FirestoreRepository(),
    private val residentRepository: ResidentRepository = ResidentRepository(firestoreRepository),
    private val billRepository: BillRepository = BillRepository()
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(AdminBillsUiState())
    val uiState: StateFlow<AdminBillsUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = Channel<BillSnackbarEvent>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()

    private var billsListenerJob: Job? = null

    init {
        loadPlots()
        observeBillsLive()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, loadError = null) }
            loadPlots()
            observeBillsLive()
            delay(450)
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    private fun observeBillsLive() {
        billsListenerJob?.cancel()
        billsListenerJob = viewModelScope.launch {
            callbackFlow {
                val registration = billRepository.listenToAllBills(object : BillRepository.BillsListener {
                    override fun onBillsUpdated(bills: MutableList<Bill>) {
                        trySend(Result.success(bills.toList()))
                    }

                    override fun onError(exception: Exception) {
                        trySend(Result.failure(exception))
                    }
                })
                awaitClose { registration.remove() }
            }.collect { result ->
                result.fold(
                    onSuccess = { bills ->
                        _uiState.update { state ->
                            state.copy(
                                isLoading = false,
                                isRefreshing = false,
                                loadError = null,
                                allBills = bills,
                                filteredBills = filterAndSortBills(
                                    bills = bills,
                                    statusFilter = state.statusFilter,
                                    typeFilter = state.typeFilter,
                                    streetFilter = state.streetFilter
                                ),
                                anomalyAlerts = BillAnomalyDetector.findAnomalousBills(bills)
                            )
                        }
                    },
                    onFailure = { error ->
                        val message = mapError(error as? Exception ?: Exception(error))
                        _uiState.update { it.copy(isLoading = false, isRefreshing = false, loadError = message) }
                        _snackbarEvents.trySend(BillSnackbarEvent(message, isError = true))
                    }
                )
            }
        }
    }

    fun loadPlots() {
        viewModelScope.launch {
            try {
                firestoreRepository.seedPlotsFromAssetsIfNeeded(getApplication()).await()
                val plots = residentRepository.getAllPlotsSorted().await()
                val streets = plots.mapNotNull { it.street }.distinct()
                    .ifEmpty { AdminResidentsUiState.DEFAULT_STREETS }
                _uiState.update { state ->
                    state.copy(allPlots = plots, streets = streets)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _snackbarEvents.trySend(
                    BillSnackbarEvent("Unable to load plots: ${mapError(e)}", isError = true)
                )
            }
        }
    }

    fun onStatusFilterSelected(status: String) {
        _uiState.update { state ->
            state.copy(
                statusFilter = status,
                filteredBills = filterAndSortBills(
                    state.allBills,
                    status,
                    state.typeFilter,
                    state.streetFilter
                )
            )
        }
    }

    fun onTypeFilterSelected(type: String) {
        _uiState.update { state ->
            state.copy(
                typeFilter = type,
                filteredBills = filterAndSortBills(
                    state.allBills,
                    state.statusFilter,
                    type,
                    state.streetFilter
                )
            )
        }
    }

    fun onStreetFilterSelected(street: String) {
        _uiState.update { state ->
            state.copy(
                streetFilter = street,
                filteredBills = filterAndSortBills(
                    state.allBills,
                    state.statusFilter,
                    state.typeFilter,
                    street
                )
            )
        }
    }

    fun openCreateSingleBillDialog() {
        val state = _uiState.value
        val defaultStreet = state.streets.firstOrNull() ?: "St#1"
        val defaultPlotId = AdminResidentsViewModel.plotsForStreet(state.allPlots, defaultStreet)
            .firstOrNull()?.id.orEmpty()
        _uiState.update {
            it.copy(
                showSingleFormDialog = true,
                singleForm = BillFormState(
                    isEditing = false,
                    selectedStreet = defaultStreet,
                    selectedPlotId = defaultPlotId
                )
            )
        }
    }

    fun openEditBillDialog(bill: Bill) {
        val form = BillFormState(
            isEditing = true,
            editingBillId = bill.id,
            utilityType = bill.utilityType ?: Bill.TYPE_MAINTENANCE,
            selectedStreet = bill.street ?: "St#1",
            selectedPlotId = bill.plotId.orEmpty(),
            amountText = formatEditableAmount(bill.amountPkr),
            billingMonth = bill.billingMonth.orEmpty(),
            dueDateMillis = if (bill.dueDate > 0L) bill.dueDate else BillFormatters.defaultDueDateMillis(),
            status = bill.status ?: Bill.STATUS_UNPAID,
            notes = bill.notes.orEmpty()
        )
        _uiState.update {
            it.copy(
                showSingleFormDialog = true,
                singleForm = withAnomalyWarning(form, it.allBills)
            )
        }
    }

    fun dismissSingleBillDialog() {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(showSingleFormDialog = false) }
    }

    fun onSingleUtilityTypeSelected(type: String) {
        _uiState.update {
            val next = it.singleForm.copy(utilityType = type)
            it.copy(singleForm = withAnomalyWarning(next, it.allBills))
        }
    }

    fun onSingleStreetSelected(street: String) {
        val firstPlotId = AdminResidentsViewModel.plotsForStreet(_uiState.value.allPlots, street)
            .firstOrNull()?.id.orEmpty()
        _uiState.update {
            val next = it.singleForm.copy(
                selectedStreet = street,
                selectedPlotId = firstPlotId,
                plotError = null
            )
            it.copy(singleForm = withAnomalyWarning(next, it.allBills))
        }
    }

    fun onSinglePlotSelected(plotId: String) {
        _uiState.update {
            val next = it.singleForm.copy(selectedPlotId = plotId, plotError = null)
            it.copy(singleForm = withAnomalyWarning(next, it.allBills))
        }
    }

    fun onSingleAmountChanged(value: String) {
        _uiState.update {
            val next = it.singleForm.copy(amountText = value, amountError = null)
            it.copy(singleForm = withAnomalyWarning(next, it.allBills))
        }
    }

    fun onSingleMonthChanged(value: String) {
        _uiState.update {
            val next = it.singleForm.copy(billingMonth = value, monthError = null)
            it.copy(singleForm = withAnomalyWarning(next, it.allBills))
        }
    }

    private fun withAnomalyWarning(form: BillFormState, allBills: List<Bill>): BillFormState {
        val amount = form.amountText.trim().toDoubleOrNull()
        val warning = if (amount != null && amount > 0.0 && form.selectedPlotId.isNotBlank()) {
            BillAnomalyDetector.analyzeProposedAmount(
                plotId = form.selectedPlotId,
                utilityType = form.utilityType,
                billingMonth = form.billingMonth.trim(),
                proposedAmountPkr = amount,
                allBills = allBills,
                excludeBillId = form.editingBillId
            )
        } else {
            null
        }
        return form.copy(anomalyWarning = warning)
    }

    fun onSingleDueDateSelected(millis: Long) {
        _uiState.update { it.copy(singleForm = it.singleForm.copy(dueDateMillis = millis)) }
    }

    fun onSingleStatusSelected(status: String) {
        _uiState.update { it.copy(singleForm = it.singleForm.copy(status = status)) }
    }

    fun onSingleNotesChanged(value: String) {
        _uiState.update { it.copy(singleForm = it.singleForm.copy(notes = value)) }
    }

    fun submitSingleBill() {
        val state = _uiState.value
        val validated = validateSingleBillForm(state.singleForm, state.allPlots)
        if (validated.amountError != null || validated.monthError != null || validated.plotError != null) {
            _uiState.update { it.copy(singleForm = validated) }
            _snackbarEvents.trySend(
                BillSnackbarEvent("Please fix the highlighted bill fields.", isError = true)
            )
            return
        }

        val amount = validated.amountText.trim().toDouble()

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, singleForm = validated) }
            try {
                if (validated.isEditing) {
                    val billId = validated.editingBillId
                        ?: throw IllegalStateException("Bill ID is missing.")
                    billRepository.updateBill(
                        billId,
                        validated.utilityType,
                        validated.billingMonth,
                        amount,
                        validated.dueDateMillis,
                        validated.status,
                        validated.notes
                    ).await()
                    _uiState.update { it.copy(isSaving = false, showSingleFormDialog = false) }
                    _snackbarEvents.trySend(BillSnackbarEvent("Bill updated."))
                } else {
                    val plot = state.allPlots.firstOrNull { it.id == validated.selectedPlotId }
                        ?: throw IllegalStateException("Selected plot not found.")
                    billRepository.createBill(
                        plot,
                        validated.utilityType,
                        validated.billingMonth,
                        amount,
                        validated.dueDateMillis,
                        validated.notes
                    ).await()
                    _uiState.update { it.copy(isSaving = false, showSingleFormDialog = false) }
                    _snackbarEvents.trySend(
                        BillSnackbarEvent(
                            "${BillFormatters.utilityDisplayName(validated.utilityType)} bill created for ${plot.street}, Plot ${plot.plotNumber}."
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false) }
                _snackbarEvents.trySend(BillSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    fun openBulkCreateDialog() {
        val defaultStreet = _uiState.value.streets.firstOrNull() ?: "St#1"
        _uiState.update {
            it.copy(
                showBulkFormDialog = true,
                bulkForm = BulkBillFormState(selectedStreet = defaultStreet)
            )
        }
    }

    fun dismissBulkCreateDialog() {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(showBulkFormDialog = false) }
    }

    fun onBulkUtilityTypeSelected(type: String) {
        _uiState.update { it.copy(bulkForm = it.bulkForm.copy(utilityType = type)) }
    }

    fun onBulkScopeSelected(scope: BulkBillScope) {
        _uiState.update {
            it.copy(bulkForm = it.bulkForm.copy(scope = scope, targetError = null))
        }
    }

    fun onBulkStreetSelected(street: String) {
        _uiState.update {
            it.copy(bulkForm = it.bulkForm.copy(selectedStreet = street, targetError = null))
        }
    }

    fun onBulkOccupiedOnlyChanged(occupiedOnly: Boolean) {
        _uiState.update {
            it.copy(bulkForm = it.bulkForm.copy(occupiedPlotsOnly = occupiedOnly, targetError = null))
        }
    }

    fun onBulkAmountChanged(value: String) {
        _uiState.update {
            it.copy(bulkForm = it.bulkForm.copy(amountText = value, amountError = null))
        }
    }

    fun onBulkMonthChanged(value: String) {
        _uiState.update {
            it.copy(bulkForm = it.bulkForm.copy(billingMonth = value, monthError = null))
        }
    }

    fun onBulkDueDateSelected(millis: Long) {
        _uiState.update { it.copy(bulkForm = it.bulkForm.copy(dueDateMillis = millis)) }
    }

    fun onBulkNotesChanged(value: String) {
        _uiState.update { it.copy(bulkForm = it.bulkForm.copy(notes = value)) }
    }

    fun submitBulkCreateBills() {
        val state = _uiState.value
        val targetPlots = resolveBulkTargetPlots(state.allPlots, state.bulkForm)
        val validated = validateBulkBillForm(state.bulkForm, targetPlots)

        if (validated.amountError != null || validated.monthError != null || validated.targetError != null) {
            _uiState.update { it.copy(bulkForm = validated) }
            _snackbarEvents.trySend(
                BillSnackbarEvent("Please fix the highlighted bulk bill errors.", isError = true)
            )
            return
        }

        val amount = validated.amountText.trim().toDouble()

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, bulkForm = validated) }
            try {
                val createdCount = billRepository.bulkCreateBills(
                    targetPlots,
                    validated.utilityType,
                    validated.billingMonth,
                    amount,
                    validated.dueDateMillis,
                    validated.notes
                ).await()
                _uiState.update { it.copy(isSaving = false, showBulkFormDialog = false) }
                _snackbarEvents.trySend(
                    BillSnackbarEvent(
                        "Created $createdCount ${BillFormatters.utilityDisplayName(validated.utilityType)} bills."
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false) }
                _snackbarEvents.trySend(BillSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    fun requestDeleteBill(bill: Bill) {
        _uiState.update { it.copy(billPendingDelete = bill) }
    }

    fun dismissDeleteDialog() {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(billPendingDelete = null) }
    }

    fun confirmDeleteBill() {
        val bill = _uiState.value.billPendingDelete ?: return
        val billId = bill.id ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            try {
                billRepository.deleteBill(billId).await()
                _uiState.update { it.copy(isSaving = false, billPendingDelete = null) }
                _snackbarEvents.trySend(BillSnackbarEvent("Bill deleted."))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false, billPendingDelete = null) }
                _snackbarEvents.trySend(BillSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    companion object {
        private val MONTH_REGEX = Regex("^\\d{4}-(0[1-9]|1[0-2])$")

        internal fun filterAndSortBills(
            bills: List<Bill>,
            statusFilter: String,
            typeFilter: String,
            streetFilter: String
        ): List<Bill> {
            return bills.filter { bill ->
                val matchesStatus = statusFilter == AdminBillsUiState.FILTER_ALL ||
                    bill.status.equals(statusFilter, ignoreCase = true)
                val matchesType = typeFilter == AdminBillsUiState.FILTER_ALL ||
                    bill.utilityType.equals(typeFilter, ignoreCase = true)
                val matchesStreet = streetFilter == AdminBillsUiState.FILTER_ALL ||
                    bill.street.equals(streetFilter, ignoreCase = true)
                matchesStatus && matchesType && matchesStreet
            }.sortedWith(compareBy<Bill> { it.dueDate }.thenByDescending { it.createdAt })
        }

        internal fun resolveBulkTargetPlots(
            allPlots: List<Plot>,
            bulkForm: BulkBillFormState
        ): List<Plot> {
            val scopePlots = when (bulkForm.scope) {
                BulkBillScope.ALL_PLOTS -> allPlots
                BulkBillScope.CHOSEN_STREET ->
                    allPlots.filter { it.street.equals(bulkForm.selectedStreet, ignoreCase = true) }
            }
            return if (bulkForm.occupiedPlotsOnly) {
                scopePlots.filter {
                    Plot.STATUS_OCCUPIED.equals(it.status, ignoreCase = true) &&
                        !it.residentUid.isNullOrBlank()
                }
            } else {
                scopePlots
            }
        }

        internal fun validateSingleBillForm(
            form: BillFormState,
            allPlots: List<Plot>
        ): BillFormState {
            val parsedAmount = form.amountText.trim().toDoubleOrNull()
            val amountError = if (parsedAmount == null || parsedAmount <= 0.0) {
                "Enter a valid amount greater than 0."
            } else {
                null
            }

            val monthError = if (!MONTH_REGEX.matches(form.billingMonth.trim())) {
                "Use YYYY-MM format (e.g. 2026-12)."
            } else {
                null
            }

            val plotError = if (!form.isEditing &&
                (form.selectedPlotId.isBlank() || allPlots.none { it.id == form.selectedPlotId })
            ) {
                "Select a street and plot."
            } else {
                null
            }

            return form.copy(
                amountError = amountError,
                monthError = monthError,
                plotError = plotError
            )
        }

        internal fun validateBulkBillForm(
            form: BulkBillFormState,
            targetPlots: List<Plot>
        ): BulkBillFormState {
            val parsedAmount = form.amountText.trim().toDoubleOrNull()
            val amountError = if (parsedAmount == null || parsedAmount <= 0.0) {
                "Enter a valid amount greater than 0."
            } else {
                null
            }

            val monthError = if (!MONTH_REGEX.matches(form.billingMonth.trim())) {
                "Use YYYY-MM format (e.g. 2026-12)."
            } else {
                null
            }

            val targetError = if (targetPlots.isEmpty()) {
                "No matching plots found for this selection."
            } else {
                null
            }

            return form.copy(
                amountError = amountError,
                monthError = monthError,
                targetError = targetError
            )
        }

        private fun formatEditableAmount(amount: Double): String {
            return if (amount % 1.0 == 0.0) {
                amount.toLong().toString()
            } else {
                amount.toString()
            }
        }

        private fun mapError(exception: Exception): String {
            return when (exception) {
                is FirebaseNetworkException ->
                    "Network error. Check your internet connection."
                else -> exception.localizedMessage ?: "Failed to process bills."
            }
        }
    }
}
