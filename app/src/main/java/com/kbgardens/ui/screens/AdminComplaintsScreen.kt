package com.kbgardens.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.kbgardens.R
import com.kbgardens.data.model.Complaint
import com.kbgardens.data.model.User
import com.kbgardens.ui.complaints.AdminComplaintsUiState
import com.kbgardens.ui.complaints.AdminComplaintsViewModel
import com.kbgardens.ui.complaints.ComplaintFormatters
import com.kbgardens.ui.settings.kbString

/**
 * Admin complaints triage screen showing all society complaints with filters
 * by status, category, and street, plus status updates, reply notes, and status history.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminComplaintsScreen(
    currentUser: User?,
    onNavigateBack: (() -> Unit)? = null,
    complaintsViewModel: AdminComplaintsViewModel = viewModel()
) {
    val uiState by complaintsViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var lastSnackbarError by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        complaintsViewModel.snackbarEvents.collect { event ->
            lastSnackbarError = event.isError
            snackbarHostState.showSnackbar(
                message = event.message,
                duration = SnackbarDuration.Short
            )
        }
    }

    val managingComplaint = uiState.allComplaints.firstOrNull {
        it.id == uiState.managingComplaintId
    }
    if (managingComplaint != null) {
        ManageComplaintDialog(
            complaint = managingComplaint,
            selectedStatus = uiState.editStatus,
            replyNote = uiState.replyNote,
            replyError = uiState.replyError,
            isSaving = uiState.isSaving,
            onStatusSelected = complaintsViewModel::onEditStatusSelected,
            onReplyNoteChanged = complaintsViewModel::onReplyNoteChanged,
            onSave = { complaintsViewModel.saveComplaintUpdate(currentUser) },
            onDismiss = complaintsViewModel::dismissManageDialog
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(kbString(R.string.complaints_management_title)) },
                navigationIcon = {
                    if (onNavigateBack != null) {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = kbString(R.string.cd_back)
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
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
            AdminComplaintFilterBar(
                allCount = uiState.allComplaints.size,
                statusCounts = ComplaintFormatters.STATUSES.associateWith { status ->
                    uiState.allComplaints.count { it.status == status }
                },
                statusFilter = uiState.statusFilter,
                categoryFilter = uiState.categoryFilter,
                streetFilter = uiState.streetFilter,
                streets = uiState.streets,
                onStatusSelected = complaintsViewModel::onStatusFilterSelected,
                onCategorySelected = complaintsViewModel::onCategoryFilterSelected,
                onStreetSelected = complaintsViewModel::onStreetFilterSelected
            )

            Text(
                text = "${uiState.filteredComplaints.size} complaints shown",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )

            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = complaintsViewModel::refresh,
                modifier = Modifier.weight(1f)
            ) {
                KbSkeletonHandoff(
                    isLoading = uiState.isLoading,
                    skeleton = { ShimmerListPlaceholder(itemCount = 4, cardHeight = 128.dp) }
                ) {
                    when {
                        uiState.loadError != null && uiState.allComplaints.isEmpty() -> {
                            KbErrorState(
                                message = uiState.loadError.orEmpty(),
                                onRetry = complaintsViewModel::refresh
                            )
                        }
                        uiState.filteredComplaints.isEmpty() -> {
                            KbEmptyState(
                                icon = Icons.Default.ReportProblem,
                                title = "No complaints match the current filters",
                                message = "Try switching status, category, or street filters."
                            )
                        }
                        else -> {
                            val (tiltState, scrollTilt) = rememberKbScrollTiltState()
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .nestedScroll(tiltState.connection),
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(
                                    items = uiState.filteredComplaints,
                                    key = { it.id ?: "${it.residentUid}_${it.createdAt}" }
                                ) { complaint ->
                                    ComplaintCard(
                                        complaint = complaint,
                                        showResidentAndPlot = true,
                                        modifier = Modifier.kbVelocityTilt(scrollTilt),
                                        onClick = { complaintsViewModel.openManageComplaint(complaint) }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdminComplaintFilterBar(
    allCount: Int,
    statusCounts: Map<String, Int>,
    statusFilter: String,
    categoryFilter: String,
    streetFilter: String,
    streets: List<String>,
    onStatusSelected: (String) -> Unit,
    onCategorySelected: (String) -> Unit,
    onStreetSelected: (String) -> Unit
) {
    var streetExpanded by remember { mutableStateOf(false) }
    var showAdvancedFilters by rememberSaveable { mutableStateOf(false) }
    val activeExtraCount = (if (categoryFilter != AdminComplaintsUiState.FILTER_ALL) 1 else 0) +
        (if (streetFilter != AdminComplaintsUiState.FILTER_ALL) 1 else 0)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = showAdvancedFilters || activeExtraCount > 0,
                onClick = { showAdvancedFilters = !showAdvancedFilters },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.FilterList,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = {
                    Text(
                        if (activeExtraCount > 0) "Filters ($activeExtraCount)" else "Filters"
                    )
                }
            )
            listOf(AdminComplaintsUiState.FILTER_ALL)
                .plus(ComplaintFormatters.STATUSES)
                .forEach { status ->
                    val count = if (status == AdminComplaintsUiState.FILTER_ALL) {
                        allCount
                    } else {
                        statusCounts[status] ?: 0
                    }
                    FilterChip(
                        selected = statusFilter == status,
                        onClick = { onStatusSelected(status) },
                        label = {
                            Text(
                                if (status == AdminComplaintsUiState.FILTER_ALL) {
                                    "All ($count)"
                                } else {
                                    "$status ($count)"
                                }
                            )
                        }
                    )
                }
        }

        AnimatedVisibility(visible = showAdvancedFilters) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(AdminComplaintsUiState.FILTER_ALL)
                        .plus(ComplaintFormatters.CATEGORIES)
                        .forEach { category ->
                            FilterChip(
                                selected = categoryFilter == category,
                                onClick = { onCategorySelected(category) },
                                label = {
                                    Text(
                                        if (category == AdminComplaintsUiState.FILTER_ALL) {
                                            "All Categories"
                                        } else {
                                            ComplaintFormatters.categoryDisplayName(category)
                                        }
                                    )
                                }
                            )
                        }
                }

                ExposedDropdownMenuBox(
                    expanded = streetExpanded,
                    onExpandedChange = { streetExpanded = !streetExpanded },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    OutlinedTextField(
                        value = if (streetFilter == AdminComplaintsUiState.FILTER_ALL) "All Streets (St#1–St#11)" else streetFilter,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Street Filter") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = streetExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = streetExpanded,
                        onDismissRequest = { streetExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("All Streets (St#1–St#11)") },
                            onClick = {
                                onStreetSelected(AdminComplaintsUiState.FILTER_ALL)
                                streetExpanded = false
                            }
                        )
                        streets.forEach { street ->
                            DropdownMenuItem(
                                text = { Text(street) },
                                onClick = {
                                    onStreetSelected(street)
                                    streetExpanded = false
                                }
                            )
                        }
                    }
                }

                if (activeExtraCount > 0) {
                    TextButton(
                        onClick = {
                            onCategorySelected(AdminComplaintsUiState.FILTER_ALL)
                            onStreetSelected(AdminComplaintsUiState.FILTER_ALL)
                        },
                        modifier = Modifier
                            .align(Alignment.End)
                            .padding(end = 12.dp)
                    ) {
                        Text("Clear Category & Street Filters")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManageComplaintDialog(
    complaint: Complaint,
    selectedStatus: String,
    replyNote: String,
    replyError: String?,
    isSaving: Boolean,
    onStatusSelected: (String) -> Unit,
    onReplyNoteChanged: (String) -> Unit,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ComplaintFormatters.categoryDisplayName(complaint.category),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    val location = if (!complaint.street.isNullOrBlank() && !complaint.plotNumber.isNullOrBlank()) {
                        "${complaint.street} • Plot ${complaint.plotNumber}"
                    } else {
                        complaint.plotId ?: "—"
                    }
                    Text(
                        text = "${complaint.residentName ?: "Resident"} ($location)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ComplaintStatusChip(status = complaint.status)
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = complaint.description.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium
                )

                if (!complaint.aiSuggestedCategory.isNullOrBlank() || !complaint.aiSuggestedUrgency.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = "AI Triage",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                val sugCat = complaint.aiSuggestedCategory?.let { ComplaintFormatters.categoryDisplayName(it) } ?: "—"
                                val sugUrg = complaint.aiSuggestedUrgency?.let { ComplaintFormatters.urgencyDisplayName(it) } ?: "—"
                                Text(
                                    text = "AI Triage: $sugCat • $sugUrg urgency",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                            if (!complaint.aiTriageReason.isNullOrBlank()) {
                                Text(
                                    text = complaint.aiTriageReason.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }

                if (!complaint.photoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = complaint.photoUrl,
                        contentDescription = "Complaint attachment",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp)
                            .clip(MaterialTheme.shapes.medium)
                    )
                }

                HorizontalDivider()

                Text(
                    text = "Update Status",
                    style = MaterialTheme.typography.labelLarge
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ComplaintFormatters.STATUSES.forEach { status ->
                        FilterChip(
                            selected = selectedStatus == status,
                            onClick = { if (!isSaving) onStatusSelected(status) },
                            label = { Text(status) }
                        )
                    }
                }

                OutlinedTextField(
                    value = replyNote,
                    onValueChange = onReplyNoteChanged,
                    label = { Text("Reply Note") },
                    placeholder = { Text("Add update or resolution remarks...") },
                    isError = replyError != null,
                    supportingText = replyError?.let { { Text(it) } },
                    minLines = 2,
                    maxLines = 4,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider()
                ComplaintStatusHistoryTimeline(history = complaint.statusHistory)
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
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
