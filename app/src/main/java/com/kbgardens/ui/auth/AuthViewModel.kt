package com.kbgardens.ui.auth

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.tasks.RuntimeExecutionException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.functions.FirebaseFunctionsException
import com.kbgardens.data.repo.FirestoreRestException
import java.util.concurrent.ExecutionException
import com.kbgardens.data.model.User
import com.kbgardens.data.repo.AuthRepository
import com.kbgardens.data.repo.FirestoreRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Top-level session state resolved on app launch and after authentication actions.
 */
sealed interface AppDestinationState {
    data object Checking : AppDestinationState
    data object NeedsLogin : AppDestinationState
    data class Authenticated(val user: User) : AppDestinationState
    data class MissingUserProfile(
        val uid: String,
        val email: String?
    ) : AppDestinationState
    data class SetupError(
        val message: String,
        val isConfigMissing: Boolean = false
    ) : AppDestinationState
}

/**
 * UI state holder for authentication, forgot-password flow, and automatic admin plot seeding.
 */
data class AuthUiState(
    val destinationState: AppDestinationState = AppDestinationState.Checking,
    val loginEmail: String = "",
    val loginPassword: String = "",
    val loginEmailError: String? = null,
    val loginPasswordError: String? = null,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val showForgotPasswordDialog: Boolean = false,
    val resetPasswordEmail: String = "",
    val isSendingReset: Boolean = false,
    val resetPasswordMessage: String? = null,
    val resetPasswordError: String? = null,
    val isSeedingPlots: Boolean = false,
    val plotSeedStatus: String? = null
)

/**
 * ViewModel managing Firebase Auth session persistence, role-based routing via
 * {@code users/{uid}.role}, missing profile error handling, password reset emails,
 * and St#1–St#11 plot seeding.
 */
class AuthViewModel @JvmOverloads constructor(
    application: Application,
    private val firestoreRepository: FirestoreRepository = FirestoreRepository(),
    private val authRepository: AuthRepository = AuthRepository(firestoreRepository)
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        bootstrapSession(withSplashDelay = true)
    }

    /**
     * Checks Firebase configuration and restores any persisted Firebase Auth session
     * straight to the role's home screen or to a missing-profile error screen.
     */
    fun bootstrapSession(withSplashDelay: Boolean = false) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    destinationState = AppDestinationState.Checking,
                    errorMessage = null
                )
            }

            if (withSplashDelay) {
                delay(1100L)
            }

            if (!authRepository.isFirebaseConfigured(getApplication())) {
                _uiState.update {
                    it.copy(
                        destinationState = AppDestinationState.SetupError(
                            message = "Firebase is not configured yet. Add app/google-services.json (see README.md).",
                            isConfigMissing = true
                        )
                    )
                }
                return@launch
            }

            try {
                val currentUser = authRepository.currentFirebaseUser
                if (currentUser == null) {
                    _uiState.update {
                        it.copy(destinationState = AppDestinationState.NeedsLogin)
                    }
                    return@launch
                }

                val profile = authRepository.getCurrentUserProfile().await()
                if (profile == null) {
                    _uiState.update {
                        it.copy(
                            destinationState = AppDestinationState.MissingUserProfile(
                                uid = currentUser.uid,
                                email = currentUser.email
                            )
                        )
                    }
                    return@launch
                }

                if (!profile.isActive || !isSupportedRole(profile.role)) {
                    authRepository.signOut()
                    _uiState.update {
                        it.copy(
                            destinationState = AppDestinationState.NeedsLogin,
                            errorMessage = if (!profile.isActive) {
                                "Your account is inactive. Contact society administration."
                            } else {
                                "Account role '${profile.role}' is invalid. Contact administration."
                            }
                        )
                    }
                    return@launch
                }

                _uiState.update {
                    it.copy(destinationState = AppDestinationState.Authenticated(profile))
                }
                syncFcmTokenBestEffort()
                if (profile.role == User.ROLE_ADMIN) {
                    seedPlotsIfNeeded()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        destinationState = AppDestinationState.SetupError(
                            message = mapErrorMessage(e)
                        )
                    )
                }
            }
        }
    }

    fun onLoginEmailChanged(value: String) {
        _uiState.update {
            it.copy(loginEmail = value, loginEmailError = null, errorMessage = null)
        }
    }

    fun onLoginPasswordChanged(value: String) {
        _uiState.update {
            it.copy(loginPassword = value, loginPasswordError = null, errorMessage = null)
        }
    }

    fun clearError() {
        _uiState.update {
            it.copy(errorMessage = null, loginEmailError = null, loginPasswordError = null)
        }
    }

    fun openForgotPasswordDialog() {
        _uiState.update {
            it.copy(
                showForgotPasswordDialog = true,
                resetPasswordEmail = it.loginEmail.trim(),
                resetPasswordMessage = null,
                resetPasswordError = null
            )
        }
    }

    fun dismissForgotPasswordDialog() {
        _uiState.update {
            it.copy(
                showForgotPasswordDialog = false,
                isSendingReset = false,
                resetPasswordMessage = null,
                resetPasswordError = null
            )
        }
    }

    fun onResetPasswordEmailChanged(value: String) {
        _uiState.update {
            it.copy(resetPasswordEmail = value, resetPasswordError = null, resetPasswordMessage = null)
        }
    }

    /**
     * Sends a Firebase password reset email to the address entered in the Forgot Password dialog.
     */
    fun sendPasswordReset() {
        val email = _uiState.value.resetPasswordEmail.trim()
        if (!isValidEmail(email)) {
            _uiState.update { it.copy(resetPasswordError = "Enter a valid email address.") }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(isSendingReset = true, resetPasswordError = null, resetPasswordMessage = null)
            }
            try {
                authRepository.sendPasswordResetEmail(email).await()
                _uiState.update {
                    it.copy(
                        isSendingReset = false,
                        resetPasswordMessage = "Password reset link sent to $email. Check your inbox."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSendingReset = false,
                        resetPasswordError = mapErrorMessage(e)
                    )
                }
            }
        }
    }

    /**
     * Authenticates an existing Admin or Resident via Firebase Auth and routes
     * based on {@code users/{uid}.role}. Missing {@code users/{uid}} profiles
     * transition to {@link AppDestinationState.MissingUserProfile}.
     */
    fun signIn() {
        val state = _uiState.value
        val trimmedEmail = state.loginEmail.trim()
        val emailError = if (!isValidEmail(trimmedEmail)) "Enter a valid email address." else null
        val passwordError = if (state.loginPassword.isEmpty()) "Enter your password." else null

        if (emailError != null || passwordError != null) {
            _uiState.update {
                it.copy(
                    loginEmailError = emailError,
                    loginPasswordError = passwordError,
                    errorMessage = null
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSubmitting = true,
                    errorMessage = null,
                    loginEmailError = null,
                    loginPasswordError = null
                )
            }
            try {
                val user = authRepository.signIn(trimmedEmail, state.loginPassword).await()
                if (!isSupportedRole(user.role)) {
                    authRepository.signOut()
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            loginPassword = "",
                            errorMessage = "Account role is invalid. Contact society administration."
                        )
                    }
                    return@launch
                }

                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        loginPassword = "",
                        destinationState = AppDestinationState.Authenticated(user)
                    )
                }
                syncFcmTokenBestEffort()
                if (user.role == User.ROLE_ADMIN) {
                    seedPlotsIfNeeded()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthRepository.MissingUserProfileException) {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        loginPassword = "",
                        destinationState = AppDestinationState.MissingUserProfile(
                            uid = e.uid,
                            email = e.email
                        )
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = mapErrorMessage(e)
                    )
                }
            }
        }
    }

    /**
     * Seeds sample plots for St#1 to St#11 from {@code assets/seed_plots.json}
     * if the {@code plots} collection is currently empty.
     */
    fun seedPlotsIfNeeded() {
        if (_uiState.value.isSeedingPlots) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSeedingPlots = true, plotSeedStatus = null) }
            try {
                val seededCount = firestoreRepository
                    .seedPlotsFromAssetsIfNeeded(getApplication())
                    .await()
                val status = if (seededCount > 0) {
                    "Seeded $seededCount plots across St#1–St#11 (25x50 ft)."
                } else {
                    "Plots collection already populated."
                }
                _uiState.update {
                    it.copy(isSeedingPlots = false, plotSeedStatus = status)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSeedingPlots = false,
                        plotSeedStatus = "Plot seeding skipped: ${mapErrorMessage(e)}"
                    )
                }
            }
        }
    }

    private fun syncFcmTokenBestEffort() {
        viewModelScope.launch {
            try {
                authRepository.syncCurrentUserFcmToken().await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Token sync retries on next launch or onNewToken callback.
            }
        }
    }

    fun signOut() {
        authRepository.signOut()
        _uiState.update {
            AuthUiState(destinationState = AppDestinationState.NeedsLogin)
        }
    }

    companion object {
        private val EMAIL_REGEX =
            Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

        internal fun isValidEmail(email: String): Boolean =
            EMAIL_REGEX.matches(email.trim())

        internal fun validateLoginInput(email: String, password: String): String? {
            if (!isValidEmail(email)) {
                return "Enter a valid email address."
            }
            if (password.length < 8) {
                return "Password must be at least 8 characters long."
            }
            return null
        }

        internal fun isSupportedRole(role: String?): Boolean =
            role == User.ROLE_ADMIN || role == User.ROLE_RESIDENT

        internal fun mapErrorMessage(exception: Exception): String {
            var current: Throwable = exception
            while ((current is RuntimeExecutionException || current is ExecutionException) && current.cause != null) {
                current = current.cause!!
            }
            return when (current) {
                is FirebaseFunctionsException -> when (current.code) {
                    FirebaseFunctionsException.Code.NOT_FOUND ->
                        "Cloud Function is not deployed yet."
                    FirebaseFunctionsException.Code.UNAVAILABLE,
                    FirebaseFunctionsException.Code.DEADLINE_EXCEEDED ->
                        "Unable to reach Firebase Functions. Check your internet connection."
                    else -> current.message ?: "Server error during sign-in."
                }
                is FirebaseFirestoreException -> when (current.code) {
                    FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                        "Firestore permission denied loading your profile (users/{uid}). Deploy firestore.rules and check your user document."
                    FirebaseFirestoreException.Code.UNAVAILABLE,
                    FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> {
                        val reason = current.localizedMessage?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                        "Unable to reach Cloud Firestore$reason. Check your internet connection or Wi-Fi and try again."
                    }
                    else -> current.localizedMessage ?: "Firestore error loading profile."
                }
                is FirestoreRestException -> {
                    if (current.statusName.equals("PERMISSION_DENIED", ignoreCase = true)) {
                        "Firestore permission denied (${current.message}). Deploy firestore.rules and verify App Check."
                    } else {
                        "Firestore error (${current.statusCode}): ${current.message}"
                    }
                }
                is FirebaseAuthException -> when (current.errorCode) {
                    "ERROR_INVALID_CREDENTIAL",
                    "ERROR_WRONG_PASSWORD",
                    "ERROR_USER_NOT_FOUND" -> "Invalid email or password."
                    "ERROR_EMAIL_ALREADY_IN_USE" -> "An account with this email already exists."
                    "ERROR_WEAK_PASSWORD" -> "Password is too weak. Use at least 8 characters."
                    "ERROR_USER_DISABLED" -> "This account has been disabled in Firebase Authentication."
                    "ERROR_OPERATION_NOT_ALLOWED" -> "Email/Password sign-in is disabled in Firebase Console Authentication."
                    "ERROR_TOO_MANY_REQUESTS" -> "Too many failed attempts. Please wait a moment and try again."
                    "ERROR_INVALID_EMAIL" -> "Enter a valid email address."
                    else -> current.localizedMessage ?: "Authentication failed (${current.errorCode})."
                }
                is FirebaseNetworkException ->
                    "Network error. Please check your internet connection and try again."
                else -> current.localizedMessage ?: "An unexpected error occurred."
            }
        }
    }
}
