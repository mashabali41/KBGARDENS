package com.kbgardens.ui.payments

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.kbgardens.data.model.Bill
import com.kbgardens.data.model.Payment
import com.kbgardens.data.model.PaymentAccountSettings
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

data class ResidentPaymentSummary(
    val totalApprovedPkr: Double = 0.0,
    val approvedCount: Int = 0,
    val pendingCount: Int = 0,
    val rejectedCount: Int = 0
)

data class ManualPaymentFormState(
    val selectedMethod: String = Payment.METHOD_BANK_TRANSFER,
    val transactionId: String = "",
    val amountText: String = "",
    val receiptUri: Uri? = null,
    val isScanningReceipt: Boolean = false,
    val ocrDetectedSummary: String? = null,
    val transactionIdError: String? = null,
    val receiptError: String? = null
)

data class ResidentPaymentsUiState(
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isSubmitting: Boolean = false,
    val isCreatingGatewaySession: Boolean = false,
    val isCheckingGatewayStatus: Boolean = false,
    val isExportingPdf: Boolean = false,
    val currentUser: User? = null,
    val paymentSettings: PaymentAccountSettings = PaymentAccountSettings(),
    val allPayments: List<Payment> = emptyList(),
    val filteredPayments: List<Payment> = emptyList(),
    val historyStatusFilter: String = FILTER_ALL,
    val summary: ResidentPaymentSummary = ResidentPaymentSummary(),
    val form: ManualPaymentFormState = ManualPaymentFormState(),
    val activeGatewayPaymentId: String? = null,
    val activeGatewayPayment: Payment? = null,
    val errorMessage: String? = null
) {
    companion object {
        const val FILTER_ALL = "ALL"
    }
}

data class GatewayCheckoutLaunchEvent(
    val paymentId: String,
    val checkoutUrl: String
)

/**
 * ViewModel managing society payment account details, resident manual bill
 * payment submission with receipt upload, live payment history, and PDF receipt export/share.
 */
class ResidentPaymentsViewModel @JvmOverloads constructor(
    application: Application,
    private val paymentRepository: PaymentRepository = PaymentRepository()
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(ResidentPaymentsUiState())
    val uiState: StateFlow<ResidentPaymentsUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = Channel<PaymentSnackbarEvent>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()

    private val _gatewayCheckoutEvents = Channel<GatewayCheckoutLaunchEvent>(Channel.BUFFERED)
    val gatewayCheckoutEvents = _gatewayCheckoutEvents.receiveAsFlow()

    private var settingsJob: Job? = null
    private var paymentsJob: Job? = null
    private var activeGatewayListenerJob: Job? = null
    private var autoVerifyJob: Job? = null
    private var receiptOcrJob: Job? = null
    private var observedPlotId: String? = null
    private var hasLaunchedCheckoutInBrowser: Boolean = false

    fun observeForResident(user: User?) {
        val plotId = user?.plotId?.trim()?.takeIf { it.isNotEmpty() }
        if (user == null || plotId == null) {
            settingsJob?.cancel()
            paymentsJob?.cancel()
            observedPlotId = null
            _uiState.value = ResidentPaymentsUiState(isLoading = false, currentUser = user)
            return
        }

        _uiState.update { it.copy(currentUser = user) }
        ensureSettingsListener()

        if (plotId == observedPlotId && paymentsJob?.isActive == true) {
            return
        }

        attachPaymentsListener(plotId, showInitialLoader = true)
    }

    fun refresh() {
        val plotId = observedPlotId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }
            ensureSettingsListener()
            attachPaymentsListener(plotId, showInitialLoader = false)
            delay(450)
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    private fun attachPaymentsListener(plotId: String, showInitialLoader: Boolean) {
        observedPlotId = plotId
        paymentsJob?.cancel()
        paymentsJob = viewModelScope.launch {
            if (showInitialLoader) {
                _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            }
            callbackFlow {
                val registration = paymentRepository.listenToPaymentsForPlot(
                    plotId,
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
                        val sorted = payments.sortedByDescending { it.submittedAt }
                        _uiState.update { state ->
                            state.copy(
                                isLoading = false,
                                isRefreshing = false,
                                errorMessage = null,
                                allPayments = sorted,
                                filteredPayments = filterHistory(sorted, state.historyStatusFilter),
                                summary = computeSummary(sorted)
                            )
                        }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                errorMessage = mapError(error as? Exception ?: Exception(error))
                            )
                        }
                    }
                )
            }
        }
    }

    private fun ensureSettingsListener() {
        if (settingsJob?.isActive == true) return
        settingsJob = viewModelScope.launch {
            callbackFlow {
                val registration = paymentRepository.listenToPaymentSettings(
                    object : PaymentRepository.PaymentSettingsListener {
                        override fun onSettingsUpdated(settings: PaymentAccountSettings) {
                            trySend(settings)
                        }

                        override fun onError(exception: Exception) {
                            // Keep empty settings if unavailable; payment screen displays guidance.
                        }
                    }
                )
                awaitClose { registration.remove() }
            }.collect { settings ->
                _uiState.update { state ->
                    val defaultMethod = resolvePreferredMethod(settings, state.form.selectedMethod)
                    state.copy(
                        paymentSettings = settings,
                        form = state.form.copy(selectedMethod = defaultMethod)
                    )
                }
            }
        }
    }

    fun preparePayForm() {
        val settings = _uiState.value.paymentSettings
        activeGatewayListenerJob?.cancel()
        _uiState.update {
            it.copy(
                activeGatewayPaymentId = null,
                activeGatewayPayment = null,
                form = ManualPaymentFormState(
                    selectedMethod = resolvePreferredMethod(settings, Payment.METHOD_BANK_TRANSFER)
                )
            )
        }
    }

    /**
     * Calls the {@code createPayment} Cloud Function, attaches a live listener to the
     * created {@code payments/{paymentId}} document, and emits the checkout URL to open in a Custom Tab.
     */
    fun startOnlineGatewayPayment(billId: String) {
        if (billId.isBlank()) {
            _snackbarEvents.trySend(PaymentSnackbarEvent("Bill ID is missing.", isError = true))
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCreatingGatewaySession = true,
                    activeGatewayPaymentId = null,
                    activeGatewayPayment = null
                )
            }
            try {
                val gatewayServerUrl = _uiState.value.paymentSettings.gatewayServerUrl
                val session = paymentRepository.createGatewayPayment(billId, gatewayServerUrl).await()
                _uiState.update {
                    it.copy(
                        isCreatingGatewaySession = false,
                        activeGatewayPaymentId = session.paymentId
                    )
                }
                observeActiveGatewayPayment(session.paymentId)
                hasLaunchedCheckoutInBrowser = true
                if (session.cachedSession) {
                    _snackbarEvents.trySend(
                        PaymentSnackbarEvent("Resumed active checkout session instantly.")
                    )
                }
                _gatewayCheckoutEvents.trySend(
                    GatewayCheckoutLaunchEvent(
                        paymentId = session.paymentId,
                        checkoutUrl = session.checkoutUrl
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isCreatingGatewaySession = false) }
                _snackbarEvents.trySend(PaymentSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    private fun observeActiveGatewayPayment(paymentId: String) {
        activeGatewayListenerJob?.cancel()
        activeGatewayListenerJob = viewModelScope.launch {
            callbackFlow {
                val reg = paymentRepository.listenToPayment(
                    paymentId,
                    object : PaymentRepository.SinglePaymentListener {
                        override fun onPaymentUpdated(payment: Payment?) {
                            trySend(Result.success(payment))
                        }

                        override fun onError(exception: Exception) {
                            trySend(Result.failure(exception))
                        }
                    }
                )
                awaitClose { reg.remove() }
            }.collect { result ->
                result.fold(
                    onSuccess = { payment ->
                        _uiState.update { it.copy(activeGatewayPayment = payment) }
                        val currentStatus = payment?.status
                        if (currentStatus != null && currentStatus != Payment.STATUS_PENDING) {
                            hasLaunchedCheckoutInBrowser = false
                            autoVerifyJob?.cancel()
                        }
                    },
                    onFailure = { error ->
                        _snackbarEvents.trySend(
                            PaymentSnackbarEvent(
                                mapError(error as? Exception ?: Exception(error)),
                                isError = true
                            )
                        )
                    }
                )
            }
        }
    }

    fun clearActiveGatewaySession() {
        autoVerifyJob?.cancel()
        activeGatewayListenerJob?.cancel()
        hasLaunchedCheckoutInBrowser = false
        _uiState.update {
            it.copy(
                activeGatewayPaymentId = null,
                activeGatewayPayment = null,
                isCheckingGatewayStatus = false
            )
        }
    }

    fun markCheckoutTabOpened() {
        if (_uiState.value.activeGatewayPaymentId != null) {
            hasLaunchedCheckoutInBrowser = true
        }
    }

    /**
     * Automatically reconciles the active gateway payment when the resident returns
     * from Stripe Checkout back to the app (`ON_RESUME`), retrying briefly if needed.
     */
    fun onResumedFromGatewayCheckout() {
        val state = _uiState.value
        val paymentId = state.activeGatewayPaymentId ?: return
        if (!hasLaunchedCheckoutInBrowser) return
        val status = state.activeGatewayPayment?.status
        if (status != null && status != Payment.STATUS_PENDING) return
        if (state.isCheckingGatewayStatus || autoVerifyJob?.isActive == true) return

        hasLaunchedCheckoutInBrowser = false
        autoVerifyJob = viewModelScope.launch {
            val maxAttempts = 3
            for (attempt in 1..maxAttempts) {
                val latestState = _uiState.value
                if (latestState.activeGatewayPaymentId != paymentId) return@launch
                val latestStatus = latestState.activeGatewayPayment?.status
                if (latestStatus != null && latestStatus != Payment.STATUS_PENDING) return@launch

                val resultStatus = runGatewayStatusCheck(paymentId = paymentId, quiet = true)
                if (resultStatus != null && resultStatus != Payment.STATUS_PENDING) {
                    return@launch
                }
                if (attempt < maxAttempts) {
                    delay(1800L)
                }
            }
        }
    }

    /**
     * Reconciles the currently active gateway payment directly with the gateway API
     * via the {@code verifyPaymentStatus} Cloud Function or gateway server.
     */
    fun verifyActiveGatewayStatus() {
        val paymentId = _uiState.value.activeGatewayPaymentId ?: return
        if (_uiState.value.isCheckingGatewayStatus) return
        autoVerifyJob?.cancel()

        viewModelScope.launch {
            runGatewayStatusCheck(paymentId = paymentId, quiet = false)
        }
    }

    private suspend fun runGatewayStatusCheck(paymentId: String, quiet: Boolean): String? {
        _uiState.update { it.copy(isCheckingGatewayStatus = true) }
        return try {
            val gatewayServerUrl = _uiState.value.paymentSettings.gatewayServerUrl
            val result = paymentRepository.verifyGatewayPaymentStatus(paymentId, gatewayServerUrl).await()
            _uiState.update { it.copy(isCheckingGatewayStatus = false) }
            if (result.status == Payment.STATUS_PENDING && !quiet) {
                val statusMessage = if (result.cached) {
                    "Instant check: awaiting confirmation from payment gateway."
                } else {
                    "Still awaiting confirmation from payment gateway."
                }
                _snackbarEvents.trySend(PaymentSnackbarEvent(statusMessage))
            }
            result.status
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update { it.copy(isCheckingGatewayStatus = false) }
            if (!quiet) {
                _snackbarEvents.trySend(PaymentSnackbarEvent(mapError(e), isError = true))
            }
            null
        }
    }

    fun onMethodSelected(method: String) {
        _uiState.update {
            it.copy(form = it.form.copy(selectedMethod = method))
        }
    }

    fun onTransactionIdChanged(value: String) {
        _uiState.update {
            it.copy(form = it.form.copy(transactionId = value, transactionIdError = null))
        }
    }

    fun onAmountChanged(value: String) {
        _uiState.update {
            it.copy(form = it.form.copy(amountText = value))
        }
    }

    fun onReceiptImageSelected(uri: Uri?) {
        receiptOcrJob?.cancel()
        if (uri == null) {
            _uiState.update {
                it.copy(
                    form = it.form.copy(
                        receiptUri = null,
                        receiptError = null,
                        isScanningReceipt = false,
                        ocrDetectedSummary = null
                    )
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                form = it.form.copy(
                    receiptUri = uri,
                    receiptError = null,
                    isScanningReceipt = true,
                    ocrDetectedSummary = null
                )
            )
        }

        receiptOcrJob = viewModelScope.launch {
            try {
                val ocrResult = ReceiptOcrHelper.recognizeFromUri(getApplication(), uri)
                _uiState.update { state ->
                    val current = state.form
                    val nextTid = if (current.transactionId.isBlank() && !ocrResult.transactionId.isNullOrBlank()) {
                        ocrResult.transactionId
                    } else {
                        current.transactionId
                    }
                    val formattedAmount = ocrResult.amountPkr?.let { amt ->
                        if (amt % 1.0 == 0.0) amt.toLong().toString() else amt.toString()
                    }
                    val nextAmount = if (current.amountText.isBlank() && formattedAmount != null) {
                        formattedAmount
                    } else {
                        current.amountText
                    }
                    val summary = when {
                        ocrResult.transactionId != null || ocrResult.amountPkr != null -> {
                            val parts = buildList {
                                ocrResult.amountPkr?.let { add("Amount: PKR ${if (it % 1.0 == 0.0) it.toLong() else it}") }
                                ocrResult.transactionId?.let { add("Ref/TID: $it") }
                            }
                            "Receipt scanned (${parts.joinToString(" • ")})"
                        }
                        else -> "Receipt scanned, no clear amount or TID detected. Please verify fields below."
                    }
                    state.copy(
                        form = current.copy(
                            transactionId = nextTid,
                            amountText = nextAmount,
                            transactionIdError = if (nextTid.isNotBlank()) null else current.transactionIdError,
                            isScanningReceipt = false,
                            ocrDetectedSummary = summary
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { state ->
                    state.copy(
                        form = state.form.copy(
                            isScanningReceipt = false,
                            ocrDetectedSummary = "Could not scan receipt automatically. Please enter details manually."
                        )
                    )
                }
            }
        }
    }

    fun onHistoryStatusFilterSelected(status: String) {
        _uiState.update { state ->
            state.copy(
                historyStatusFilter = status,
                filteredPayments = filterHistory(state.allPayments, status)
            )
        }
    }

    fun submitPayment(bill: Bill, onSuccess: () -> Unit) {
        val resident = _uiState.value.currentUser
        if (resident == null || resident.uid.isNullOrBlank()) {
            _snackbarEvents.trySend(PaymentSnackbarEvent("Resident session unavailable.", isError = true))
            return
        }

        val currentForm = _uiState.value.form
        val validated = validatePaymentForm(
            transactionId = currentForm.transactionId,
            hasReceipt = currentForm.receiptUri != null
        )
        if (validated.first != null || validated.second != null) {
            _uiState.update {
                it.copy(
                    form = it.form.copy(
                        transactionIdError = validated.first,
                        receiptError = validated.second
                    )
                )
            }
            _snackbarEvents.trySend(
                PaymentSnackbarEvent("Please enter transaction ID and upload receipt image.", isError = true)
            )
            return
        }

        val receiptUri = currentForm.receiptUri ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }
            try {
                paymentRepository.submitManualPayment(
                    getApplication(),
                    resident,
                    bill,
                    currentForm.selectedMethod,
                    currentForm.transactionId,
                    receiptUri
                ).await()
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        form = ManualPaymentFormState(
                            selectedMethod = resolvePreferredMethod(
                                it.paymentSettings,
                                currentForm.selectedMethod
                            )
                        )
                    )
                }
                _snackbarEvents.trySend(
                    PaymentSnackbarEvent("Payment submitted! Bill is now PENDING admin verification.")
                )
                onSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSubmitting = false) }
                _snackbarEvents.trySend(PaymentSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    fun downloadPdfReceipt(payment: Payment) {
        viewModelScope.launch {
            _uiState.update { it.copy(isExportingPdf = true) }
            try {
                val saved = PdfReceiptGenerator.saveReceiptToDownloads(getApplication(), payment)
                _uiState.update { it.copy(isExportingPdf = false) }
                _snackbarEvents.trySend(
                    PaymentSnackbarEvent("PDF receipt saved to ${saved.displayLocation}")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isExportingPdf = false) }
                _snackbarEvents.trySend(PaymentSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    fun sharePdfReceipt(payment: Payment) {
        viewModelScope.launch {
            _uiState.update { it.copy(isExportingPdf = true) }
            try {
                val saved = PdfReceiptGenerator.createShareableReceiptUri(getApplication(), payment)
                _uiState.update { it.copy(isExportingPdf = false) }
                PdfReceiptGenerator.launchShareIntent(getApplication(), saved, payment)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isExportingPdf = false) }
                _snackbarEvents.trySend(PaymentSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    fun openPdfReceipt(payment: Payment) {
        viewModelScope.launch {
            _uiState.update { it.copy(isExportingPdf = true) }
            try {
                val saved = PdfReceiptGenerator.createShareableReceiptUri(getApplication(), payment)
                _uiState.update { it.copy(isExportingPdf = false) }
                val opened = PdfReceiptGenerator.launchViewIntent(getApplication(), saved.uri)
                if (!opened) {
                    _snackbarEvents.trySend(
                        PaymentSnackbarEvent(
                            "No PDF viewer app found. You can Download or Share the receipt instead.",
                            isError = true
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isExportingPdf = false) }
                _snackbarEvents.trySend(PaymentSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    fun showCopiedMessage(label: String) {
        _snackbarEvents.trySend(PaymentSnackbarEvent("$label copied to clipboard."))
    }

    companion object {
        internal fun validatePaymentForm(
            transactionId: String,
            hasReceipt: Boolean
        ): Pair<String?, String?> {
            val trimmedTid = transactionId.trim()
            val tidError = when {
                trimmedTid.isEmpty() -> "Transaction / Reference ID is required."
                trimmedTid.length < 4 -> "Enter a valid Transaction ID (at least 4 characters)."
                else -> null
            }
            val receiptError = if (!hasReceipt) {
                "Please upload a screenshot or photo of your payment receipt."
            } else {
                null
            }
            return tidError to receiptError
        }

        internal fun resolvePreferredMethod(
            settings: PaymentAccountSettings,
            currentMethod: String
        ): String {
            val isCurrentConfigured = when (currentMethod) {
                Payment.METHOD_BANK_TRANSFER -> PaymentFormatters.hasBankDetails(settings)
                Payment.METHOD_RAAST -> PaymentFormatters.hasRaastDetails(settings)
                Payment.METHOD_MOBILE_WALLET -> PaymentFormatters.hasWalletDetails(settings)
                else -> false
            }
            if (isCurrentConfigured || !PaymentFormatters.hasAnyConfiguredAccount(settings)) {
                return currentMethod
            }
            return when {
                PaymentFormatters.hasBankDetails(settings) -> Payment.METHOD_BANK_TRANSFER
                PaymentFormatters.hasRaastDetails(settings) -> Payment.METHOD_RAAST
                PaymentFormatters.hasWalletDetails(settings) -> Payment.METHOD_MOBILE_WALLET
                else -> currentMethod
            }
        }

        internal fun filterHistory(
            payments: List<Payment>,
            statusFilter: String
        ): List<Payment> {
            return payments.filter { payment ->
                statusFilter == ResidentPaymentsUiState.FILTER_ALL ||
                    payment.status.equals(statusFilter, ignoreCase = true)
            }.sortedByDescending { it.submittedAt }
        }

        internal fun computeSummary(payments: List<Payment>): ResidentPaymentSummary {
            val settled = payments.filter { PaymentFormatters.isSettled(it) }
            val pending = payments.count { it.status == Payment.STATUS_PENDING }
            val rejected = payments.count {
                it.status == Payment.STATUS_REJECTED || it.status == Payment.STATUS_FAILED
            }
            return ResidentPaymentSummary(
                totalApprovedPkr = settled.sumOf { it.amountPkr },
                approvedCount = settled.size,
                pendingCount = pending,
                rejectedCount = rejected
            )
        }

        private fun mapError(exception: Exception): String {
            return when (exception) {
                is FirebaseNetworkException -> "Network error. Check your internet connection."
                else -> exception.localizedMessage ?: "Failed to process payment."
            }
        }
    }
}
