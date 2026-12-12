package com.kbgardens.ui.payments

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.kbgardens.data.model.Payment
import com.kbgardens.data.model.User
import com.kbgardens.data.repo.PaymentRepository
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

data class AdminPaymentsUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isProcessing: Boolean = false,
    val allPayments: List<Payment> = emptyList(),
    val filteredPayments: List<Payment> = emptyList(),
    val statusFilter: String = Payment.STATUS_PENDING,
    val searchQuery: String = "",
    val pendingCount: Int = 0,
    val approvedTotalPkr: Double = 0.0,
    val inspectingPaymentId: String? = null,
    val showRejectDialog: Boolean = false,
    val rejectReason: String = "",
    val rejectReasonError: String? = null,
    val loadError: String? = null
) {
    companion object {
        const val FILTER_ALL = "ALL"
    }
}

/**
 * ViewModel for Admin payment verification queue (Pending / Approved / Rejected),
 * receipt image preview, atomic Approve/Reject with reason, and PDF receipt export.
 */
class AdminPaymentsViewModel @JvmOverloads constructor(
    application: Application,
    private val paymentRepository: PaymentRepository = PaymentRepository()
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(AdminPaymentsUiState())
    val uiState: StateFlow<AdminPaymentsUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = Channel<PaymentSnackbarEvent>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()

    private var paymentsJob: Job? = null

    init {
        observeAllPayments()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, loadError = null) }
            observeAllPayments()
            delay(450)
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    private fun observeAllPayments() {
        paymentsJob?.cancel()
        paymentsJob = viewModelScope.launch {
            callbackFlow {
                val registration = paymentRepository.listenToAllPayments(
                    object : PaymentRepository.PaymentsListener {
                        override fun onPaymentsUpdated(payments: MutableList<Payment>) {
                            trySend(Result.success(payments.toList()))
                        }

                        override fun onError(exception: Exception) {
                            trySend(Result.failure(exception))
                        }
                    }
                )
                awaitClose { registration.remove() }
            }.collect { result ->
                result.fold(
                    onSuccess = { payments ->
                        _uiState.update { state ->
                            state.copy(
                                isLoading = false,
                                isRefreshing = false,
                                loadError = null,
                                allPayments = payments,
                                pendingCount = payments.count { it.status == Payment.STATUS_PENDING },
                                approvedTotalPkr = payments
                                    .filter { PaymentFormatters.isSettled(it) }
                                    .sumOf { it.amountPkr },
                                filteredPayments = filterPayments(
                                    payments = payments,
                                    statusFilter = state.statusFilter,
                                    query = state.searchQuery
                                )
                            )
                        }
                    },
                    onFailure = { error ->
                        val msg = mapError(error as? Exception ?: Exception(error))
                        _uiState.update { it.copy(isLoading = false, isRefreshing = false, loadError = msg) }
                        _snackbarEvents.trySend(PaymentSnackbarEvent(msg, isError = true))
                    }
                )
            }
        }
    }

    fun onStatusFilterSelected(status: String) {
        _uiState.update { state ->
            state.copy(
                statusFilter = status,
                filteredPayments = filterPayments(state.allPayments, status, state.searchQuery)
            )
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { state ->
            state.copy(
                searchQuery = query,
                filteredPayments = filterPayments(state.allPayments, state.statusFilter, query)
            )
        }
    }

    fun openPaymentPreview(payment: Payment) {
        _uiState.update {
            it.copy(
                inspectingPaymentId = payment.id,
                showRejectDialog = false,
                rejectReason = "",
                rejectReasonError = null
            )
        }
    }

    fun dismissPaymentPreview() {
        if (_uiState.value.isProcessing) return
        _uiState.update {
            it.copy(
                inspectingPaymentId = null,
                showRejectDialog = false,
                rejectReason = "",
                rejectReasonError = null
            )
        }
    }

    fun openRejectPrompt() {
        _uiState.update {
            it.copy(showRejectDialog = true, rejectReason = "", rejectReasonError = null)
        }
    }

    fun dismissRejectPrompt() {
        if (_uiState.value.isProcessing) return
        _uiState.update {
            it.copy(showRejectDialog = false, rejectReasonError = null)
        }
    }

    fun onRejectReasonChanged(value: String) {
        _uiState.update {
            it.copy(rejectReason = value, rejectReasonError = null)
        }
    }

    fun approvePayment(payment: Payment, adminUser: User?) {
        if (adminUser == null || adminUser.uid.isNullOrBlank()) {
            _snackbarEvents.trySend(PaymentSnackbarEvent("Admin session not available.", isError = true))
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true) }
            try {
                val approved = paymentRepository.approvePayment(payment, adminUser).await()
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        inspectingPaymentId = null,
                        showRejectDialog = false
                    )
                }
                _snackbarEvents.trySend(
                    PaymentSnackbarEvent(
                        "Payment approved (${approved.receiptNumber ?: "Receipt issued"}). Bill marked PAID."
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isProcessing = false) }
                _snackbarEvents.trySend(PaymentSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    fun confirmRejectPayment(payment: Payment, adminUser: User?) {
        if (adminUser == null || adminUser.uid.isNullOrBlank()) {
            _snackbarEvents.trySend(PaymentSnackbarEvent("Admin session not available.", isError = true))
            return
        }
        val reason = _uiState.value.rejectReason
        val reasonError = validateRejectReason(reason)
        if (reasonError != null) {
            _uiState.update { it.copy(rejectReasonError = reasonError) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true) }
            try {
                paymentRepository.rejectPayment(payment, reason, adminUser).await()
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        inspectingPaymentId = null,
                        showRejectDialog = false,
                        rejectReason = "",
                        rejectReasonError = null
                    )
                }
                _snackbarEvents.trySend(
                    PaymentSnackbarEvent("Payment rejected. Bill reverted to UNPAID.")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isProcessing = false) }
                _snackbarEvents.trySend(PaymentSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    fun downloadReceipt(payment: Payment) {
        viewModelScope.launch {
            try {
                val saved = PdfReceiptGenerator.saveReceiptToDownloads(getApplication(), payment)
                _snackbarEvents.trySend(
                    PaymentSnackbarEvent("Receipt saved to ${saved.displayLocation}")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _snackbarEvents.trySend(PaymentSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    fun shareReceipt(payment: Payment) {
        viewModelScope.launch {
            try {
                val saved = PdfReceiptGenerator.createShareableReceiptUri(getApplication(), payment)
                PdfReceiptGenerator.launchShareIntent(getApplication(), saved, payment)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _snackbarEvents.trySend(PaymentSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    companion object {
        internal fun validateRejectReason(reason: String): String? {
            val trimmed = reason.trim()
            return when {
                trimmed.isEmpty() -> "Please provide a reason for rejecting this payment."
                trimmed.length < 4 -> "Reason must be at least 4 characters."
                else -> null
            }
        }

        internal fun filterPayments(
            payments: List<Payment>,
            statusFilter: String,
            query: String,
            plotIdFilter: String? = null
        ): List<Payment> {
            val normalizedQuery = query.trim().lowercase()
            return payments.filter { payment ->
                val matchesPlot = plotIdFilter.isNullOrBlank() || payment.plotId == plotIdFilter
                val matchesStatus = statusFilter == AdminPaymentsUiState.FILTER_ALL ||
                    payment.status.equals(statusFilter, ignoreCase = true)
                val matchesQuery = normalizedQuery.isEmpty() ||
                    listOfNotNull(
                        payment.residentName,
                        payment.street,
                        payment.plotNumber,
                        payment.plotId,
                        payment.referenceNumber,
                        payment.receiptNumber,
                        payment.utilityType,
                        payment.billingMonth
                    ).any { it.lowercase().contains(normalizedQuery) }
                matchesPlot && matchesStatus && matchesQuery
            }.sortedByDescending { it.submittedAt }
        }

        private fun mapError(exception: Exception): String {
            return when (exception) {
                is FirebaseNetworkException -> "Network error. Check your internet connection."
                else -> exception.localizedMessage ?: "Payment action failed."
            }
        }
    }
}
