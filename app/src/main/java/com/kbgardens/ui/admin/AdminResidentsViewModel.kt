package com.kbgardens.ui.admin

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.kbgardens.data.model.Plot
import com.kbgardens.data.model.User
import com.kbgardens.data.repo.FirestoreRepository
import com.kbgardens.data.repo.ResidentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Joined display model pairing a resident {@link User} with their assigned {@link Plot}.
 */
data class ResidentListItem(
    val user: User,
    val plot: Plot?
)

/**
 * Form state backing both Add Resident and Edit Resident dialogs.
 */
data class ResidentFormState(
    val isEditing: Boolean = false,
    val editingUid: String? = null,
    val previousPlotId: String? = null,
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val selectedStreet: String = "St#1",
    val selectedPlotId: String = "",
    val temporaryPassword: String = "",
    val nameError: String? = null,
    val emailError: String? = null,
    val phoneError: String? = null,
    val plotError: String? = null,
    val passwordError: String? = null
)

/**
 * One-shot snackbar event emitted for resident CRUD successes and errors.
 */
data class ResidentSnackbarEvent(
    val message: String,
    val isError: Boolean = false
)

/**
 * Full UI state for the Admin Residents management screen.
 */
data class AdminResidentsUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val searchQuery: String = "",
    val allResidents: List<ResidentListItem> = emptyList(),
    val filteredResidents: List<ResidentListItem> = emptyList(),
    val allPlots: List<Plot> = emptyList(),
    val streets: List<String> = DEFAULT_STREETS,
    val showFormDialog: Boolean = false,
    val formState: ResidentFormState = ResidentFormState(),
    val residentPendingToggle: ResidentListItem? = null,
    val loadError: String? = null
) {
    companion object {
        val DEFAULT_STREETS: List<String> = (1..11).map { "St#$it" }
    }
}

/**
 * ViewModel for managing KB Gardens residents: listing, searching by name/street/plot,
 * creating Auth+Firestore resident accounts without logging out the admin, editing
 * profile/plot assignments, and deactivating/reactivating resident accounts.
 */
class AdminResidentsViewModel @JvmOverloads constructor(
    application: Application,
    private val firestoreRepository: FirestoreRepository = FirestoreRepository(),
    private val residentRepository: ResidentRepository = ResidentRepository(firestoreRepository)
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(AdminResidentsUiState())
    val uiState: StateFlow<AdminResidentsUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = Channel<ResidentSnackbarEvent>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()

    init {
        loadResidentsAndPlots()
    }

    /**
     * Loads residents and plots from Firestore (seeding St#1–St#11 plots if empty).
     */
    fun loadResidentsAndPlots() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            try {
                firestoreRepository.seedPlotsFromAssetsIfNeeded(getApplication()).await()

                val residentsDeferred = async { residentRepository.getAllResidents().await() }
                val plotsDeferred = async { residentRepository.getAllPlotsSorted().await() }

                val residents = residentsDeferred.await()
                val plots = plotsDeferred.await()
                val plotsById = plots.associateBy { it.id }

                val items = residents.map { user ->
                    ResidentListItem(
                        user = user,
                        plot = user.plotId?.let { plotsById[it] }
                    )
                }

                val availableStreets = plots
                    .mapNotNull { it.street }
                    .distinct()
                    .ifEmpty { AdminResidentsUiState.DEFAULT_STREETS }

                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        allResidents = items,
                        filteredResidents = filterResidents(items, state.searchQuery),
                        allPlots = plots,
                        streets = availableStreets,
                        loadError = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = mapError(e)
                _uiState.update { it.copy(isLoading = false, loadError = message) }
                _snackbarEvents.trySend(ResidentSnackbarEvent(message, isError = true))
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { state ->
            state.copy(
                searchQuery = query,
                filteredResidents = filterResidents(state.allResidents, query)
            )
        }
    }

    fun openAddResidentForm() {
        val state = _uiState.value
        val defaultStreet = state.streets.firstOrNull { street ->
            plotsForStreet(state.allPlots, street).any { isPlotSelectable(it, editingUid = null) }
        } ?: state.streets.firstOrNull() ?: "St#1"

        val defaultPlotId = plotsForStreet(state.allPlots, defaultStreet)
            .firstOrNull { isPlotSelectable(it, editingUid = null) }
            ?.id
            .orEmpty()

        _uiState.update {
            it.copy(
                showFormDialog = true,
                formState = ResidentFormState(
                    isEditing = false,
                    selectedStreet = defaultStreet,
                    selectedPlotId = defaultPlotId
                )
            )
        }
    }

    fun openEditResidentForm(item: ResidentListItem) {
        val state = _uiState.value
        val currentStreet = item.plot?.street
            ?: state.streets.firstOrNull()
            ?: "St#1"
        _uiState.update {
            it.copy(
                showFormDialog = true,
                formState = ResidentFormState(
                    isEditing = true,
                    editingUid = item.user.uid,
                    previousPlotId = item.user.plotId,
                    name = item.user.name.orEmpty(),
                    email = item.user.email.orEmpty(),
                    phone = item.user.phone.orEmpty(),
                    selectedStreet = currentStreet,
                    selectedPlotId = item.user.plotId.orEmpty()
                )
            )
        }
    }

    fun dismissFormDialog() {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(showFormDialog = false) }
    }

    fun onFormNameChanged(value: String) {
        _uiState.update {
            it.copy(formState = it.formState.copy(name = value, nameError = null))
        }
    }

    fun onFormEmailChanged(value: String) {
        _uiState.update {
            it.copy(formState = it.formState.copy(email = value, emailError = null))
        }
    }

    fun onFormPhoneChanged(value: String) {
        _uiState.update {
            it.copy(formState = it.formState.copy(phone = value, phoneError = null))
        }
    }

    fun onFormPasswordChanged(value: String) {
        _uiState.update {
            it.copy(formState = it.formState.copy(temporaryPassword = value, passwordError = null))
        }
    }

    fun onFormStreetSelected(street: String) {
        val state = _uiState.value
        val editingUid = state.formState.editingUid
        val matchingPlots = plotsForStreet(state.allPlots, street)
        val firstSelectable = matchingPlots.firstOrNull { isPlotSelectable(it, editingUid) }
            ?: matchingPlots.firstOrNull()

        _uiState.update {
            it.copy(
                formState = it.formState.copy(
                    selectedStreet = street,
                    selectedPlotId = firstSelectable?.id.orEmpty(),
                    plotError = null
                )
            )
        }
    }

    fun onFormPlotSelected(plotId: String) {
        _uiState.update {
            it.copy(formState = it.formState.copy(selectedPlotId = plotId, plotError = null))
        }
    }

    /**
     * Validates all form fields and either creates a new resident account or updates
     * the existing resident's profile and plot assignment.
     */
    fun submitResidentForm() {
        val state = _uiState.value
        val form = state.formState
        val validated = validateResidentForm(form, state.allPlots)

        if (hasErrors(validated)) {
            _uiState.update { it.copy(formState = validated) }
            _snackbarEvents.trySend(
                ResidentSnackbarEvent("Please fix the highlighted form errors.", isError = true)
            )
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, formState = validated) }
            try {
                if (form.isEditing) {
                    val uid = form.editingUid
                        ?: throw IllegalStateException("Resident UID is missing.")
                    residentRepository.updateResident(
                        uid,
                        form.name,
                        form.phone,
                        form.previousPlotId,
                        form.selectedPlotId
                    ).await()
                    _uiState.update { it.copy(isSaving = false, showFormDialog = false) }
                    _snackbarEvents.trySend(
                        ResidentSnackbarEvent("Updated ${form.name.trim()}'s profile.")
                    )
                } else {
                    residentRepository.createResident(
                        getApplication(),
                        form.name,
                        form.email,
                        form.phone,
                        form.selectedPlotId,
                        form.temporaryPassword
                    ).await()
                    val selectedPlot = state.allPlots.firstOrNull { it.id == form.selectedPlotId }
                    val plotLabel = if (selectedPlot != null) {
                        "${selectedPlot.street}, Plot ${selectedPlot.plotNumber}"
                    } else {
                        form.selectedPlotId
                    }
                    _uiState.update { it.copy(isSaving = false, showFormDialog = false) }
                    _snackbarEvents.trySend(
                        ResidentSnackbarEvent("Resident ${form.name.trim()} created ($plotLabel).")
                    )
                }
                loadResidentsAndPlots()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val errorMsg = mapError(e)
                _uiState.update { it.copy(isSaving = false) }
                _snackbarEvents.trySend(ResidentSnackbarEvent(errorMsg, isError = true))
            }
        }
    }

    fun requestToggleActive(item: ResidentListItem) {
        _uiState.update { it.copy(residentPendingToggle = item) }
    }

    fun dismissToggleDialog() {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(residentPendingToggle = null) }
    }

    /**
     * Toggles {@code users/{uid}.active} between active and inactive.
     */
    fun confirmToggleActive() {
        val target = _uiState.value.residentPendingToggle ?: return
        val uid = target.user.uid ?: return
        val nextActive = !target.user.isActive

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            try {
                residentRepository.setResidentActive(uid, nextActive).await()
                val label = target.user.name?.takeIf { it.isNotBlank() } ?: target.user.email.orEmpty()
                val message = if (nextActive) {
                    "$label has been reactivated."
                } else {
                    "$label has been deactivated and blocked from login."
                }
                _uiState.update {
                    it.copy(isSaving = false, residentPendingToggle = null)
                }
                _snackbarEvents.trySend(ResidentSnackbarEvent(message))
                loadResidentsAndPlots()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false, residentPendingToggle = null) }
                _snackbarEvents.trySend(
                    ResidentSnackbarEvent(mapError(e), isError = true)
                )
            }
        }
    }

    companion object {
        private val EMAIL_REGEX =
            Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

        internal fun plotsForStreet(plots: List<Plot>, street: String): List<Plot> =
            plots.filter { it.street.equals(street, ignoreCase = true) }

        internal fun isPlotSelectable(plot: Plot, editingUid: String?): Boolean {
            if (!Plot.STATUS_OCCUPIED.equals(plot.status, ignoreCase = true)) {
                return true
            }
            val ownerUid = plot.residentUid
            return ownerUid.isNullOrBlank() || (editingUid != null && editingUid == ownerUid)
        }

        internal fun filterResidents(
            items: List<ResidentListItem>,
            query: String
        ): List<ResidentListItem> {
            val trimmed = query.trim().lowercase()
            if (trimmed.isEmpty()) return items

            return items.filter { item ->
                val name = item.user.name.orEmpty().lowercase()
                val email = item.user.email.orEmpty().lowercase()
                val street = item.plot?.street.orEmpty().lowercase()
                val plotNumber = item.plot?.plotNumber.orEmpty().lowercase()
                val plotId = item.user.plotId.orEmpty().lowercase()
                val combinedLocation = "$street $plotNumber plot $plotNumber".lowercase()

                name.contains(trimmed) ||
                    email.contains(trimmed) ||
                    street.contains(trimmed) ||
                    plotNumber.contains(trimmed) ||
                    plotId.contains(trimmed) ||
                    combinedLocation.contains(trimmed)
            }
        }

        internal fun validateResidentForm(
            form: ResidentFormState,
            plots: List<Plot>
        ): ResidentFormState {
            val nameError = if (form.name.trim().length < 2) {
                "Enter full name (at least 2 characters)."
            } else {
                null
            }

            val emailError = if (!form.isEditing && !EMAIL_REGEX.matches(form.email.trim())) {
                "Enter a valid email address."
            } else {
                null
            }

            val digitsOnly = form.phone.replace(Regex("[^0-9]"), "")
            val phoneError = if (digitsOnly.length < 10 || digitsOnly.length > 15) {
                "Enter a valid phone number (10–15 digits)."
            } else {
                null
            }

            val selectedPlot = plots.firstOrNull { it.id == form.selectedPlotId }
            val plotError = when {
                form.selectedPlotId.isBlank() || selectedPlot == null ->
                    "Select a street and plot number."
                !isPlotSelectable(selectedPlot, form.editingUid) ->
                    "Plot ${selectedPlot.plotNumber} on ${selectedPlot.street} is already occupied."
                else -> null
            }

            val passwordError = if (!form.isEditing && form.temporaryPassword.length < 8) {
                "Temporary password must be at least 8 characters."
            } else {
                null
            }

            return form.copy(
                nameError = nameError,
                emailError = emailError,
                phoneError = phoneError,
                plotError = plotError,
                passwordError = passwordError
            )
        }

        internal fun hasErrors(form: ResidentFormState): Boolean =
            form.nameError != null ||
                form.emailError != null ||
                form.phoneError != null ||
                form.plotError != null ||
                form.passwordError != null

        private fun mapError(exception: Exception): String {
            return when (exception) {
                is FirebaseAuthException -> when (exception.errorCode) {
                    "ERROR_EMAIL_ALREADY_IN_USE" ->
                        "A Firebase account with this email already exists."
                    "ERROR_INVALID_EMAIL" -> "The email address is invalid."
                    "ERROR_WEAK_PASSWORD" ->
                        "Temporary password is too weak. Use at least 8 characters."
                    else -> exception.localizedMessage ?: "Authentication error."
                }
                is FirebaseNetworkException ->
                    "Network error. Check your internet connection and try again."
                else -> exception.localizedMessage ?: "Operation failed."
            }
        }
    }
}
