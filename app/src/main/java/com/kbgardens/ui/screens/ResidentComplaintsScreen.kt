package com.kbgardens.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kbgardens.R
import com.kbgardens.data.model.Complaint
import com.kbgardens.ui.complaints.ComplaintFormatters
import com.kbgardens.ui.complaints.ComplaintTriageSuggestion
import com.kbgardens.ui.common.rememberLivePhotoCaptureLauncher
import com.kbgardens.ui.complaints.ComplaintVisionAnalysis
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
    var showVisionServerDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        complaintsViewModel.snackbarEvents.collect { event ->
            lastSnackbarError = event.isError
            snackbarHostState.showSnackbar(
                message = event.message,
                duration = SnackbarDuration.Short
            )
        }
    }

    if (showVisionServerDialog) {
        VisionServerUrlDialog(
            initialUrl = uiState.visionServerUrl,
            onSave = complaintsViewModel::updateVisionServerUrl,
            onDismiss = { showVisionServerDialog = false }
        )
    }

    if (uiState.showCreateDialog) {
        SubmitComplaintDialog(
            selectedCategory = uiState.selectedCategory,
            selectedUrgency = uiState.selectedUrgency,
            description = uiState.description,
            descriptionError = uiState.descriptionError,
            selectedPhotoUri = uiState.selectedPhotoUri,
            isAnalyzingPhoto = uiState.isAnalyzingPhoto,
            visionAnalysis = uiState.visionAnalysis,
            visionError = uiState.visionError,
            isTriaging = uiState.isTriaging,
            triageSuggestion = uiState.triageSuggestion,
            isSubmitting = uiState.isSubmitting,
            onCategorySelected = complaintsViewModel::onCategorySelected,
            onUrgencySelected = complaintsViewModel::onUrgencySelected,
            onDescriptionChanged = complaintsViewModel::onDescriptionChanged,
            onRequestAiTriage = complaintsViewModel::requestAiTriageNow,
            onPhotoSelected = complaintsViewModel::onPhotoSelected,
            onAnalyzePhoto = complaintsViewModel::analyzeSelectedPhotoNow,
            onConfigureVisionServer = { showVisionServerDialog = true },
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
            KbToastSnackbarHost(hostState = snackbarHostState, isError = lastSnackbarError)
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
                        val count = if (status == ResidentComplaintsUiState.FILTER_ALL) {
                            uiState.allComplaints.size
                        } else {
                            uiState.allComplaints.count { it.status == status }
                        }
                        val labelText = if (status == ResidentComplaintsUiState.FILTER_ALL) {
                            "All ($count)"
                        } else {
                            "$status ($count)"
                        }
                        FilterChip(
                            selected = uiState.statusFilter == status,
                            onClick = { complaintsViewModel.onStatusFilterSelected(status) },
                            label = { Text(labelText) }
                        )
                    }
            }

            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = complaintsViewModel::refresh,
                modifier = Modifier.weight(1f)
            ) {
                KbSkeletonHandoff(
                    isLoading = uiState.isLoading,
                    skeleton = { ShimmerListPlaceholder(itemCount = 4, cardHeight = 120.dp) }
                ) {
                    when {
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
                            val (tiltState, scrollTilt) = rememberKbScrollTiltState()
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .nestedScroll(tiltState.connection),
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
                                        modifier = Modifier.kbVelocityTilt(scrollTilt),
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
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SubmitComplaintDialog(
    selectedCategory: String,
    selectedUrgency: String,
    description: String,
    descriptionError: String?,
    selectedPhotoUri: Uri?,
    isAnalyzingPhoto: Boolean,
    visionAnalysis: ComplaintVisionAnalysis?,
    visionError: String?,
    isTriaging: Boolean,
    triageSuggestion: ComplaintTriageSuggestion?,
    isSubmitting: Boolean,
    onCategorySelected: (String) -> Unit,
    onUrgencySelected: (String) -> Unit,
    onDescriptionChanged: (String) -> Unit,
    onRequestAiTriage: () -> Unit,
    onPhotoSelected: (Uri?) -> Unit,
    onAnalyzePhoto: () -> Unit,
    onConfigureVisionServer: () -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    var categoryExpanded by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            cameraError = null
            onPhotoSelected(uri)
        }
    }

    val launchLiveCamera = rememberLivePhotoCaptureLauncher(
        onPhotoCaptured = { uri ->
            cameraError = null
            onPhotoSelected(uri)
        },
        onError = { message ->
            cameraError = message
        }
    )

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
                text = "Submit Complaint",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                KbMorphingDropdown(
                    label = "Category",
                    selectedLabel = ComplaintFormatters.categoryDisplayName(selectedCategory),
                    items = ComplaintFormatters.CATEGORIES,
                    itemLabel = { ComplaintFormatters.categoryDisplayName(it) },
                    selectedItem = selectedCategory,
                    onItemSelected = onCategorySelected,
                    enabled = !isSubmitting
                )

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
                    modifier = Modifier
                        .fillMaxWidth()
                        .kbErrorShake(descriptionError)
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
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Attach Photo for YOLO11 AI Scan (Optional)",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = launchLiveCamera,
                                enabled = !isSubmitting,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PhotoCamera,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Live Camera")
                            }
                            OutlinedButton(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                enabled = !isSubmitting,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AddPhotoAlternate,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Gallery")
                            }
                        }
                        if (!cameraError.isNullOrBlank()) {
                            Text(
                                text = cameraError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val hasDimensions = visionAnalysis != null &&
                            visionAnalysis.imageWidth > 0 &&
                            visionAnalysis.imageHeight > 0
                        val previewModifier = if (hasDimensions) {
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(
                                    (visionAnalysis.imageWidth.toFloat() / visionAnalysis.imageHeight.toFloat())
                                        .coerceIn(0.6f, 2.2f)
                                )
                                .heightIn(max = 220.dp)
                                .clip(MaterialTheme.shapes.medium)
                        } else {
                            Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(MaterialTheme.shapes.medium)
                        }

                        Box(modifier = previewModifier) {
                            AsyncImage(
                                model = selectedPhotoUri,
                                contentDescription = "Selected complaint photo",
                                contentScale = if (hasDimensions) ContentScale.FillBounds else ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            val detections = visionAnalysis?.detections.orEmpty()
                            if (detections.isNotEmpty() && hasDimensions) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val strokeWidthPx = 2.5.dp.toPx()
                                    detections.forEach { det ->
                                        if (det.normalizedBbox.size == 4) {
                                            val x1 = det.normalizedBbox[0] * size.width
                                            val y1 = det.normalizedBbox[1] * size.height
                                            val x2 = det.normalizedBbox[2] * size.width
                                            val y2 = det.normalizedBbox[3] * size.height
                                            val boxColor = when (det.urgency) {
                                                Complaint.URGENCY_URGENT -> Color(0xFFD32F2F)
                                                Complaint.URGENCY_HIGH -> Color(0xFFEF6C00)
                                                else -> Color(0xFF1B5E20)
                                            }
                                            drawRect(
                                                color = boxColor,
                                                topLeft = Offset(x1, y1),
                                                size = Size(
                                                    width = (x2 - x1).coerceAtLeast(4f),
                                                    height = (y2 - y1).coerceAtLeast(4f)
                                                ),
                                                style = Stroke(width = strokeWidthPx)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Compressed on upload",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = onAnalyzePhoto,
                                    enabled = !isSubmitting && !isAnalyzingPhoto
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DocumentScanner,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (isAnalyzingPhoto) "Scanning..." else "Scan")
                                }
                                IconButton(
                                    onClick = onConfigureVisionServer,
                                    enabled = !isSubmitting
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Settings,
                                        contentDescription = "YOLO Vision Server URL",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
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

                        if (isAnalyzingPhoto) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                KbShimmerText(
                                    text = "Analyzing complaint photo with AI Vision...",
                                    style = MaterialTheme.typography.bodySmall,
                                    baseColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    highlightColor = MaterialTheme.colorScheme.primary
                                )
                            }
                        } else if (visionAnalysis != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = when {
                                                visionAnalysis.isGeminiFallback ->
                                                    "Gemini AI Vision (${visionAnalysis.inferenceMs.toInt()} ms) • YOLO fallback"
                                                visionAnalysis.isOnDeviceOcrFallback ->
                                                    "On-Device OCR Scan (${visionAnalysis.inferenceMs.toInt()} ms)"
                                                else ->
                                                    "YOLO11 Vision (${visionAnalysis.inferenceMs.toInt()} ms)"
                                            },
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (visionAnalysis.cacheHit) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.primary,
                                                shape = RoundedCornerShape(50)
                                            ) {
                                                Text(
                                                    text = "Cached • Instant",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = visionAnalysis.summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    if (visionAnalysis.detections.isNotEmpty()) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            visionAnalysis.detections.take(4).forEach { det ->
                                                Surface(
                                                    color = MaterialTheme.colorScheme.surface,
                                                    shape = MaterialTheme.shapes.extraSmall
                                                ) {
                                                    Text(
                                                        text = "${det.displayLabel} ${det.confidencePercent}%",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (visionError != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = visionError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = onAnalyzePhoto) {
                                            Text("Retry Scan")
                                        }
                                        TextButton(onClick = onConfigureVisionServer) {
                                            Text("Server URL")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isSubmitting,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Box(modifier = Modifier.weight(1.5f)) {
                    KbMorphingProgressButton(
                        text = "Submit",
                        isLoading = isSubmitting,
                        onClick = onSubmit,
                        enabled = !isSubmitting,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ResidentComplaintDetailDialog(
    complaint: Complaint,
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = ComplaintFormatters.categoryDisplayName(complaint.category),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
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

                if (!complaint.photoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = complaint.photoUrl,
                        contentDescription = "Complaint photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .clip(MaterialTheme.shapes.medium)
                    )
                }

                if (!complaint.adminRemarks.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Latest Reply: ${complaint.adminRemarks}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                HorizontalDivider()
                ComplaintStatusHistoryTimeline(history = complaint.statusHistory)
            }

            HorizontalDivider()

            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Close")
            }
        }
    }
}

@Composable
private fun VisionServerUrlDialog(
    initialUrl: String,
    onSave: (String) -> String?,
    onDismiss: () -> Unit
) {
    var urlInput by remember(initialUrl) { mutableStateOf(initialUrl) }
    var urlError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("YOLO Vision API Server") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Set the FastAPI YOLO11 backend base URL. Use http://10.0.2.2:8000 on Emulator, http://<PC-WiFi-IP>:8000 on a physical phone, an HTTPS server URL, or leave blank to use built-in Gemini AI Vision.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = {
                        urlInput = it
                        urlError = null
                    },
                    label = { Text("Base URL") },
                    placeholder = { Text("http://10.0.2.2:8000") },
                    isError = urlError != null,
                    supportingText = urlError?.let { { Text(it) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val err = onSave(urlInput)
                if (err != null) {
                    urlError = err
                } else {
                    onDismiss()
                }
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
