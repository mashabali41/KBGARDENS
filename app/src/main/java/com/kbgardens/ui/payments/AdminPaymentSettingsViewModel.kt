package com.kbgardens.ui.payments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.kbgardens.data.model.PaymentAccountSettings
import com.kbgardens.data.model.User
import com.kbgardens.data.repo.PaymentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class PaymentSnackbarEvent(
    val message: String,
    val isError: Boolean = false
)

data class PaymentSettingsFormState(
    val bankName: String = "",
    val bankAccountTitle: String = "",
    val bankAccountNumber: String = "",
    val bankIban: String = "",
    val raastId: String = "",
    val raastTitle: String = "",
    val walletProvider: String = "",
    val walletAccountTitle: String = "",
    val walletNumber: String = "",
    val paymentInstructions: String = "",
    val gatewayServerUrl: String = "",
    val bankError: String? = null,
    val raastError: String? = null,
    val walletError: String? = null,
    val gatewayServerUrlError: String? = null,
    val generalError: String? = null
)

data class AdminPaymentSettingsUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val form: PaymentSettingsFormState = PaymentSettingsFormState(),
    val lastUpdatedAt: Long = 0L,
    val loadError: String? = null
)

/**
 * ViewModel for configuring society Bank Transfer, Raast, and Mobile Wallet
 * account details shown to residents when paying bills.
 */
class AdminPaymentSettingsViewModel @JvmOverloads constructor(
    private val paymentRepository: PaymentRepository = PaymentRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AdminPaymentSettingsUiState())
    val uiState: StateFlow<AdminPaymentSettingsUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = Channel<PaymentSnackbarEvent>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()

    private var hasUserEdited = false

    init {
        observeSettings()
    }

    private fun observeSettings() {
        viewModelScope.launch {
            callbackFlow {
                val registration = paymentRepository.listenToPaymentSettings(
                    object : PaymentRepository.PaymentSettingsListener {
                        override fun onSettingsUpdated(settings: PaymentAccountSettings) {
                            trySend(Result.success(settings))
                        }

                        override fun onError(exception: Exception) {
                            trySend(Result.failure(exception))
                        }
                    }
                )
                awaitClose { registration.remove() }
            }.collect { result ->
                result.fold(
                    onSuccess = { settings ->
                        _uiState.update { state ->
                            val nextForm = if (!hasUserEdited || state.isLoading) {
                                fromModel(settings)
                            } else {
                                state.form
                            }
                            state.copy(
                                isLoading = false,
                                loadError = null,
                                lastUpdatedAt = settings.updatedAt,
                                form = nextForm
                            )
                        }
                    },
                    onFailure = { error ->
                        val msg = mapError(error as? Exception ?: Exception(error))
                        _uiState.update { it.copy(isLoading = false, loadError = msg) }
                        _snackbarEvents.trySend(PaymentSnackbarEvent(msg, isError = true))
                    }
                )
            }
        }
    }

    fun onBankNameChanged(value: String) = updateForm {
        copy(bankName = value, bankError = null, generalError = null)
    }

    fun onBankAccountTitleChanged(value: String) = updateForm {
        copy(bankAccountTitle = value, bankError = null, generalError = null)
    }

    fun onBankAccountNumberChanged(value: String) = updateForm {
        copy(bankAccountNumber = value, bankError = null, generalError = null)
    }

    fun onBankIbanChanged(value: String) = updateForm {
        copy(bankIban = value, bankError = null, generalError = null)
    }

    fun onRaastIdChanged(value: String) = updateForm {
        copy(raastId = value, raastError = null, generalError = null)
    }

    fun onRaastTitleChanged(value: String) = updateForm {
        copy(raastTitle = value, raastError = null, generalError = null)
    }

    fun onWalletProviderChanged(value: String) = updateForm {
        copy(walletProvider = value, walletError = null, generalError = null)
    }

    fun onWalletAccountTitleChanged(value: String) = updateForm {
        copy(walletAccountTitle = value, walletError = null, generalError = null)
    }

    fun onWalletNumberChanged(value: String) = updateForm {
        copy(walletNumber = value, walletError = null, generalError = null)
    }

    fun onInstructionsChanged(value: String) = updateForm {
        copy(paymentInstructions = value)
    }

    fun onGatewayServerUrlChanged(value: String) = updateForm {
        copy(gatewayServerUrl = value, gatewayServerUrlError = null, generalError = null)
    }

    private fun updateForm(transform: PaymentSettingsFormState.() -> PaymentSettingsFormState) {
        hasUserEdited = true
        _uiState.update { it.copy(form = it.form.transform()) }
    }

    fun saveSettings(adminUser: User?) {
        if (adminUser == null || adminUser.uid.isNullOrBlank()) {
            _snackbarEvents.trySend(PaymentSnackbarEvent("Admin session not available.", isError = true))
            return
        }

        val validated = validateForm(_uiState.value.form)
        if (validated.bankError != null ||
            validated.raastError != null ||
            validated.walletError != null ||
            validated.gatewayServerUrlError != null ||
            validated.generalError != null
        ) {
            _uiState.update { it.copy(form = validated) }
            _snackbarEvents.trySend(
                PaymentSnackbarEvent(
                    validated.generalError ?: "Please complete the highlighted payment account fields.",
                    isError = true
                )
            )
            return
        }

        val model = toModel(validated)
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, form = validated) }
            try {
                paymentRepository.savePaymentSettings(model, adminUser).await()
                hasUserEdited = false
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        lastUpdatedAt = System.currentTimeMillis()
                    )
                }
                _snackbarEvents.trySend(PaymentSnackbarEvent("Payment account details saved."))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false) }
                _snackbarEvents.trySend(PaymentSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    companion object {
        internal fun fromModel(settings: PaymentAccountSettings): PaymentSettingsFormState {
            return PaymentSettingsFormState(
                bankName = settings.bankName.orEmpty(),
                bankAccountTitle = settings.bankAccountTitle.orEmpty(),
                bankAccountNumber = settings.bankAccountNumber.orEmpty(),
                bankIban = settings.bankIban.orEmpty(),
                raastId = settings.raastId.orEmpty(),
                raastTitle = settings.raastTitle.orEmpty(),
                walletProvider = settings.walletProvider.orEmpty(),
                walletAccountTitle = settings.walletAccountTitle.orEmpty(),
                walletNumber = settings.walletNumber.orEmpty(),
                paymentInstructions = settings.paymentInstructions.orEmpty(),
                gatewayServerUrl = settings.gatewayServerUrl.orEmpty()
            )
        }

        internal fun toModel(form: PaymentSettingsFormState): PaymentAccountSettings {
            return PaymentAccountSettings(
                form.bankName.trim(),
                form.bankAccountTitle.trim(),
                form.bankAccountNumber.trim(),
                form.bankIban.trim(),
                form.raastId.trim(),
                form.raastTitle.trim(),
                form.walletProvider.trim(),
                form.walletAccountTitle.trim(),
                form.walletNumber.trim(),
                form.paymentInstructions.trim(),
                0L,
                null
            ).apply {
                gatewayServerUrl = normalizeGatewayServerUrl(form.gatewayServerUrl)
            }
        }

        internal fun normalizeGatewayServerUrl(raw: String?): String {
            return PaymentRepository.normalizeBaseUrl(raw)
        }

        internal fun isValidGatewayServerUrl(raw: String?): Boolean {
            val trimmed = normalizeGatewayServerUrl(raw)
            if (trimmed.isEmpty()) return true
            val lower = trimmed.lowercase()
            if (lower.startsWith("https://")) {
                return lower.length > "https://".length
            }
            return lower.startsWith("http://localhost") ||
                lower.startsWith("http://127.0.0.1") ||
                lower.startsWith("http://10.0.2.2")
        }

        internal fun validateForm(form: PaymentSettingsFormState): PaymentSettingsFormState {
            val hasAnyBank = form.bankName.isNotBlank() ||
                form.bankAccountTitle.isNotBlank() ||
                form.bankAccountNumber.isNotBlank() ||
                form.bankIban.isNotBlank()
            val bankComplete = form.bankName.isNotBlank() &&
                (form.bankAccountNumber.isNotBlank() || form.bankIban.isNotBlank())
            val bankError = if (hasAnyBank && !bankComplete) {
                "Enter Bank Name and Account Number or IBAN."
            } else {
                null
            }

            val hasAnyRaast = form.raastId.isNotBlank() || form.raastTitle.isNotBlank()
            val raastComplete = form.raastId.isNotBlank()
            val raastError = if (hasAnyRaast && !raastComplete) {
                "Enter the Raast ID / IBAN."
            } else {
                null
            }

            val hasAnyWallet = form.walletProvider.isNotBlank() ||
                form.walletAccountTitle.isNotBlank() ||
                form.walletNumber.isNotBlank()
            val walletComplete = form.walletProvider.isNotBlank() && form.walletNumber.isNotBlank()
            val walletError = if (hasAnyWallet && !walletComplete) {
                "Enter Wallet Provider (e.g. EasyPaisa) and Mobile Number."
            } else {
                null
            }

            val gatewayServerUrlError = if (!isValidGatewayServerUrl(form.gatewayServerUrl)) {
                "Enter a valid HTTPS server URL (e.g. https://kb-gardens-pay.onrender.com)."
            } else {
                null
            }

            val hasGatewayUrl = normalizeGatewayServerUrl(form.gatewayServerUrl).isNotEmpty() &&
                gatewayServerUrlError == null

            val generalError = if (!bankComplete && !raastComplete && !walletComplete && !hasGatewayUrl &&
                bankError == null && raastError == null && walletError == null && gatewayServerUrlError == null
            ) {
                "Configure at least one payment method (Bank, Raast, Mobile Wallet, or Online Gateway URL)."
            } else {
                null
            }

            return form.copy(
                bankError = bankError,
                raastError = raastError,
                walletError = walletError,
                gatewayServerUrlError = gatewayServerUrlError,
                generalError = generalError
            )
        }

        private fun mapError(exception: Exception): String {
            return when (exception) {
                is FirebaseNetworkException -> "Network error. Check your internet connection."
                else -> exception.localizedMessage ?: "Failed to update payment settings."
            }
        }
    }
}
