package com.kbgardens.ui.announcements

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.kbgardens.data.model.Announcement
import com.kbgardens.data.model.User
import com.kbgardens.data.repo.AnnouncementRepository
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

data class AnnouncementSnackbarEvent(
    val message: String,
    val isError: Boolean = false
)

data class AnnouncementsUiState(
    val isLoading: Boolean = true,
    val isSubmitting: Boolean = false,
    val announcements: List<Announcement> = emptyList(),
    val showCreateDialog: Boolean = false,
    val title: String = "",
    val body: String = "",
    val priority: String = Announcement.PRIORITY_NORMAL,
    val titleError: String? = null,
    val bodyError: String? = null,
    val announcementPendingDelete: Announcement? = null,
    val errorMessage: String? = null
)

/**
 * ViewModel providing a live Firestore announcements feed for residents
 * and publishing/deletion controls for admins.
 */
class AnnouncementsViewModel @JvmOverloads constructor(
    private val announcementRepository: AnnouncementRepository = AnnouncementRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AnnouncementsUiState())
    val uiState: StateFlow<AnnouncementsUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = Channel<AnnouncementSnackbarEvent>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()

    private var listenerJob: Job? = null
    private var observedUid: String? = null

    fun observeForSignedInUser(uid: String?) {
        val normalized = uid?.trim()?.takeIf { it.isNotEmpty() }
        if (normalized == null) {
            listenerJob?.cancel()
            observedUid = null
            _uiState.update { it.copy(isLoading = false, announcements = emptyList(), errorMessage = null) }
            return
        }
        if (normalized == observedUid && listenerJob?.isActive == true && _uiState.value.errorMessage == null) {
            return
        }
        observedUid = normalized
        observeAnnouncementsLive()
    }

    fun refresh() {
        if (observedUid == null) return
        viewModelScope.launch {
            observeAnnouncementsLive()
            delay(400)
        }
    }

    private fun observeAnnouncementsLive() {
        listenerJob?.cancel()
        listenerJob = viewModelScope.launch {
            callbackFlow {
                val registration = announcementRepository.listenToAnnouncements(
                    object : AnnouncementRepository.AnnouncementsListener {
                        override fun onAnnouncementsUpdated(announcements: MutableList<Announcement>) {
                            trySend(Result.success(announcements.toList()))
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
                        val sorted = sortForDisplay(list)
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = null,
                                announcements = sorted
                            )
                        }
                    },
                    onFailure = { err ->
                        val msg = mapError(err as? Exception ?: Exception(err))
                        _uiState.update { it.copy(isLoading = false, errorMessage = msg) }
                    }
                )
            }
        }
    }

    fun openCreateDialog() {
        _uiState.update {
            it.copy(
                showCreateDialog = true,
                title = "",
                body = "",
                priority = Announcement.PRIORITY_NORMAL,
                titleError = null,
                bodyError = null
            )
        }
    }

    fun dismissCreateDialog() {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(showCreateDialog = false) }
    }

    fun onTitleChanged(value: String) {
        _uiState.update { it.copy(title = value, titleError = null) }
    }

    fun onBodyChanged(value: String) {
        _uiState.update { it.copy(body = value, bodyError = null) }
    }

    fun onPrioritySelected(priority: String) {
        _uiState.update { it.copy(priority = priority) }
    }

    fun publishAnnouncement(author: User?) {
        if (author == null) {
            _snackbarEvents.trySend(
                AnnouncementSnackbarEvent("Admin session unavailable.", isError = true)
            )
            return
        }

        val state = _uiState.value
        val (titleErr, bodyErr) = validateAnnouncement(state.title, state.body)
        if (titleErr != null || bodyErr != null) {
            _uiState.update { it.copy(titleError = titleErr, bodyError = bodyErr) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, titleError = null, bodyError = null) }
            try {
                announcementRepository.createAnnouncement(
                    state.title,
                    state.body,
                    state.priority,
                    author
                ).await()
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        showCreateDialog = false,
                        title = "",
                        body = ""
                    )
                }
                _snackbarEvents.trySend(
                    AnnouncementSnackbarEvent("Announcement published.")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSubmitting = false) }
                _snackbarEvents.trySend(AnnouncementSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    fun requestDelete(announcement: Announcement) {
        _uiState.update { it.copy(announcementPendingDelete = announcement) }
    }

    fun dismissDeleteDialog() {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(announcementPendingDelete = null) }
    }

    fun confirmDelete() {
        val target = _uiState.value.announcementPendingDelete ?: return
        val id = target.id ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }
            try {
                announcementRepository.deleteAnnouncement(id).await()
                _uiState.update { it.copy(isSubmitting = false, announcementPendingDelete = null) }
                _snackbarEvents.trySend(AnnouncementSnackbarEvent("Announcement deleted."))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSubmitting = false, announcementPendingDelete = null) }
                _snackbarEvents.trySend(AnnouncementSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    companion object {
        val PRIORITIES = listOf(
            Announcement.PRIORITY_NORMAL,
            Announcement.PRIORITY_IMPORTANT,
            Announcement.PRIORITY_URGENT
        )

        internal fun validateAnnouncement(title: String, body: String): Pair<String?, String?> {
            val titleError = if (title.trim().length < 3) {
                "Enter a title (at least 3 characters)."
            } else {
                null
            }
            val bodyError = if (body.trim().length < 5) {
                "Enter announcement details (at least 5 characters)."
            } else {
                null
            }
            return titleError to bodyError
        }

        internal fun sortForDisplay(items: List<Announcement>): List<Announcement> {
            return items.sortedWith(
                compareByDescending<Announcement> {
                    it.isPinned || Announcement.PRIORITY_URGENT.equals(it.priority, ignoreCase = true)
                }.thenByDescending { it.createdAt }
            )
        }

        private fun mapError(exception: Exception): String {
            return when (exception) {
                is FirebaseNetworkException ->
                    "Network error. Check your internet connection."
                else -> exception.localizedMessage ?: "Unable to process announcement."
            }
        }
    }
}
