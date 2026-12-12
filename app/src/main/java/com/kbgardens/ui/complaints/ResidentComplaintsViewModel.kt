package com.kbgardens.ui.complaints

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.kbgardens.data.model.Complaint
import com.kbgardens.data.model.Plot
import com.kbgardens.data.model.User
import com.kbgardens.data.repo.ComplaintRepository
import com.kbgardens.data.repo.FirestoreRepository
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

data class ComplaintSnackbarEvent(
    val message: String,
    val isError: Boolean = false
)

data class ResidentComplaintsUiState(
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isSubmitting: Boolean = false,
    val currentUser: User? = null,
    val residentPlot: Plot? = null,
    val allComplaints: List<Complaint> = emptyList(),
    val filteredComplaints: List<Complaint> = emptyList(),
    val statusFilter: String = FILTER_ALL,
    val showCreateDialog: Boolean = false,
    val selectedCategory: String = Complaint.CATEGORY_WATER,
    val selectedUrgency: String = Complaint.URGENCY_MEDIUM,
    val categoryManuallySelected: Boolean = false,
    val urgencyManuallySelected: Boolean = false,
    val isTriaging: Boolean = false,
    val triageSuggestion: ComplaintTriageSuggestion? = null,
    val description: String = "",
    val descriptionError: String? = null,
    val selectedPhotoUri: Uri? = null,
    val selectedDetailComplaintId: String? = null,
    val errorMessage: String? = null
) {
    companion object {
        const val FILTER_ALL = "ALL"
    }
}

/**
 * ViewModel for Resident "My Complaints" live list, complaint submission with
 * compressed optional photo upload, and status history viewing.
 */
class ResidentComplaintsViewModel @JvmOverloads constructor(
    application: Application,
    private val firestoreRepository: FirestoreRepository = FirestoreRepository(),
    private val complaintRepository: ComplaintRepository = ComplaintRepository()
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(ResidentComplaintsUiState())
    val uiState: StateFlow<ResidentComplaintsUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = Channel<ComplaintSnackbarEvent>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()

    private var listenerJob: Job? = null
    private var triageJob: Job? = null
    private var observedPlotId: String? = null

    fun observeForUser(user: User?) {
        _uiState.update { it.copy(currentUser = user) }
        val plotId = user?.plotId?.trim()?.takeIf { it.isNotEmpty() }
        if (plotId == null) {
            listenerJob?.cancel()
            observedPlotId = null
            _uiState.update {
                it.copy(
                    isLoading = false,
                    residentPlot = null,
                    allComplaints = emptyList(),
                    filteredComplaints = emptyList()
                )
            }
            return
        }

        if (plotId == observedPlotId && listenerJob?.isActive == true) {
            return
        }

        observedPlotId = plotId
        loadPlotDetails(plotId)
        attachComplaintsListener(plotId, showInitialLoader = true)
    }

    fun refresh() {
        val plotId = observedPlotId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }
            loadPlotDetails(plotId)
            attachComplaintsListener(plotId, showInitialLoader = false)
            delay(450)
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    private fun attachComplaintsListener(plotId: String, showInitialLoader: Boolean) {
        listenerJob?.cancel()
        listenerJob = viewModelScope.launch {
            if (showInitialLoader) {
                _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            }

            callbackFlow {
                val registration = complaintRepository.listenToComplaintsForPlot(
                    plotId,
                    object : ComplaintRepository.ComplaintsListener {
                        override fun onComplaintsUpdated(complaints: MutableList<Complaint>) {
                            trySend(Result.success(complaints.toList()))
                        }

                        override fun onError(exception: Exception) {
                            trySend(Result.failure(exception))
                        }
                    }
                )
                awaitClose { registration.remove() }
            }.collect { result ->
                result.fold(
                    onSuccess = { list ->
                        _uiState.update { state ->
                            state.copy(
                                isLoading = false,
                                isRefreshing = false,
                                errorMessage = null,
                                allComplaints = list,
                                filteredComplaints = filterComplaintsByStatus(list, state.statusFilter)
                            )
                        }
                    },
                    onFailure = { err ->
                        val msg = mapError(err as? Exception ?: Exception(err))
                        _uiState.update { it.copy(isLoading = false, isRefreshing = false, errorMessage = msg) }
                    }
                )
            }
        }
    }

    private fun loadPlotDetails(plotId: String) {
        viewModelScope.launch {
            try {
                val plot = firestoreRepository.getPlotById(plotId).await()
                _uiState.update { it.copy(residentPlot = plot) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Plot metadata is optional fallback; complaint submission handles null Plot cleanly.
            }
        }
    }

    fun onStatusFilterSelected(status: String) {
        _uiState.update { state ->
            state.copy(
                statusFilter = status,
                filteredComplaints = filterComplaintsByStatus(state.allComplaints, status)
            )
        }
    }

    fun openCreateDialog() {
        triageJob?.cancel()
        _uiState.update {
            it.copy(
                showCreateDialog = true,
                selectedCategory = Complaint.CATEGORY_WATER,
                selectedUrgency = Complaint.URGENCY_MEDIUM,
                categoryManuallySelected = false,
                urgencyManuallySelected = false,
                isTriaging = false,
                triageSuggestion = null,
                description = "",
                descriptionError = null,
                selectedPhotoUri = null
            )
        }
    }

    fun dismissCreateDialog() {
        if (_uiState.value.isSubmitting) return
        triageJob?.cancel()
        _uiState.update { it.copy(showCreateDialog = false) }
    }

    fun onCategorySelected(category: String) {
        _uiState.update {
            it.copy(selectedCategory = category, categoryManuallySelected = true)
        }
    }

    fun onUrgencySelected(urgency: String) {
        _uiState.update {
            it.copy(selectedUrgency = urgency, urgencyManuallySelected = true)
        }
    }

    fun onDescriptionChanged(value: String) {
        _uiState.update { it.copy(description = value, descriptionError = null) }
        triageJob?.cancel()
        if (value.trim().length >= 12) {
            triageJob = viewModelScope.launch {
                delay(700L)
                runAiTriage(value, applySuggestion = true)
            }
        }
    }

    fun requestAiTriageNow() {
        val desc = _uiState.value.description
        if (desc.trim().length < 8) {
            _snackbarEvents.trySend(
                ComplaintSnackbarEvent("Enter at least 8 characters for AI triage suggestion.", isError = true)
            )
            return
        }
        triageJob?.cancel()
        triageJob = viewModelScope.launch {
            runAiTriage(desc, applySuggestion = true, forceOverrideManual = true)
        }
    }

    private suspend fun runAiTriage(
        description: String,
        applySuggestion: Boolean,
        forceOverrideManual: Boolean = false
    ) {
        _uiState.update { it.copy(isTriaging = true) }
        try {
            val suggestion = ComplaintTriageHelper.suggestTriage(description)
            _uiState.update { state ->
                if (state.description.trim() != description.trim() && !forceOverrideManual) {
                    state.copy(isTriaging = false)
                } else {
                    val nextCategory = if (applySuggestion && (forceOverrideManual || !state.categoryManuallySelected)) {
                        suggestion.suggestedCategory
                    } else {
                        state.selectedCategory
                    }
                    val nextUrgency = if (applySuggestion && (forceOverrideManual || !state.urgencyManuallySelected)) {
                        suggestion.suggestedUrgency
                    } else {
                        state.selectedUrgency
                    }
                    state.copy(
                        isTriaging = false,
                        triageSuggestion = suggestion,
                        selectedCategory = nextCategory,
                        selectedUrgency = nextUrgency
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _uiState.update { it.copy(isTriaging = false) }
        }
    }

    fun onPhotoSelected(uri: Uri?) {
        _uiState.update { it.copy(selectedPhotoUri = uri) }
    }

    fun openComplaintDetail(complaintId: String) {
        _uiState.update { it.copy(selectedDetailComplaintId = complaintId) }
    }

    fun closeComplaintDetail() {
        _uiState.update { it.copy(selectedDetailComplaintId = null) }
    }

    fun submitComplaint() {
        val state = _uiState.value
        val user = state.currentUser
        if (user == null || user.plotId.isNullOrBlank()) {
            _snackbarEvents.trySend(
                ComplaintSnackbarEvent("No plot is assigned to your profile.", isError = true)
            )
            return
        }

        val validationError = validateDescription(state.description)
        if (validationError != null) {
            _uiState.update { it.copy(descriptionError = validationError) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, descriptionError = null) }
            try {
                val effectiveTriage = state.triageSuggestion
                    ?: ComplaintTriageHelper.suggestTriage(state.description)
                complaintRepository.submitComplaint(
                    getApplication(),
                    user,
                    state.residentPlot,
                    state.selectedCategory,
                    state.description,
                    state.selectedPhotoUri,
                    state.selectedUrgency,
                    effectiveTriage.suggestedCategory,
                    effectiveTriage.suggestedUrgency,
                    effectiveTriage.reason
                ).await()

                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        showCreateDialog = false,
                        description = "",
                        selectedPhotoUri = null,
                        triageSuggestion = null
                    )
                }
                _snackbarEvents.trySend(
                    ComplaintSnackbarEvent("Complaint submitted with status OPEN.")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSubmitting = false) }
                _snackbarEvents.trySend(
                    ComplaintSnackbarEvent(mapError(e), isError = true)
                )
            }
        }
    }

    companion object {
        internal fun validateDescription(description: String): String? {
            if (description.trim().length < 10) {
                return "Describe the issue in at least 10 characters."
            }
            return null
        }

        internal fun filterComplaintsByStatus(
            complaints: List<Complaint>,
            statusFilter: String
        ): List<Complaint> {
            if (statusFilter == ResidentComplaintsUiState.FILTER_ALL) return complaints
            return complaints.filter { it.status.equals(statusFilter, ignoreCase = true) }
        }

        private fun mapError(exception: Exception): String {
            return when (exception) {
                is FirebaseNetworkException ->
                    "Network error. Check your internet connection."
                else -> exception.localizedMessage ?: "Failed to process complaint."
            }
        }
    }
}
