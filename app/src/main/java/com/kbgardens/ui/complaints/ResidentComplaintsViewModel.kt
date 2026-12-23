package com.kbgardens.ui.complaints

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.kbgardens.BuildConfig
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
    val isAnalyzingPhoto: Boolean = false,
    val visionAnalysis: ComplaintVisionAnalysis? = null,
    val visionError: String? = null,
    val visionServerUrl: String = "",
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
    private val complaintRepository: ComplaintRepository = ComplaintRepository(),
    private val visionClient: ComplaintVisionClient = ComplaintVisionClient()
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        ResidentComplaintsUiState(
            visionServerUrl = visionClient.getServerUrl(application)
        )
    )
    val uiState: StateFlow<ResidentComplaintsUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = Channel<ComplaintSnackbarEvent>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()

    private var listenerJob: Job? = null
    private var triageJob: Job? = null
    private var visionJob: Job? = null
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
        visionJob?.cancel()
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
                selectedPhotoUri = null,
                isAnalyzingPhoto = false,
                visionAnalysis = null,
                visionError = null
            )
        }
    }

    fun dismissCreateDialog() {
        if (_uiState.value.isSubmitting) return
        triageJob?.cancel()
        visionJob?.cancel()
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
        visionJob?.cancel()
        if (uri == null) {
            _uiState.update {
                it.copy(
                    selectedPhotoUri = null,
                    isAnalyzingPhoto = false,
                    visionAnalysis = null,
                    visionError = null
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                selectedPhotoUri = uri,
                visionAnalysis = null,
                visionError = null
            )
        }
        analyzePhoto(uri)
    }

    fun analyzeSelectedPhotoNow() {
        val uri = _uiState.value.selectedPhotoUri ?: return
        visionJob?.cancel()
        analyzePhoto(uri)
    }

    fun updateVisionServerUrl(rawUrl: String): String? {
        if (!ComplaintVisionClient.isValidServerUrl(rawUrl)) {
            return "Enter a valid HTTPS URL, LAN IP (e.g. http://192.168.1.10:8000), http://10.0.2.2:8000, or leave blank."
        }
        val saved = visionClient.saveServerUrl(getApplication(), rawUrl)
        _uiState.update { it.copy(visionServerUrl = saved, visionError = null) }
        val photoUri = _uiState.value.selectedPhotoUri
        if (photoUri != null) {
            visionJob?.cancel()
            analyzePhoto(photoUri)
        }
        return null
    }

    private fun analyzePhoto(uri: Uri) {
        val serverUrl = _uiState.value.visionServerUrl
        visionJob = viewModelScope.launch {
            _uiState.update { it.copy(isAnalyzingPhoto = true, visionError = null) }
            try {
                val analysis = analyzeWithFallback(uri, serverUrl)
                val suggestion = analysis.toTriageSuggestion()
                _uiState.update { state ->
                    if (state.selectedPhotoUri != uri) {
                        state.copy(isAnalyzingPhoto = false)
                    } else {
                        val nextCategory = if (suggestion != null && !state.categoryManuallySelected) {
                            suggestion.suggestedCategory
                        } else {
                            state.selectedCategory
                        }
                        val nextUrgency = if (suggestion != null && !state.urgencyManuallySelected) {
                            suggestion.suggestedUrgency
                        } else {
                            state.selectedUrgency
                        }
                        val nextTriage = if (suggestion != null &&
                            (state.triageSuggestion == null ||
                                state.triageSuggestion.source == ComplaintVisionAnalysis.SOURCE_YOLO ||
                                state.triageSuggestion.source == ComplaintTriageSuggestion.SOURCE_GEMINI)
                        ) {
                            suggestion
                        } else {
                            state.triageSuggestion
                        }
                        state.copy(
                            isAnalyzingPhoto = false,
                            visionAnalysis = analysis,
                            visionError = null,
                            selectedCategory = nextCategory,
                            selectedUrgency = nextUrgency,
                            triageSuggestion = nextTriage
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { state ->
                    if (state.selectedPhotoUri != uri) {
                        state.copy(isAnalyzingPhoto = false)
                    } else {
                        state.copy(
                            isAnalyzingPhoto = false,
                            visionError = mapVisionError(e)
                        )
                    }
                }
            }
        }
    }

    private suspend fun analyzeWithFallback(uri: Uri, serverUrl: String): ComplaintVisionAnalysis {
        val candidateUrls = buildCandidateYoloUrls(serverUrl)
        var lastYoloError: Exception? = null
        for (candidateUrl in candidateUrls) {
            try {
                val result = visionClient.analyzePhoto(getApplication(), uri, candidateUrl)
                if (candidateUrl != serverUrl) {
                    visionClient.saveServerUrl(getApplication(), candidateUrl)
                    _uiState.update { it.copy(visionServerUrl = candidateUrl) }
                }
                return result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastYoloError = e
            }
        }

        var geminiError: Exception? = null
        try {
            return ComplaintTriageHelper.analyzePhotoWithGemini(getApplication(), uri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            geminiError = e
        }

        try {
            ComplaintTriageHelper.analyzePhotoWithOnDeviceOcr(getApplication(), uri)?.let { ocrResult ->
                return ocrResult
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Fall through to combined diagnostic error below.
        }

        throw IllegalStateException(
            buildCombinedVisionFailureMessage(
                attemptedUrl = candidateUrls.firstOrNull().orEmpty(),
                yoloError = lastYoloError,
                geminiError = geminiError
            )
        )
    }

    private fun buildCandidateYoloUrls(savedUrl: String): List<String> = buildList {
        val primary = ComplaintVisionClient.normalizeBaseUrl(savedUrl)
        if (primary.isNotEmpty()) add(primary)
        val buildDefault = ComplaintVisionClient.normalizeBaseUrl(BuildConfig.YOLO_SERVER_URL)
        if (buildDefault.isNotEmpty() && buildDefault != primary) {
            add(buildDefault)
        }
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

        internal fun buildCombinedVisionFailureMessage(
            attemptedUrl: String,
            yoloError: Exception?,
            geminiError: Exception?
        ): String {
            val geminiMsg = geminiError?.localizedMessage?.trim().orEmpty()
            val yoloMsg = yoloError?.localizedMessage?.trim().orEmpty()
            val yoloPart = if (attemptedUrl.isNotBlank()) {
                "YOLO server ($attemptedUrl) unreachable"
            } else if (yoloMsg.isNotEmpty()) {
                yoloMsg
            } else {
                "YOLO server not configured"
            }
            val geminiPart = when {
                geminiMsg.contains("permission denied", ignoreCase = true) ->
                    "Gemini AI denied (enable AI Logic in Firebase Console or connect local YOLO via Server URL)"
                geminiMsg.isNotEmpty() ->
                    "Gemini fallback failed ($geminiMsg)"
                else -> "Gemini fallback unavailable"
            }
            return "$yoloPart; $geminiPart. You can still submit your complaint normally."
        }

        internal fun mapVisionError(exception: Exception): String {
            val msg = exception.localizedMessage?.trim().orEmpty()
            return when {
                msg.contains("You can still submit", ignoreCase = true) -> msg
                msg.contains("not loaded", ignoreCase = true) ||
                    msg.contains("not found", ignoreCase = true) -> msg
                msg.contains("Failed to connect", ignoreCase = true) ||
                    msg.contains("ECONNREFUSED", ignoreCase = true) ||
                    msg.contains("ConnectException", ignoreCase = true) ||
                    msg.contains("timeout", ignoreCase = true) ||
                    msg.contains("timed out", ignoreCase = true) ->
                    "YOLO vision server unreachable and AI photo scan timed out. You can still submit your complaint normally."
                msg.isNotEmpty() -> "$msg You can still submit your complaint normally."
                else -> "Could not analyze photo right now. You can still submit your complaint normally."
            }
        }
    }
}
