package com.kbgardens.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.kbgardens.R
import com.kbgardens.data.model.Listing
import com.kbgardens.data.model.ListingInquiry
import com.kbgardens.data.model.Plot
import com.kbgardens.data.model.User
import com.kbgardens.ui.bills.BillFormatters
import com.kbgardens.ui.invest.InvestFilter
import com.kbgardens.ui.invest.InvestViewModel
import com.kbgardens.ui.invest.InvestmentRecommender
import com.kbgardens.ui.invest.ListingFormState
import com.kbgardens.ui.invest.QuestionnaireFormState
import com.kbgardens.ui.payments.PaymentFormatters
import com.kbgardens.ui.settings.kbString
import com.kbgardens.ui.theme.KbGold

/**
 * Investment Plan screen:
 * - Admin: full CRUD on listings (plot, size, price, Residential/Commercial, installment terms, status)
 *   plus incoming resident inquiry management.
 * - Resident: budget/goal/timeline questionnaire, plain-language Kotlin recommender (no invented returns),
 *   visible "Not financial advice" notice, and listing inquiry submission.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvestScreen(
    currentUser: User?,
    onOpenSocietyMap: () -> Unit,
    investViewModel: InvestViewModel = viewModel()
) {
    val uiState by investViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var lastSnackbarError by remember { mutableStateOf(false) }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showMasterPlanDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val masterPlanBitmap by produceState<Bitmap?>(initialValue = null, context) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open("society_map.png").use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()
        }
    }

    if (showMasterPlanDialog && masterPlanBitmap != null) {
        MasterPlanFullscreenDialog(
            bitmap = masterPlanBitmap!!,
            onDismiss = { showMasterPlanDialog = false }
        )
    }

    LaunchedEffect(currentUser?.uid, currentUser?.role, currentUser?.plotId) {
        investViewModel.observeForUser(currentUser)
    }

    LaunchedEffect(Unit) {
        investViewModel.snackbarEvents.collect { event ->
            lastSnackbarError = event.isError
            snackbarHostState.showSnackbar(
                message = event.message,
                duration = SnackbarDuration.Short
            )
        }
    }

    if (uiState.showListingDialog && uiState.isAdmin) {
        ListingFormDialog(
            form = uiState.form,
            isSaving = uiState.isSaving,
            onStreetChanged = investViewModel::onStreetChanged,
            onPlotNumberChanged = investViewModel::onPlotNumberChanged,
            onDimensionsChanged = investViewModel::onDimensionsChanged,
            onAreaMarlaChanged = investViewModel::onAreaMarlaChanged,
            onPriceChanged = investViewModel::onPriceChanged,
            onPropertyTypeSelected = investViewModel::onPropertyTypeSelected,
            onPurposeSelected = investViewModel::onPurposeSelected,
            onInstallmentTermsChanged = investViewModel::onInstallmentTermsChanged,
            onStatusSelected = investViewModel::onStatusSelected,
            onMonthlyRentChanged = investViewModel::onMonthlyRentChanged,
            onPossessionChanged = investViewModel::onPossessionChanged,
            onDescriptionChanged = investViewModel::onDescriptionChanged,
            onSubmit = investViewModel::submitListing,
            onDismiss = investViewModel::dismissListingDialog
        )
    }

    uiState.listingPendingDelete?.let { listing ->
        AlertDialog(
            onDismissRequest = investViewModel::dismissDeleteDialog,
            title = { Text("Delete Listing") },
            text = {
                Text("Remove ${listing.street ?: ""} Plot ${listing.plotNumber ?: ""} listing?")
            },
            confirmButton = {
                KbHoldToConfirmButton(
                    label = "Delete",
                    holdHint = "Hold",
                    icon = Icons.Default.Delete,
                    enabled = !uiState.isSaving,
                    onConfirmed = investViewModel::confirmDeleteListing
                )
            },
            dismissButton = {
                TextButton(
                    onClick = investViewModel::dismissDeleteDialog,
                    enabled = !uiState.isSaving
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    uiState.inquiryDialog.listing?.let { targetListing ->
        SendInquiryDialog(
            listing = targetListing,
            message = uiState.inquiryDialog.message,
            messageError = uiState.inquiryDialog.messageError,
            isSaving = uiState.isSaving,
            onMessageChanged = investViewModel::onInquiryMessageChanged,
            onSubmit = investViewModel::submitInquiry,
            onDismiss = investViewModel::dismissInquiryDialog
        )
    }

    uiState.managingInquiry?.let { inquiry ->
        ManageInquiryDialog(
            inquiry = inquiry,
            selectedStatus = uiState.inquiryReplyStatus,
            adminNote = uiState.inquiryReplyNote,
            isSaving = uiState.isSaving,
            onStatusSelected = investViewModel::onInquiryReplyStatusSelected,
            onAdminNoteChanged = investViewModel::onInquiryReplyNoteChanged,
            onSave = investViewModel::saveInquiryUpdate,
            onDismiss = investViewModel::dismissManageInquiry
        )
    }

    val filteredListings = remember(uiState.listings, uiState.filter) {
        InvestViewModel.filterListings(uiState.listings, uiState.filter)
    }
    val showPlotsSection = uiState.filter == InvestFilter.ALL ||
        uiState.filter == InvestFilter.FOR_SALE_PLOTS

    val newInquiriesCount = uiState.inquiries.count { it.status == ListingInquiry.STATUS_NEW }
    val tabTitles = if (uiState.isAdmin) {
        listOf(
            "Listings (${uiState.listings.size})",
            if (newInquiriesCount > 0) "Inquiries ($newInquiriesCount new)" else "Inquiries (${uiState.inquiries.size})"
        )
    } else {
        listOf(
            "Planner & Listings",
            "My Inquiries (${uiState.inquiries.size})"
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(kbString(R.string.invest_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        floatingActionButton = {
            if (uiState.isAdmin && selectedTab == 0) {
                FloatingActionButton(
                    onClick = investViewModel::openCreateDialog,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = kbString(R.string.add_listing)
                    )
                }
            }
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = if (lastSnackbarError) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    contentColor = if (lastSnackbarError) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            KbSegmentedTabRow(
                tabs = tabTitles,
                selectedIndex = selectedTab,
                onSelectTab = { selectedTab = it }
            )

            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = investViewModel::refresh,
                modifier = Modifier.weight(1f)
            ) {
                if (selectedTab == 1) {
                    InquiriesListContent(
                        isAdmin = uiState.isAdmin,
                        inquiries = uiState.inquiries,
                        onManageInquiry = investViewModel::openManageInquiry
                    )
                } else {
                    KbSkeletonHandoff(
                        isLoading = uiState.isLoading,
                        skeleton = { ShimmerListPlaceholder(itemCount = 4, cardHeight = 148.dp) }
                    ) {
                        if (uiState.errorMessage != null && uiState.listings.isEmpty() && uiState.forSalePlots.isEmpty()) {
                            KbErrorState(
                                message = uiState.errorMessage.orEmpty(),
                                onRetry = investViewModel::refresh
                            )
                        } else {
                            val (tiltState, scrollTilt) = rememberKbScrollTiltState()
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .nestedScroll(tiltState.connection),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 12.dp,
                                    bottom = if (uiState.isAdmin) 88.dp else 20.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Always-visible "Not financial advice" notice
                                item(key = "not_financial_advice") {
                                    NotFinancialAdviceBanner()
                                }

                                // Official KB Gardens Master Plan Map preview & zoomable dialog
                                item(key = "master_plan_map") {
                                    MasterPlanPreviewCard(
                                        bitmap = masterPlanBitmap,
                                        onZoomMap = { showMasterPlanDialog = true },
                                        onOpenInteractiveMap = onOpenSocietyMap
                                    )
                                }

                                // Resident Questionnaire & Recommender
                                if (!uiState.isAdmin) {
                                    item(key = "questionnaire_card") {
                                        var isQuestionnaireExpanded by rememberSaveable { mutableStateOf(true) }
                                        InvestmentQuestionnaireCard(
                                            questionnaire = uiState.questionnaire,
                                            isExpanded = isQuestionnaireExpanded || !uiState.questionnaire.isApplied,
                                            onToggleExpanded = { isQuestionnaireExpanded = !isQuestionnaireExpanded },
                                            onBudgetChanged = investViewModel::onBudgetChanged,
                                            onGoalSelected = investViewModel::onGoalSelected,
                                            onTimelineChanged = investViewModel::onTimelineChanged,
                                            onPropertyTypeFilterSelected = investViewModel::onPropertyTypeFilterSelected,
                                            onApply = {
                                                investViewModel.applyQuestionnaire()
                                                isQuestionnaireExpanded = false
                                            },
                                            onReset = {
                                                investViewModel.resetQuestionnaire()
                                                isQuestionnaireExpanded = true
                                            }
                                        )
                                    }

                                    if (uiState.questionnaire.isApplied) {
                                        item(key = "recommendations_header") {
                                            Text(
                                                text = "Recommended Matches (${uiState.recommendations.size})",
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }

                                        if (uiState.recommendations.isEmpty()) {
                                            item(key = "recommendations_empty") {
                                                Card(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    colors = CardDefaults.cardColors(
                                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                                    )
                                                ) {
                                                    Text(
                                                        text = "No available listings match your selected budget and filters. Try increasing your budget or resetting filters.",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(16.dp)
                                                    )
                                                }
                                            }
                                        } else {
                                            items(
                                                items = uiState.recommendations,
                                                key = { "rec_${it.listing.id ?: it.listing.plotId}" }
                                            ) { rec ->
                                                ListingCard(
                                                    listing = rec.listing,
                                                    isAdmin = false,
                                                    matchExplanation = rec.explanation,
                                                    modifier = Modifier.kbVelocityTilt(scrollTilt),
                                                    onSendInquiry = { investViewModel.openInquiryDialog(rec.listing) },
                                                    onEdit = {},
                                                    onDelete = {}
                                                )
                                            }
                                        }

                                        item(key = "all_listings_divider") {
                                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                        }
                                    }
                                }

                                // Browse & Filter Bar
                                item(key = "browse_filter_bar") {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = if (uiState.isAdmin) "All Society Listings" else "Browse All Listings",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            listOf(
                                                InvestFilter.ALL to kbString(R.string.filter_all),
                                                InvestFilter.LIVE to kbString(R.string.purpose_live),
                                                InvestFilter.RENT to kbString(R.string.purpose_rent),
                                                InvestFilter.RESALE to kbString(R.string.purpose_resale),
                                                InvestFilter.FOR_SALE_PLOTS to "${kbString(R.string.plots_for_sale_tab)} (${uiState.forSalePlots.size})"
                                            ).forEach { (filter, label) ->
                                                FilterChip(
                                                    selected = uiState.filter == filter,
                                                    onClick = { investViewModel.onFilterSelected(filter) },
                                                    label = { Text(label) },
                                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                if (filteredListings.isEmpty() && (!showPlotsSection || uiState.forSalePlots.isEmpty())) {
                                    item(key = "empty_listings") {
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = CardDefaults.cardColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                            )
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(20.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Apartment,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                                Text(
                                                    text = kbString(R.string.empty_invest_listings),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                OutlinedButton(
                                                    onClick = onOpenSocietyMap,
                                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                                ) {
                                                    Text(kbString(R.string.open_society_map))
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    if (filteredListings.isNotEmpty()) {
                                        items(
                                            items = filteredListings,
                                            key = { it.id ?: "${it.plotId}_${it.createdAt}" }
                                        ) { listing ->
                                            ListingCard(
                                                listing = listing,
                                                isAdmin = uiState.isAdmin,
                                                matchExplanation = null,
                                                modifier = Modifier.kbVelocityTilt(scrollTilt),
                                                onSendInquiry = { investViewModel.openInquiryDialog(listing) },
                                                onEdit = { investViewModel.openEditDialog(listing) },
                                                onDelete = { investViewModel.requestDeleteListing(listing) }
                                            )
                                        }
                                    }

                                    if (showPlotsSection && uiState.forSalePlots.isNotEmpty()) {
                                        item(key = "header_plots_for_sale") {
                                            Text(
                                                text = "Plots Highlighted on Society Map",
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                                modifier = Modifier.padding(top = 6.dp)
                                            )
                                        }
                                        items(
                                            items = uiState.forSalePlots,
                                            key = { "plot_${it.id ?: it.plotNumber}" }
                                        ) { plot ->
                                            ForSalePlotCard(
                                                plot = plot,
                                                modifier = Modifier.kbVelocityTilt(scrollTilt),
                                                onViewOnMap = onOpenSocietyMap
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotFinancialAdviceBanner() {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = kbString(R.string.not_financial_advice_title),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = kbString(R.string.not_financial_advice_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        }
    }
}

@Composable
private fun InvestmentQuestionnaireCard(
    questionnaire: QuestionnaireFormState,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onBudgetChanged: (String) -> Unit,
    onGoalSelected: (String) -> Unit,
    onTimelineChanged: (String) -> Unit,
    onPropertyTypeFilterSelected: (String?) -> Unit,
    onApply: () -> Unit,
    onReset: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = kbString(R.string.investment_planner_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                if (questionnaire.isApplied) {
                    TextButton(onClick = onToggleExpanded) {
                        Text(if (isExpanded) "Hide" else "Edit Filters")
                    }
                }
            }

            if (questionnaire.isApplied && !isExpanded) {
                val summaryParts = buildList {
                    add(InvestmentRecommender.goalLabel(questionnaire.goal))
                    questionnaire.budgetText.trim().takeIf { it.isNotBlank() }?.let {
                        add("Max PKR $it")
                    }
                    questionnaire.timelineText.trim().takeIf { it.isNotBlank() }?.let {
                        add("$it yr(s)")
                    }
                    questionnaire.propertyTypeFilter?.let {
                        add(InvestmentRecommender.propertyTypeLabel(it))
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = summaryParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onReset) {
                        Text("Reset")
                    }
                }
            } else {
                Text(
                    text = kbString(R.string.investment_planner_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = questionnaire.budgetText,
                    onValueChange = onBudgetChanged,
                    label = { Text("Maximum Budget (PKR, optional)") },
                    placeholder = { Text("e.g. 6000000") },
                    isError = questionnaire.budgetError != null,
                    supportingText = questionnaire.budgetError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = questionnaire.timelineText,
                    onValueChange = onTimelineChanged,
                    label = { Text("Timeline (Years)") },
                    placeholder = { Text("e.g. 3") },
                    isError = questionnaire.timelineError != null,
                    supportingText = questionnaire.timelineError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Goal",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    InvestViewModel.PURPOSES.forEach { goal ->
                        FilterChip(
                            selected = questionnaire.goal == goal,
                            onClick = { onGoalSelected(goal) },
                            label = { Text(InvestmentRecommender.goalLabel(goal)) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }

                Text(
                    text = "Property Type",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = questionnaire.propertyTypeFilter == null,
                        onClick = { onPropertyTypeFilterSelected(null) },
                        label = { Text("All Types") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    InvestViewModel.PROPERTY_TYPES.forEach { type ->
                        FilterChip(
                            selected = questionnaire.propertyTypeFilter == type,
                            onClick = { onPropertyTypeFilterSelected(type) },
                            label = { Text(InvestmentRecommender.propertyTypeLabel(type)) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onApply,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Find Matches")
                    }
                    if (questionnaire.isApplied) {
                        OutlinedButton(
                            onClick = onReset,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Reset")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ListingCard(
    listing: Listing,
    isAdmin: Boolean,
    matchExplanation: String?,
    modifier: Modifier = Modifier,
    onSendInquiry: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val status = listing.status?.takeIf { it.isNotBlank() }
        ?: if (listing.isAvailable) Listing.STATUS_AVAILABLE else Listing.STATUS_SOLD
    val propertyType = InvestmentRecommender.resolvePropertyType(listing)

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${listing.street ?: ""} • Plot ${listing.plotNumber ?: ""}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        text = "${InvestmentRecommender.propertyTypeLabel(propertyType)} • ${InvestmentRecommender.goalLabel(listing.purpose)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    color = when (status) {
                        Listing.STATUS_AVAILABLE -> MaterialTheme.colorScheme.primaryContainer
                        Listing.STATUS_RESERVED -> KbGold.copy(alpha = 0.3f)
                        else -> MaterialTheme.colorScheme.errorContainer
                    },
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = status,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = BillFormatters.formatPkr(listing.pricePkr),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )

            val sizeLine = buildString {
                append(listing.dimensions ?: "25x50 ft")
                if (listing.areaMarla > 0.0) {
                    append(" (${listing.areaMarla} Marla)")
                }
                if (!listing.possessionStatus.isNullOrBlank()) {
                    append(" • ${listing.possessionStatus}")
                }
            }
            Text(
                text = sizeLine,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!listing.installmentTerms.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Installment Terms: ${listing.installmentTerms}",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (listing.estimatedMonthlyRentPkr > 0.0) {
                Text(
                    text = "Admin-entered est. monthly rent: ${BillFormatters.formatPkr(listing.estimatedMonthlyRentPkr)}/mo",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!listing.description.isNullOrBlank()) {
                Text(
                    text = listing.description.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            if (!matchExplanation.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = matchExplanation,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            if (isAdmin) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onEdit,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Edit")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Delete")
                    }
                }
            } else if (InvestmentRecommender.isListingAvailable(listing)) {
                Button(
                    onClick = onSendInquiry,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .kbMagnetic()
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Send Inquiry to Admin")
                }
            }
        }
    }
}

@Composable
private fun InquiriesListContent(
    isAdmin: Boolean,
    inquiries: List<ListingInquiry>,
    onManageInquiry: (ListingInquiry) -> Unit
) {
    if (inquiries.isEmpty()) {
        KbEmptyState(
            icon = Icons.Default.MailOutline,
            title = if (isAdmin) "No listing inquiries yet" else "No inquiries sent yet",
            message = if (isAdmin) {
                "Resident inquiries on property listings will appear here."
            } else {
                "Tap \"Send Inquiry to Admin\" on any listing to ask administration for details."
            }
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(
            items = inquiries,
            key = { it.id ?: "${it.listingId}_${it.createdAt}" }
        ) { inquiry ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${inquiry.street ?: ""} • Plot ${inquiry.plotNumber ?: ""}",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Surface(
                            color = when (inquiry.status) {
                                ListingInquiry.STATUS_NEW -> MaterialTheme.colorScheme.tertiaryContainer
                                ListingInquiry.STATUS_CONTACTED -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = inquiry.status ?: ListingInquiry.STATUS_NEW,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = "Listed Price: ${BillFormatters.formatPkr(inquiry.listingPricePkr)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )

                    if (isAdmin) {
                        Text(
                            text = "From: ${inquiry.residentName ?: "Resident"}" +
                                (inquiry.residentPhone?.takeIf { it.isNotBlank() }?.let { " • $it" } ?: "") +
                                (inquiry.residentEmail?.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Text(
                        text = inquiry.message.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Text(
                        text = "Sent: ${PaymentFormatters.formatDateTimeLocal(inquiry.createdAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (!inquiry.adminNote.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Admin Reply: ${inquiry.adminNote}",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (isAdmin) {
                        OutlinedButton(
                            onClick = { onManageInquiry(inquiry) },
                            modifier = Modifier
                                .align(Alignment.End)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Update Status / Reply")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ForSalePlotCard(
    plot: Plot,
    modifier: Modifier = Modifier,
    onViewOnMap: () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = KbGold.copy(alpha = 0.16f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Sell,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${plot.street ?: ""} • Plot ${plot.plotNumber ?: ""}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
                Surface(
                    color = KbGold,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = "FOR SALE",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color(0xFF2B2000),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = if (plot.salePricePkr > 0.0) {
                    BillFormatters.formatPkr(plot.salePricePkr)
                } else {
                    "Contact Administration for Price"
                },
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )

            Text(
                text = "${plot.dimensions ?: "25x50 ft"} • ${plot.areaMarla} Marla",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!plot.saleNotes.isNullOrBlank()) {
                Text(
                    text = plot.saleNotes.orEmpty(),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            OutlinedButton(
                onClick = onViewOnMap,
                modifier = Modifier
                    .align(Alignment.End)
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Map,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(kbString(R.string.open_society_map))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListingFormDialog(
    form: ListingFormState,
    isSaving: Boolean,
    onStreetChanged: (String) -> Unit,
    onPlotNumberChanged: (String) -> Unit,
    onDimensionsChanged: (String) -> Unit,
    onAreaMarlaChanged: (String) -> Unit,
    onPriceChanged: (String) -> Unit,
    onPropertyTypeSelected: (String) -> Unit,
    onPurposeSelected: (String) -> Unit,
    onInstallmentTermsChanged: (String) -> Unit,
    onStatusSelected: (String) -> Unit,
    onMonthlyRentChanged: (String) -> Unit,
    onPossessionChanged: (String) -> Unit,
    onDescriptionChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (form.isEditing) "Edit Listing" else kbString(R.string.add_listing),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Type", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    InvestViewModel.PROPERTY_TYPES.forEach { type ->
                        FilterChip(
                            selected = form.propertyType == type,
                            onClick = { if (!isSaving) onPropertyTypeSelected(type) },
                            label = { Text(InvestmentRecommender.propertyTypeLabel(type)) }
                        )
                    }
                }

                Text("Goal", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    InvestViewModel.PURPOSES.forEach { purpose ->
                        FilterChip(
                            selected = form.purpose == purpose,
                            onClick = { if (!isSaving) onPurposeSelected(purpose) },
                            label = { Text(InvestmentRecommender.goalLabel(purpose)) }
                        )
                    }
                }

                Text("Listing Status", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    InvestViewModel.LISTING_STATUSES.forEach { status ->
                        FilterChip(
                            selected = form.status == status,
                            onClick = { if (!isSaving) onStatusSelected(status) },
                            label = { Text(status) }
                        )
                    }
                }

                OutlinedTextField(
                    value = form.street,
                    onValueChange = onStreetChanged,
                    label = { Text("Street (e.g. St#1)") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = form.plotNumber,
                    onValueChange = onPlotNumberChanged,
                    label = { Text("Plot / Unit #") },
                    isError = form.plotError != null,
                    supportingText = form.plotError?.let { { Text(it) } },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = form.dimensions,
                    onValueChange = onDimensionsChanged,
                    label = { Text("Dimensions (e.g. 25x50 ft)") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = form.areaMarlaText,
                    onValueChange = onAreaMarlaChanged,
                    label = { Text("Size (Marla)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = form.priceText,
                    onValueChange = onPriceChanged,
                    label = { Text("Price (PKR)") },
                    isError = form.priceError != null,
                    supportingText = form.priceError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = form.installmentTerms,
                    onValueChange = onInstallmentTermsChanged,
                    label = { Text("Installment Terms (optional)") },
                    placeholder = { Text("e.g. 25% down, 24 monthly installments") },
                    minLines = 2,
                    maxLines = 3,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = form.monthlyRentText,
                    onValueChange = onMonthlyRentChanged,
                    label = { Text("Admin Est. Monthly Rent (PKR, optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = form.possessionStatus,
                    onValueChange = onPossessionChanged,
                    label = { Text("Possession Status") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = form.description,
                    onValueChange = onDescriptionChanged,
                    label = { Text("Description (optional)") },
                    minLines = 2,
                    maxLines = 4,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isSaving,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Box(modifier = Modifier.weight(1.5f)) {
                    KbMorphingProgressButton(
                        text = if (form.isEditing) "Save Changes" else "Publish",
                        isLoading = isSaving,
                        onClick = onSubmit,
                        enabled = !isSaving,
                        buttonHeight = 48.dp
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SendInquiryDialog(
    listing: Listing,
    message: String,
    messageError: String?,
    isSaving: Boolean,
    onMessageChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Send Listing Inquiry",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "${listing.street ?: ""} • Plot ${listing.plotNumber ?: ""} (${BillFormatters.formatPkr(listing.pricePkr)})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            OutlinedTextField(
                value = message,
                onValueChange = onMessageChanged,
                label = { Text("Message to Administration") },
                isError = messageError != null,
                supportingText = messageError?.let { { Text(it) } },
                minLines = 3,
                maxLines = 5,
                enabled = !isSaving,
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isSaving,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Box(modifier = Modifier.weight(1.5f)) {
                    KbMorphingProgressButton(
                        text = "Send Inquiry",
                        isLoading = isSaving,
                        onClick = onSubmit,
                        enabled = !isSaving,
                        buttonHeight = 48.dp
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManageInquiryDialog(
    inquiry: ListingInquiry,
    selectedStatus: String,
    adminNote: String,
    isSaving: Boolean,
    onStatusSelected: (String) -> Unit,
    onAdminNoteChanged: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Inquiry • ${inquiry.street ?: ""} Plot ${inquiry.plotNumber ?: ""}",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "Resident: ${inquiry.residentName ?: "Resident"}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = inquiry.message.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    InvestViewModel.INQUIRY_STATUSES.forEach { status ->
                        FilterChip(
                            selected = selectedStatus == status,
                            onClick = { if (!isSaving) onStatusSelected(status) },
                            label = { Text(status) }
                        )
                    }
                }
                OutlinedTextField(
                    value = adminNote,
                    onValueChange = onAdminNoteChanged,
                    label = { Text("Admin Reply / Follow-up Note") },
                    minLines = 2,
                    maxLines = 4,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isSaving,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Box(modifier = Modifier.weight(1.5f)) {
                    KbMorphingProgressButton(
                        text = "Save Update",
                        isLoading = isSaving,
                        onClick = onSave,
                        enabled = !isSaving,
                        buttonHeight = 48.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun MasterPlanPreviewCard(
    bitmap: Bitmap?,
    onZoomMap: () -> Unit,
    onOpenInteractiveMap: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = kbString(R.string.master_plan_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = kbString(R.string.master_plan_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (bitmap != null) {
                val imageAspect = (bitmap.width.toFloat() / bitmap.height.toFloat()).coerceIn(0.6f, 1.8f)
                Surface(
                    onClick = onZoomMap,
                    shape = MaterialTheme.shapes.medium,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(imageAspect)
                    ) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = kbString(R.string.master_plan_title),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ZoomIn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = kbString(R.string.zoom_master_plan),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "DHA Phase-6 • 1 Km",
                    "Ring Road Interchange • 1 Km",
                    "Gulberg Green • 7 Km",
                    "Islamabad Expressway • 10 Km"
                ).forEach { badge ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onZoomMap,
                    enabled = bitmap != null,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ZoomIn,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(kbString(R.string.zoom_master_plan))
                }
                OutlinedButton(
                    onClick = onOpenInteractiveMap,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Map,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(kbString(R.string.open_society_map))
                }
            }
        }
    }
}

@Composable
private fun MasterPlanFullscreenDialog(
    bitmap: Bitmap,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            floatingActionButton = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallFloatingActionButton(
                        onClick = { scale = (scale * 1.4f).coerceAtMost(5f) }
                    ) {
                        Icon(imageVector = Icons.Default.Add, contentDescription = "Zoom in")
                    }
                    SmallFloatingActionButton(
                        onClick = {
                            scale = (scale / 1.4f).coerceAtLeast(1f)
                            if (scale <= 1.05f) {
                                scale = 1f
                                offset = Offset.Zero
                            }
                        }
                    ) {
                        Icon(imageVector = Icons.Default.Remove, contentDescription = "Zoom out")
                    }
                    SmallFloatingActionButton(
                        onClick = {
                            scale = 1f
                            offset = Offset.Zero
                        }
                    ) {
                        Icon(imageVector = Icons.Default.CenterFocusStrong, contentDescription = "Reset zoom")
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.surface)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = newScale
                            offset = if (newScale > 1.02f) {
                                Offset(
                                    x = (offset.x + pan.x).coerceIn(-1200f, 1200f),
                                    y = (offset.y + pan.y).coerceIn(-1600f, 1600f)
                                )
                            } else {
                                Offset.Zero
                            }
                        }
                    }
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = kbString(R.string.master_plan_title),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )

                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    shape = MaterialTheme.shapes.medium,
                    tonalElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = kbString(R.string.master_plan_title),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "Pinch or drag to inspect plots • ${(scale * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = "Close map")
                        }
                    }
                }
            }
        }
    }
}
