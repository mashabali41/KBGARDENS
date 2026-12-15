package com.kbgardens.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kbgardens.R
import com.kbgardens.data.model.Complaint
import com.kbgardens.ui.complaints.ComplaintFormatters
import com.kbgardens.ui.complaints.ComplaintTriageSuggestion
import com.kbgardens.ui.complaints.ResidentComplaintsUiState
import com.kbgardens.ui.complaints.ResidentComplaintsViewModel
import com.kbgardens.ui.settings.kbString

/**
 * Resident "My Complaints" screen with live status filtering (OPEN / IN_PROGRESS / RESOLVED),
 * status history inspection, and new complaint form with compressed optional photo upload.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResidentComplaintsScreen(
    complaintsViewModel: ResidentComplaintsViewModel,
    onNavigateBack: (() -> Unit)? = null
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

    if (uiState.showCreateDialog) {
        SubmitComplaintDialog(
            selectedCategory = uiState.selectedCategory,
            selectedUrgency = uiState.selectedUrgency,
            description = uiState.description,
            descriptionError = uiState.descriptionError,
            selectedPhotoUri = uiState.selectedPhotoUri,
            isTriaging = uiState.isTriaging,
            triageSuggestion = uiState.triageSuggestion,
            isSubmitting = uiState.isSubmitting,
            onCategorySelected = complaintsViewModel::onCategorySelected,
            onUrgencySelected = complaintsViewModel::onUrgencySelected,
            onDescriptionChanged = complaintsViewModel::onDescriptionChanged,
            onRequestAiTriage = complaintsViewModel::requestAiTriageNow,
            onPhotoSelected = complaintsViewModel::onPhotoSelected,
            onSubmit = complaintsViewModel::submitComplaint,
            onDismiss = complaintsViewModel::dismissCreateDialog
        )
    }

    val detailComplaint = uiState.allComplaints.firstOrNull {
        it.id == uiState.selectedDetailComplaintId
    }
    if (detailComplaint != null) {
        ResidentComplaintDetailDialog(
            complaint = detailComplaint,
            onDismiss = complaintsViewModel::closeComplaintDetail
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(kbString(R.string.my_complaints_title)) },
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
        floatingActionButton = {
            if (!uiState.currentUser?.plotId.isNullOrBlank()) {
                FloatingActionButton(
                    onClick = complaintsViewModel::openCreateDialog,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = "Submit Complaint")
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(ResidentComplaintsUiState.FILTER_ALL)
                    .plus(ComplaintFormatters.STATUSES)
                    .forEach { status ->
                        FilterChip(
                            selected = uiState.statusFilter == status,
                            onClick = { complaintsViewModel.onStatusFilterSelected(status) },
                            label = {
                                Text(
                                    if (status == ResidentComplaintsUiState.FILTER_ALL) {
                                        "All"
                                    } else {
                                        status
                                    }
                                )
                            }
                        )
                    }
            }

            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = complaintsViewModel::refresh,
                modifier = Modifier.weight(1f)
            ) {
                when {
                    uiState.isLoading -> {
                        ShimmerListPlaceholder(itemCount = 4, cardHeight = 120.dp)
                    }
                    uiState.currentUser?.plotId.isNullOrBlank() -> {
                        KbEmptyState(
                            icon = Icons.Default.ReportProblem,
                            title = kbString(R.string.my_complaints_title),
                            message = kbString(R.string.no_plot_assigned)
                        )
                    }
                    uiState.errorMessage != null -> {
                        KbErrorState(
                            message = uiState.errorMessage.orEmpty(),
                            onRetry = complaintsViewModel::refresh
                        )
                    }
                    uiState.filteredComplaints.isEmpty() -> {
                        KbEmptyState(
                            icon = Icons.Default.ReportProblem,
                            title = if (uiState.statusFilter == ResidentComplaintsUiState.FILTER_ALL) {
                                kbString(R.string.empty_complaints_all)
                            } else {
                                "No ${uiState.statusFilter} complaints"
                            },
                            message = "Tap + to report an issue with Water, Electricity, Gas, Sewerage, Security, or Roads.",
                            actionLabel = "Submit Complaint",
                            onAction = complaintsViewModel::openCreateDialog
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 4.dp,
                                bottom = 88.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(
                                items = uiState.filteredComplaints,
                                key = { it.id ?: "${it.category}_${it.createdAt}" }
                            ) { complaint ->
                                ComplaintCard(
                                    complaint = complaint,
                                    showResidentAndPlot = false,
                                    onClick = {
                                        complaint.id?.let(complaintsViewModel::openComplaintDetail)
                                    }
                                )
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
private fun SubmitComplaintDialog(
    selectedCategory: String,
    selectedUrgency: String,
    description: String,
    descriptionError: String?,
    selectedPhotoUri: Uri?,
    isTriaging: Boolean,
    triageSuggestion: ComplaintTriageSuggestion?,
    isSubmitting: Boolean,
    onCategorySelected: (String) -> Unit,
    onUrgencySelected: (String) -> Unit,
    onDescriptionChanged: (String) -> Unit,
    onRequestAiTriage: () -> Unit,
    onPhotoSelected: (Uri?) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    var categoryExpanded by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPhotoSelected(uri)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Submit Complaint") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ExposedDropdownMenuBox(
                    expanded = categoryExpanded,
                    onExpandedChange = { if (!isSubmitting) categoryExpanded = !categoryExpanded }
                ) {
                    OutlinedTextField(
                        value = ComplaintFormatters.categoryDisplayName(selectedCategory),
                        onValueChange = {},
                        readOnly = true,
                        enabled = !isSubmitting,
                        label = { Text("Category") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = categoryExpanded,
                        onDismissRequest = { categoryExpanded = false }
                    ) {
                        ComplaintFormatters.CATEGORIES.forEach { category ->
                            DropdownMenuItem(
                                text = { Text(ComplaintFormatters.categoryDisplayName(category)) },
                                onClick = {
                                    onCategorySelected(category)
                                    categoryExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = description,
                    onValueChange = onDescriptionChanged,
                    label = { Text("Description") },
                    placeholder = { Text("Describe the issue clearly...") },
                    isError = descriptionError != null,
                    supportingText = descriptionError?.let { { Text(it) } },
                    minLines = 3,
                    maxLines = 5,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Urgency Level",
                        style = MaterialTheme.typography.labelLarge
                    )
                    TextButton(
                        onClick = onRequestAiTriage,
                        enabled = !isSubmitting && !isTriaging
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isTriaging) "Triaging..." else "AI Suggest")
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ComplaintFormatters.URGENCIES.forEach { urgency ->
                        FilterChip(
                            selected = selectedUrgency == urgency,
                            onClick = { if (!isSubmitting) onUrgencySelected(urgency) },
                            label = { Text(ComplaintFormatters.urgencyDisplayName(urgency)) }
                        )
                    }
                }

                if (triageSuggestion != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "AI Triage Suggestion: ${ComplaintFormatters.categoryDisplayName(triageSuggestion.suggestedCategory)} • ${ComplaintFormatters.urgencyDisplayName(triageSuggestion.suggestedUrgency)} urgency",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = triageSuggestion.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            if (triageSuggestion.guidanceTip.isNotBlank()) {
                                Text(
                                    text = "Tip: ${triageSuggestion.guidanceTip}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                if (selectedPhotoUri == null) {
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !isSubmitting,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddPhotoAlternate,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Attach Photo (Optional)")
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AsyncImage(
                            model = selectedPhotoUri,
                            contentDescription = "Selected complaint photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .clip(MaterialTheme.shapes.medium)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Compressed automatically on upload",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(
                                onClick = { onPhotoSelected(null) },
                                enabled = !isSubmitting
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Remove")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                enabled = !isSubmitting
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("Submit")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun ResidentComplaintDetailDialog(
    complaint: Complaint,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(ComplaintFormatters.categoryDisplayName(complaint.category))
                ComplaintStatusChip(status = complaint.status)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = complaint.description.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium
                )

                if (!complaint.photoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = complaint.photoUrl,
                        contentDescription = "Complaint photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(MaterialTheme.shapes.medium)
                    )
                }

                if (!complaint.adminRemarks.isNullOrBlank()) {
                    Text(
                        text = "Latest Reply: ${complaint.adminRemarks}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                HorizontalDivider()
                ComplaintStatusHistoryTimeline(history = complaint.statusHistory)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
