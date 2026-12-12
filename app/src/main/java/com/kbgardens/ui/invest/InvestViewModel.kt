package com.kbgardens.ui.invest

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.kbgardens.data.model.Listing
import com.kbgardens.data.model.ListingInquiry
import com.kbgardens.data.model.Plot
import com.kbgardens.data.model.User
import com.kbgardens.data.repo.ListingRepository
import com.kbgardens.data.repo.SocietyMapRepository
import com.kbgardens.ui.map.SocietyMapViewModel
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

enum class InvestFilter {
    ALL,
    LIVE,
    RENT,
    RESALE,
    FOR_SALE_PLOTS
}

data class ListingFormState(
    val isEditing: Boolean = false,
    val editingListingId: String? = null,
    val street: String = "St#1",
    val plotNumber: String = "",
    val dimensions: String = "25x50 ft",
    val areaMarlaText: String = "5.0",
    val priceText: String = "",
    val propertyType: String = Listing.TYPE_RESIDENTIAL,
    val purpose: String = Listing.PURPOSE_LIVE,
    val installmentTerms: String = "",
    val status: String = Listing.STATUS_AVAILABLE,
    val monthlyRentText: String = "",
    val possessionStatus: String = "Ready for Possession",
    val description: String = "",
    val plotError: String? = null,
    val priceError: String? = null
)

data class QuestionnaireFormState(
    val isApplied: Boolean = false,
    val budgetText: String = "",
    val goal: String = Listing.PURPOSE_LIVE,
    val timelineText: String = "3",
    val propertyTypeFilter: String? = null,
    val budgetError: String? = null,
    val timelineError: String? = null
)

data class InquiryDialogState(
    val listing: Listing? = null,
    val message: String = "",
    val messageError: String? = null
)

data class InvestSnackbarEvent(
    val message: String,
    val isError: Boolean = false
)

data class InvestUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isSaving: Boolean = false,
    val isAdmin: Boolean = false,
    val currentUser: User? = null,
    val listings: List<Listing> = emptyList(),
    val forSalePlots: List<Plot> = emptyList(),
    val inquiries: List<ListingInquiry> = emptyList(),
    val filter: InvestFilter = InvestFilter.ALL,
    val questionnaire: QuestionnaireFormState = QuestionnaireFormState(),
    val recommendations: List<RecommendedListing> = emptyList(),
    val showListingDialog: Boolean = false,
    val form: ListingFormState = ListingFormState(),
    val listingPendingDelete: Listing? = null,
    val inquiryDialog: InquiryDialogState = InquiryDialogState(),
    val managingInquiry: ListingInquiry? = null,
    val inquiryReplyNote: String = "",
    val inquiryReplyStatus: String = ListingInquiry.STATUS_CONTACTED,
    val errorMessage: String? = null
)

/**
 * ViewModel for the Investment Plan module:
 * - Admin: create/edit/delete listings (plot, size, price, residential/commercial, installment terms, status)
 *   and manage resident inquiries.
 * - Resident: budget/goal/timeline questionnaire, plain-language Kotlin recommender (no invented returns),
 *   and listing inquiry submission.
 */
class InvestViewModel @JvmOverloads constructor(
    private val listingRepository: ListingRepository = ListingRepository(),
    private val mapRepository: SocietyMapRepository = SocietyMapRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(InvestUiState())
    val uiState: StateFlow<InvestUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = Channel<InvestSnackbarEvent>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()

    private var listingsJob: Job? = null
    private var plotsJob: Job? = null
    private var inquiriesJob: Job? = null
    private var currentUserRef: User? = null
    private var observedUserKey: String? = null

    fun observeForUser(user: User?) {
        currentUserRef = user
        val isAdmin = user?.role == User.ROLE_ADMIN
        val key = "${user?.uid.orEmpty()}_${isAdmin}_${user?.plotId.orEmpty()}"
        if (key == observedUserKey &&
            listingsJob?.isActive == true &&
            plotsJob?.isActive == true &&
            inquiriesJob?.isActive == true
        ) {
            return
        }
        observedUserKey = key
        _uiState.update { it.copy(isAdmin = isAdmin, currentUser = user) }
        startListeners(user, isAdmin)
    }

    fun refresh() {
        val user = currentUserRef
        val isAdmin = user?.role == User.ROLE_ADMIN
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }
            startListeners(user, isAdmin)
            delay(450)
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    private fun startListeners(user: User?, isAdmin: Boolean) {
        listingsJob?.cancel()
        listingsJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = it.listings.isEmpty() && it.forSalePlots.isEmpty()) }
            callbackFlow {
                val reg = listingRepository.listenToListings(
                    isAdmin,
                    object : ListingRepository.ListingsListener {
                        override fun onListingsUpdated(listings: MutableList<Listing>) {
                            trySend(Result.success(listings.toList()))
                        }

                        override fun onError(exception: Exception) {
                            trySend(Result.failure(exception))
                        }
                    }
                )
                awaitClose { reg.remove() }
            }.collect { result ->
                result.fold(
                    onSuccess = { items ->
                        _uiState.update { state ->
                            val recs = computeRecommendationsIfApplied(items, state.questionnaire)
                            state.copy(
                                isLoading = false,
                                isRefreshing = false,
                                errorMessage = null,
                                listings = items,
                                recommendations = recs
                            )
                        }
                    },
                    onFailure = { err ->
                        val msg = mapError(err as? Exception ?: Exception(err))
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                errorMessage = msg
                            )
                        }
                    }
                )
            }
        }

        plotsJob?.cancel()
        plotsJob = viewModelScope.launch {
            callbackFlow {
                val listener = object : SocietyMapRepository.PlotsListener {
                    override fun onPlotsUpdated(plots: MutableList<Plot>) {
                        trySend(plots.filter { SocietyMapViewModel.isPlotForSale(it) })
                    }

                    override fun onError(exception: Exception) {
                        // Keep listings visible even if plot listener fails.
                    }
                }
                val reg = if (isAdmin) {
                    mapRepository.listenToAllPlots(listener)
                } else {
                    mapRepository.listenToResidentMapPlots(user?.plotId, listener)
                }
                awaitClose { reg.remove() }
            }.collect { forSale ->
                _uiState.update { it.copy(forSalePlots = forSale) }
            }
        }

        inquiriesJob?.cancel()
        val uid = user?.uid?.trim().orEmpty()
        if (uid.isNotEmpty()) {
            inquiriesJob = viewModelScope.launch {
                callbackFlow {
                    val listener = object : ListingRepository.InquiriesListener {
                        override fun onInquiriesUpdated(inquiries: MutableList<ListingInquiry>) {
                            trySend(inquiries.toList())
                        }

                        override fun onError(exception: Exception) {
                            // Ignore transient listener errors.
                        }
                    }
                    val reg = if (isAdmin) {
                        listingRepository.listenToAllInquiries(listener)
                    } else {
                        listingRepository.listenToInquiriesForResident(uid, listener)
                    }
                    awaitClose { reg.remove() }
                }.collect { list ->
                    _uiState.update { it.copy(inquiries = list) }
                }
            }
        }
    }

    // --- Resident Questionnaire & Recommender ---

    fun onBudgetChanged(value: String) = updateQuestionnaire {
        copy(budgetText = value, budgetError = null)
    }

    fun onGoalSelected(goal: String) = updateQuestionnaire {
        copy(goal = goal)
    }

    fun onTimelineChanged(value: String) = updateQuestionnaire {
        copy(timelineText = value, timelineError = null)
    }

    fun onPropertyTypeFilterSelected(type: String?) = updateQuestionnaire {
        copy(propertyTypeFilter = type)
    }

    private fun updateQuestionnaire(transform: QuestionnaireFormState.() -> QuestionnaireFormState) {
        _uiState.update { it.copy(questionnaire = it.questionnaire.transform()) }
    }

    fun applyQuestionnaire() {
        val current = _uiState.value.questionnaire
        val validated = validateQuestionnaire(current)
        if (validated.budgetError != null || validated.timelineError != null) {
            _uiState.update { it.copy(questionnaire = validated) }
            return
        }

        val applied = validated.copy(isApplied = true)
        val recs = computeRecommendationsIfApplied(_uiState.value.listings, applied)
        _uiState.update {
            it.copy(
                questionnaire = applied,
                recommendations = recs
            )
        }
    }

    fun resetQuestionnaire() {
        _uiState.update {
            it.copy(
                questionnaire = QuestionnaireFormState(),
                recommendations = emptyList()
            )
        }
    }

    // --- Resident Inquiry Submission ---

    fun openInquiryDialog(listing: Listing) {
        _uiState.update {
            it.copy(
                inquiryDialog = InquiryDialogState(
                    listing = listing,
                    message = "I am interested in ${listing.street ?: ""} Plot ${listing.plotNumber ?: ""}. Please share details.",
                    messageError = null
                )
            )
        }
    }

    fun dismissInquiryDialog() {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(inquiryDialog = InquiryDialogState()) }
    }

    fun onInquiryMessageChanged(value: String) {
        _uiState.update {
            it.copy(inquiryDialog = it.inquiryDialog.copy(message = value, messageError = null))
        }
    }

    fun submitInquiry() {
        val state = _uiState.value
        val listing = state.inquiryDialog.listing ?: return
        val user = state.currentUser
        if (user == null || user.uid.isNullOrBlank()) {
            _snackbarEvents.trySend(InvestSnackbarEvent("Sign in to send an inquiry.", isError = true))
            return
        }
        val msgError = validateInquiryMessage(state.inquiryDialog.message)
        if (msgError != null) {
            _uiState.update {
                it.copy(inquiryDialog = it.inquiryDialog.copy(messageError = msgError))
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            try {
                listingRepository.submitInquiry(listing, user, state.inquiryDialog.message).await()
                _uiState.update {
                    it.copy(isSaving = false, inquiryDialog = InquiryDialogState())
                }
                _snackbarEvents.trySend(InvestSnackbarEvent("Inquiry sent to KB Gardens Administration."))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false) }
                _snackbarEvents.trySend(InvestSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    // --- Admin Inquiry Management ---

    fun openManageInquiry(inquiry: ListingInquiry) {
        _uiState.update {
            it.copy(
                managingInquiry = inquiry,
                inquiryReplyNote = inquiry.adminNote.orEmpty(),
                inquiryReplyStatus = if (inquiry.status == ListingInquiry.STATUS_NEW) {
                    ListingInquiry.STATUS_CONTACTED
                } else {
                    inquiry.status ?: ListingInquiry.STATUS_CONTACTED
                }
            )
        }
    }

    fun dismissManageInquiry() {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(managingInquiry = null) }
    }

    fun onInquiryReplyStatusSelected(status: String) {
        _uiState.update { it.copy(inquiryReplyStatus = status) }
    }

    fun onInquiryReplyNoteChanged(value: String) {
        _uiState.update { it.copy(inquiryReplyNote = value) }
    }

    fun saveInquiryUpdate() {
        val state = _uiState.value
        val id = state.managingInquiry?.id ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            try {
                listingRepository.updateInquiryStatus(id, state.inquiryReplyStatus, state.inquiryReplyNote).await()
                _uiState.update { it.copy(isSaving = false, managingInquiry = null) }
                _snackbarEvents.trySend(InvestSnackbarEvent("Inquiry updated."))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false) }
                _snackbarEvents.trySend(InvestSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    // --- Listing Filters & Admin CRUD ---

    fun onFilterSelected(filter: InvestFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun openCreateDialog() {
        _uiState.update {
            it.copy(showListingDialog = true, form = ListingFormState(isEditing = false))
        }
    }

    fun openEditDialog(listing: Listing) {
        _uiState.update {
            it.copy(
                showListingDialog = true,
                form = ListingFormState(
                    isEditing = true,
                    editingListingId = listing.id,
                    street = listing.street ?: "St#1",
                    plotNumber = listing.plotNumber.orEmpty(),
                    dimensions = listing.dimensions ?: "25x50 ft",
                    areaMarlaText = if (listing.areaMarla > 0.0) listing.areaMarla.toString() else "5.0",
                    priceText = formatEditableNumber(listing.pricePkr),
                    propertyType = InvestmentRecommender.resolvePropertyType(listing),
                    purpose = listing.purpose ?: Listing.PURPOSE_LIVE,
                    installmentTerms = listing.installmentTerms.orEmpty(),
                    status = listing.status ?: if (listing.isAvailable) Listing.STATUS_AVAILABLE else Listing.STATUS_SOLD,
                    monthlyRentText = if (listing.estimatedMonthlyRentPkr > 0.0) formatEditableNumber(listing.estimatedMonthlyRentPkr) else "",
                    possessionStatus = listing.possessionStatus ?: "Ready for Possession",
                    description = listing.description.orEmpty()
                )
            )
        }
    }

    fun dismissListingDialog() {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(showListingDialog = false) }
    }

    fun onStreetChanged(value: String) = updateForm { copy(street = value) }
    fun onPlotNumberChanged(value: String) = updateForm { copy(plotNumber = value, plotError = null) }
    fun onDimensionsChanged(value: String) = updateForm { copy(dimensions = value) }
    fun onAreaMarlaChanged(value: String) = updateForm { copy(areaMarlaText = value) }
    fun onPriceChanged(value: String) = updateForm { copy(priceText = value, priceError = null) }
    fun onPropertyTypeSelected(value: String) = updateForm { copy(propertyType = value) }
    fun onPurposeSelected(value: String) = updateForm { copy(purpose = value) }
    fun onInstallmentTermsChanged(value: String) = updateForm { copy(installmentTerms = value) }
    fun onStatusSelected(value: String) = updateForm { copy(status = value) }
    fun onMonthlyRentChanged(value: String) = updateForm { copy(monthlyRentText = value) }
    fun onPossessionChanged(value: String) = updateForm { copy(possessionStatus = value) }
    fun onDescriptionChanged(value: String) = updateForm { copy(description = value) }

    private fun updateForm(transform: ListingFormState.() -> ListingFormState) {
        _uiState.update { it.copy(form = it.form.transform()) }
    }

    fun submitListing() {
        val current = _uiState.value.form
        val validated = validateListingForm(current)
        if (validated.plotError != null || validated.priceError != null) {
            _uiState.update { it.copy(form = validated) }
            return
        }

        val price = validated.priceText.trim().toDouble()
        val areaMarla = validated.areaMarlaText.trim().toDoubleOrNull() ?: 0.0
        val monthlyRent = validated.monthlyRentText.trim().toDoubleOrNull() ?: 0.0
        val dimensions = validated.dimensions.ifBlank { "25x50 ft" }
        val possession = validated.possessionStatus.ifBlank { "Ready for Possession" }

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, form = validated) }
            try {
                if (validated.isEditing) {
                    val listingId = validated.editingListingId
                        ?: throw IllegalStateException("Listing ID missing.")
                    listingRepository.updateListing(
                        listingId,
                        validated.street,
                        validated.plotNumber,
                        dimensions,
                        areaMarla,
                        price,
                        validated.propertyType,
                        validated.purpose,
                        validated.installmentTerms,
                        validated.status,
                        monthlyRent,
                        possession,
                        validated.description
                    ).await()
                    _uiState.update { it.copy(isSaving = false, showListingDialog = false) }
                    _snackbarEvents.trySend(InvestSnackbarEvent("Listing updated."))
                } else {
                    listingRepository.createListing(
                        validated.street,
                        validated.plotNumber,
                        dimensions,
                        areaMarla,
                        price,
                        validated.propertyType,
                        validated.purpose,
                        validated.installmentTerms,
                        validated.status,
                        monthlyRent,
                        possession,
                        validated.description
                    ).await()
                    _uiState.update { it.copy(isSaving = false, showListingDialog = false) }
                    _snackbarEvents.trySend(InvestSnackbarEvent("Listing published."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false) }
                _snackbarEvents.trySend(InvestSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    fun requestDeleteListing(listing: Listing) {
        _uiState.update { it.copy(listingPendingDelete = listing) }
    }

    fun dismissDeleteDialog() {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(listingPendingDelete = null) }
    }

    fun confirmDeleteListing() {
        val id = _uiState.value.listingPendingDelete?.id ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            try {
                listingRepository.deleteListing(id).await()
                _uiState.update { it.copy(isSaving = false, listingPendingDelete = null) }
                _snackbarEvents.trySend(InvestSnackbarEvent("Listing deleted."))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false, listingPendingDelete = null) }
                _snackbarEvents.trySend(InvestSnackbarEvent(mapError(e), isError = true))
            }
        }
    }

    companion object {
        val PURPOSES = listOf(
            Listing.PURPOSE_LIVE,
            Listing.PURPOSE_RENT,
            Listing.PURPOSE_RESALE
        )

        val PROPERTY_TYPES = listOf(
            Listing.TYPE_RESIDENTIAL,
            Listing.TYPE_COMMERCIAL
        )

        val LISTING_STATUSES = listOf(
            Listing.STATUS_AVAILABLE,
            Listing.STATUS_RESERVED,
            Listing.STATUS_SOLD
        )

        val INQUIRY_STATUSES = listOf(
            ListingInquiry.STATUS_NEW,
            ListingInquiry.STATUS_CONTACTED,
            ListingInquiry.STATUS_CLOSED
        )

        internal fun validateListingForm(form: ListingFormState): ListingFormState {
            val plotErr = if (form.plotNumber.trim().isEmpty()) {
                "Enter plot or unit number."
            } else {
                null
            }
            val parsedPrice = form.priceText.trim().toDoubleOrNull()
            val priceErr = if (parsedPrice == null || parsedPrice <= 0.0) {
                "Enter a valid price in PKR."
            } else {
                null
            }
            return form.copy(plotError = plotErr, priceError = priceErr)
        }

        internal fun validateQuestionnaire(form: QuestionnaireFormState): QuestionnaireFormState {
            val rawBudget = form.budgetText.trim()
            val budgetErr = if (rawBudget.isNotEmpty()) {
                val parsed = rawBudget.toDoubleOrNull()
                if (parsed == null || parsed <= 0.0) {
                    "Enter a valid budget greater than 0."
                } else {
                    null
                }
            } else {
                null
            }

            val parsedTimeline = form.timelineText.trim().toIntOrNull()
            val timelineErr = if (parsedTimeline == null || parsedTimeline !in 1..25) {
                "Enter timeline between 1 and 25 years."
            } else {
                null
            }

            return form.copy(budgetError = budgetErr, timelineError = timelineErr)
        }

        internal fun validateInquiryMessage(message: String): String? {
            return if (message.trim().length < 5) {
                "Enter an inquiry message (at least 5 characters)."
            } else {
                null
            }
        }

        internal fun computeRecommendationsIfApplied(
            listings: List<Listing>,
            questionnaire: QuestionnaireFormState
        ): List<RecommendedListing> {
            if (!questionnaire.isApplied) return emptyList()
            val maxBudget = questionnaire.budgetText.trim().toDoubleOrNull()
            val timeline = questionnaire.timelineText.trim().toIntOrNull() ?: 3
            return InvestmentRecommender.recommend(
                listings = listings,
                questionnaire = InvestmentQuestionnaire(
                    maxBudgetPkr = maxBudget,
                    goal = questionnaire.goal,
                    timelineYears = timeline,
                    propertyTypeFilter = questionnaire.propertyTypeFilter
                )
            )
        }

        internal fun filterListings(listings: List<Listing>, filter: InvestFilter): List<Listing> {
            return when (filter) {
                InvestFilter.ALL -> listings
                InvestFilter.LIVE -> listings.filter { it.purpose == Listing.PURPOSE_LIVE }
                InvestFilter.RENT -> listings.filter { it.purpose == Listing.PURPOSE_RENT }
                InvestFilter.RESALE -> listings.filter { it.purpose == Listing.PURPOSE_RESALE }
                InvestFilter.FOR_SALE_PLOTS -> emptyList()
            }
        }

        private fun formatEditableNumber(value: Double): String {
            return if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
        }

        private fun mapError(exception: Exception): String {
            return when (exception) {
                is FirebaseNetworkException -> "Network error. Check your internet connection."
                else -> exception.localizedMessage ?: "Unable to load investment listings."
            }
        }
    }
}
