package com.kbgardens.ui.auth

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.functions.FirebaseFunctionsException
import com.kbgardens.data.model.User
import com.kbgardens.data.repo.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Top-level session & bootstrap state resolved on app launch and after auth changes.
 */
sealed interface AppDestinationState {
    data object Checking : AppDestinationState
    data object NeedsFirstAdminSetup : AppDestinationState
    data object NeedsLogin : AppDestinationState
    data class Authenticated(val user: User) : AppDestinationState
    data class SetupError(
        val message: String,
        val isConfigMissing: Boolean = false
    ) : AppDestinationState
}

/**
 * UI state holder for first-admin initialization, login, and role-based routing.
 */
data class AuthUiState(
    val destinationState: AppDestinationState = AppDestinationState.Checking,
    val loginEmail: String = "",
    val loginPassword: String = "",
    val adminName: String = "",
    val adminEmail: String = "",
    val adminPassword: String = "",
    val adminConfirmPassword: String = "",
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null
)

/**
 * ViewModel coordinating first-launch admin existence verification, secure
 * Cloud Function first-admin provisioning, Firebase Auth sign-in, and role routing.
 */
class AuthViewModel @JvmOverloads constructor(
    application: Application,
    private val authRepository: AuthRepository = AuthRepository()
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        bootstrapSession(withSplashDelay = true)
    }

    /**
     * Checks Firebase configuration, existing authenticated session, and whether
     * the initial administrator account already exists.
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
                delay(1200L)
            }

            if (!authRepository.isFirebaseConfigured(getApplication())) {
                _uiState.update {
                    it.copy(
                        destinationState = AppDestinationState.SetupError(
                            message = "Firebase is not configured yet. Add app/google-services.json and deploy the Cloud Functions & Firestore rules (see README.md).",
                            isConfigMissing = true
                        )
                    )
                }
                return@launch
            }

            try {
                val currentUser = authRepository.currentFirebaseUser
                if (currentUser != null) {
                    val profile = authRepository.getCurrentUserProfile().await()
                    if (profile != null && profile.isActive && isSupportedRole(profile.role)) {
                        _uiState.update {
                            it.copy(destinationState = AppDestinationState.Authenticated(profile))
                        }
                        return@launch
                    } else {
                        authRepository.signOut()
                    }
                }

                val adminExists = authRepository.checkAdminExists().await()
                _uiState.update {
                    it.copy(
                        destinationState = if (adminExists) {
                            AppDestinationState.NeedsLogin
                        } else {
                            AppDestinationState.NeedsFirstAdminSetup
                        }
                    )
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
        _uiState.update { it.copy(loginEmail = value, errorMessage = null) }
    }

    fun onLoginPasswordChanged(value: String) {
        _uiState.update { it.copy(loginPassword = value, errorMessage = null) }
    }

    fun onAdminNameChanged(value: String) {
        _uiState.update { it.copy(adminName = value, errorMessage = null) }
    }

    fun onAdminEmailChanged(value: String) {
        _uiState.update { it.copy(adminEmail = value, errorMessage = null) }
    }

    fun onAdminPasswordChanged(value: String) {
        _uiState.update { it.copy(adminPassword = value, errorMessage = null) }
    }

    fun onAdminConfirmPasswordChanged(value: String) {
        _uiState.update { it.copy(adminConfirmPassword = value, errorMessage = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    /**
     * Creates the initial administrator in Firebase Auth and invokes the protected
     * {@code initializeFirstAdmin} Cloud Function to assign the server-verified role.
     */
    fun registerFirstAdmin() {
        val state = _uiState.value
        val validationError = validateFirstAdminInput(
            name = state.adminName,
            email = state.adminEmail,
            password = state.adminPassword,
            confirmPassword = state.adminConfirmPassword
        )
        if (validationError != null) {
            _uiState.update { it.copy(errorMessage = validationError) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }
            try {
                val createdAdmin = authRepository.registerFirstAdmin(
                    state.adminName,
                    state.adminEmail,
                    state.adminPassword
                ).await()

                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        adminPassword = "",
                        adminConfirmPassword = "",
                        destinationState = AppDestinationState.Authenticated(createdAdmin)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val alreadyInitialized = e is FirebaseFunctionsException &&
                    e.code == FirebaseFunctionsException.Code.ALREADY_EXISTS

                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        adminPassword = "",
                        adminConfirmPassword = "",
                        destinationState = if (alreadyInitialized) {
                            AppDestinationState.NeedsLogin
                        } else {
                            it.destinationState
                        },
                        errorMessage = if (alreadyInitialized) {
                            "An initial Admin account already exists. Please sign in."
                        } else {
                            mapErrorMessage(e)
                        }
                    )
                }
            }
        }
    }

    /**
     * Authenticates an existing Admin or Resident via Firebase Auth and routes
     * according to {@code users/{uid}.role}.
     */
    fun signIn() {
        val state = _uiState.value
        val trimmedEmail = state.loginEmail.trim()
        if (!isValidEmail(trimmedEmail)) {
            _uiState.update { it.copy(errorMessage = "Enter a valid email address.") }
            return
        }
        if (state.loginPassword.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Enter your password.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }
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
            } catch (e: CancellationException) {
                throw e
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

        internal fun validateFirstAdminInput(
            name: String,
            email: String,
            password: String,
            confirmPassword: String
        ): String? {
            if (name.trim().length < 2) {
                return "Enter the administrator's full name (at least 2 characters)."
            }
            if (!isValidEmail(email)) {
                return "Enter a valid email address."
            }
            if (password.length < 8) {
                return "Password must be at least 8 characters long."
            }
            if (password != confirmPassword) {
                return "Passwords do not match."
            }
            return null
        }

        internal fun isSupportedRole(role: String?): Boolean =
            role == User.ROLE_ADMIN || role == User.ROLE_RESIDENT

        private fun mapErrorMessage(exception: Exception): String {
            return when (exception) {
                is FirebaseFunctionsException -> when (exception.code) {
                    FirebaseFunctionsException.Code.NOT_FOUND ->
                        "Admin setup Cloud Function is not deployed yet. Deploy functions first."
                    FirebaseFunctionsException.Code.UNAVAILABLE,
                    FirebaseFunctionsException.Code.DEADLINE_EXCEEDED ->
                        "Unable to reach Firebase Functions. Check your internet connection."
                    else -> exception.message ?: "Server error during admin setup."
                }
                is FirebaseAuthException -> when (exception.errorCode) {
                    "ERROR_INVALID_CREDENTIAL",
                    "ERROR_WRONG_PASSWORD",
                    "ERROR_USER_NOT_FOUND" -> "Invalid email or password."
                    "ERROR_EMAIL_ALREADY_IN_USE" -> "An account with this email already exists."
                    "ERROR_WEAK_PASSWORD" -> "Password is too weak. Use at least 8 characters."
                    "ERROR_USER_DISABLED" -> "This account has been disabled."
                    else -> exception.localizedMessage ?: "Authentication failed."
                }
                is FirebaseNetworkException ->
                    "Network error. Please check your internet connection and try again."
                else -> exception.localizedMessage ?: "An unexpected error occurred."
            }
        }
    }
}
