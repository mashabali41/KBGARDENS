package com.kbgardens.ui.complaints

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.kbgardens.data.model.Complaint
import com.kbgardens.data.model.User
import com.kbgardens.data.repo.ComplaintRepository
import com.kbgardens.data.repo.ResidentRepository
import com.kbgardens.ui.admin.AdminResidentsUiState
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

data class AdminComplaintsUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isSaving: Boolean = false,
    val allComplaints: List<Complaint> = emptyList(),
    val filteredComplaints: List<Complaint> = emptyList(),
    val streets: List<String> = AdminResidentsUiState.DEFAULT_STREETS,
    val statusFilter: String = FILTER_ALL,
    val categoryFilter: String = FILTER_ALL,
    val streetFilter: String = FILTER_ALL,
    val managingComplaintId: String? = null,
    val editStatus: String = Complaint.STATUS_OPEN,
    val replyNote: String = "",
    val replyError: String? = null,
    val loadError: String? = null
) {
    companion object {
        const val FILTER_ALL = "ALL"
    }
}

/**
 * ViewModel for Admin complaints triage: live all-society complaint feed,
 * filtering by status/category/street, status transitions, reply notes, and
 * appending entries to each complaint's {@code statusHistory} array.
 */
class AdminComplaintsViewModel @JvmOverloads constructor(
    private val complaintRepository: ComplaintRepository = ComplaintRepository(),
    private val residentRepository: ResidentRepository = ResidentRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AdminComplaintsUiState())
    val uiState: StateFlow<AdminComplaintsUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = Channel<ComplaintSnackbarEvent>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()

    private var complaintsJob: Job? = null

    init {
        loadStreets()
        observeAllComplaintsLive()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, loadError = null) }
            loadStreets()
            observeAllComplaintsLive()
            delay(450)
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    private fun observeAllComplaintsLive() {
        complaintsJob?.cancel()
        complaintsJob = viewModelScope.launch {
            callbackFlow {
                val registration = complaintRepository.listenToAllComplaints(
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
                                loadError = null,
                                allComplaints = list,
                                filteredComplaints = filterComplaints(
                                    complaints = list,
                                    statusFilter = state.statusFilter,
                                    categoryFilter = state.categoryFilter,
                                    streetFilter = state.streetFilter
                                )
                            )
                        }
                    },
                    onFailure = { err ->
                        val msg = mapError(err as? Exception ?: Exception(err))
                        _uiState.update { it.copy(isLoading = false, isRefreshing = false, loadError = msg) }
                        _snackbarEvents.trySend(ComplaintSnackbarEvent(msg, isError = true))
                    }
                )
            }
        }
    }

    private fun loadStreets() {
        viewModelScope.launch {
            try {
                val plots = residentRepository.getAllPlotsSorted().await()
                val streets = plots.mapNotNull { it.street }.distinct()
                    .ifEmpty { AdminResidentsUiState.DEFAULT_STREETS }
                _uiState.update { it.copy(streets = streets) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Default St#1..St#11 list remains active if plot fetch fails.
            }
        }
    }

    fun onStatusFilterSelected(status: String) {
        _uiState.update { state ->
            state.copy(
                statusFilter = status,
                filteredComplaints = filterComplaints(
                    state.allComplaints,
                    status,
                    state.categoryFilter,
                    state.streetFilter
                )
            )
        }
    }

    fun onCategoryFilterSelected(category: String) {
        _uiState.update { state ->
            state.copy(
                categoryFilter = category,
                filteredComplaints = filterComplaints(
                    state.allComplaints,
                    state.statusFilter,
                    category,
                    state.streetFilter
                )
            )
        }
    }

    fun onStreetFilterSelected(street: String) {
        _uiState.update { state ->
            state.copy(
                streetFilter = street,
                filteredComplaints = filterComplaints(
                    state.allComplaints,
                    state.statusFilter,
                    state.categoryFilter,
                    street
                )
            )
        }
    }

    fun openManageComplaint(complaint: Complaint) {
        _uiState.update {
            it.copy(
                managingComplaintId = complaint.id,
                editStatus = complaint.status ?: Complaint.STATUS_OPEN,
                replyNote = complaint.adminRemarks.orEmpty(),
                replyError = null
            )
        }
    }

    fun dismissManageDialog() {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(managingComplaintId = null, replyError = null) }
    }

    fun onEditStatusSelected(status: String) {
        _uiState.update { it.copy(editStatus = status, replyError = null) }
    }

    fun onReplyNoteChanged(note: String) {
        _uiState.update { it.copy(replyNote = note, replyError = null) }
    }

    fun saveComplaintUpdate(adminUser: User?) {
        val state = _uiState.value
        val complaint = state.allComplaints.firstOrNull { it.id == state.managingComplaintId } ?: return
        val complaintId = complaint.id ?: return

        if (adminUser == null) {
            _snackbarEvents.trySend(
                ComplaintSnackbarEvent("Admin session unavailable.", isError = true)
            )
            return
        }

        val validationError = validateAdminUpdate(
            originalStatus = complaint.status,
            originalReply = complaint.adminRemarks,
            newStatus = state.editStatus,
            newReply = state.replyNote
        )
        if (validationError != null) {
            _uiState.update { it.copy(replyError = validationError) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, replyError = null) }
            try {
                complaintRepository.updateComplaintStatus(
                    complaintId,
                    state.editStatus,
                    state.replyNote,
                    adminUser
                ).await()
                _uiState.update { it.copy(isSaving = false, managingComplaintId = null) }
                _snackbarEvents.trySend(
                    ComplaintSnackbarEvent("Complaint updated to ${state.editStatus}.")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false) }
                _snackbarEvents.trySend(ComplaintSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    companion object {
        internal fun validateAdminUpdate(
            originalStatus: String?,
            originalReply: String?,
            newStatus: String,
            newReply: String
        ): String? {
            val statusChanged = !newStatus.equals(originalStatus, ignoreCase = true)
            val trimmedReply = newReply.trim()
            val replyChanged = trimmedReply != (originalReply ?: "").trim()
            if (!statusChanged && !replyChanged) {
                return "Change the status or update the reply note before saving."
            }
            if (newStatus == Complaint.STATUS_RESOLVED && trimmedReply.isEmpty()) {
                return "Add a brief resolution note before marking as RESOLVED."
            }
            return null
        }

        internal fun filterComplaints(
            complaints: List<Complaint>,
            statusFilter: String,
            categoryFilter: String,
            streetFilter: String
        ): List<Complaint> {
            return complaints.filter { complaint ->
                val matchesStatus = statusFilter == AdminComplaintsUiState.FILTER_ALL ||
                    complaint.status.equals(statusFilter, ignoreCase = true)
                val matchesCategory = categoryFilter == AdminComplaintsUiState.FILTER_ALL ||
                    complaint.category.equals(categoryFilter, ignoreCase = true)
                val matchesStreet = streetFilter == AdminComplaintsUiState.FILTER_ALL ||
                    complaint.street.equals(streetFilter, ignoreCase = true)
                matchesStatus && matchesCategory && matchesStreet
            }
        }

        private fun mapError(exception: Exception): String {
            return when (exception) {
                is FirebaseNetworkException ->
                    "Network error. Check your internet connection."
                else -> exception.localizedMessage ?: "Failed to update complaint."
            }
        }
    }
}
