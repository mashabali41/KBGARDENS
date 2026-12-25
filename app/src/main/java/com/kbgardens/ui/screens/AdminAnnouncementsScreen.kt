package com.kbgardens.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kbgardens.data.model.Announcement
import com.kbgardens.data.model.User
import com.kbgardens.ui.announcements.AnnouncementsViewModel
import com.kbgardens.ui.complaints.ComplaintFormatters

/**
 * Shared announcement card reused across Admin Announcements and the Resident dashboard feed.
 */
@Composable
internal fun AnnouncementCard(
    announcement: Announcement,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val priority = announcement.priority ?: Announcement.PRIORITY_NORMAL
    val isUrgent = Announcement.PRIORITY_URGENT.equals(priority, ignoreCase = true)
    val isImportant = Announcement.PRIORITY_IMPORTANT.equals(priority, ignoreCase = true)
    val (warnContainer, onWarnContainer, warnAccent) = warningColors()

    val cardColor = when {
        isUrgent -> warnContainer.copy(alpha = 0.45f)
        isImportant -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.surface
    }
    val border = when {
        isUrgent -> BorderStroke(1.5.dp, warnAccent)
        isImportant -> BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f))
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    val iconAccent = if (isUrgent) onWarnContainer else MaterialTheme.colorScheme.primary
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        colors = CardDefaults.cardColors(containerColor = cardColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = border
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = iconAccent.copy(alpha = 0.14f),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isUrgent) Icons.Default.Warning else Icons.Default.Campaign,
                                contentDescription = null,
                                tint = iconAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Text(
                        text = announcement.title.orEmpty(),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                AnnouncementPriorityBadge(priority = priority)
            }

            Text(
                text = announcement.body.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val author = announcement.authorName?.takeIf { it.isNotBlank() } ?: "Administration"
                Text(
                    text = "$author • ${ComplaintFormatters.formatTimestamp(announcement.createdAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )

                if (onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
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
            }
        }
    }
}

@Composable
internal fun AnnouncementPriorityBadge(priority: String) {
    val (warnContainer, onWarnContainer, _) = warningColors()
    val (bg, fg) = when {
        Announcement.PRIORITY_URGENT.equals(priority, ignoreCase = true) ->
            warnContainer to onWarnContainer
        Announcement.PRIORITY_IMPORTANT.equals(priority, ignoreCase = true) ->
            MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        else ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(color = bg, shape = MaterialTheme.shapes.small) {
        Text(
            text = priority.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

/**
 * Admin screen for posting society-wide announcements with title, body, and priority.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminAnnouncementsScreen(
    currentUser: User?,
    announcementsViewModel: AnnouncementsViewModel,
    onNavigateBack: () -> Unit
) {
    val uiState by announcementsViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var lastSnackbarError by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        announcementsViewModel.snackbarEvents.collect { event ->
            lastSnackbarError = event.isError
            snackbarHostState.showSnackbar(
                message = event.message,
                duration = SnackbarDuration.Short
            )
        }
    }

    if (uiState.showCreateDialog) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = announcementsViewModel::dismissCreateDialog,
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
                    text = "Post Announcement",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = uiState.title,
                        onValueChange = announcementsViewModel::onTitleChanged,
                        label = { Text("Title") },
                        isError = uiState.titleError != null,
                        supportingText = uiState.titleError?.let { { Text(it) } },
                        singleLine = true,
                        enabled = !uiState.isSubmitting,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = uiState.body,
                        onValueChange = announcementsViewModel::onBodyChanged,
                        label = { Text("Body") },
                        isError = uiState.bodyError != null,
                        supportingText = uiState.bodyError?.let { { Text(it) } },
                        minLines = 3,
                        maxLines = 6,
                        enabled = !uiState.isSubmitting,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Priority",
                        style = MaterialTheme.typography.labelLarge
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AnnouncementsViewModel.PRIORITIES.forEach { priority ->
                            FilterChip(
                                selected = uiState.priority == priority,
                                onClick = {
                                    if (!uiState.isSubmitting) {
                                        announcementsViewModel.onPrioritySelected(priority)
                                    }
                                },
                                label = { Text(priority) }
                            )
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
                        onClick = announcementsViewModel::dismissCreateDialog,
                        enabled = !uiState.isSubmitting,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel")
                    }
                    Box(modifier = Modifier.weight(1.5f)) {
                        KbMorphingProgressButton(
                            text = "Publish",
                            isLoading = uiState.isSubmitting,
                            onClick = { announcementsViewModel.publishAnnouncement(currentUser) },
                            enabled = !uiState.isSubmitting,
                            buttonHeight = 48.dp
                        )
                    }
                }
            }
        }
    }

    uiState.announcementPendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = announcementsViewModel::dismissDeleteDialog,
            title = { Text("Delete Announcement") },
            text = { Text("Delete \"${item.title.orEmpty()}\"?") },
            confirmButton = {
                KbHoldToConfirmButton(
                    label = "Delete",
                    holdHint = "Hold",
                    icon = Icons.Default.Delete,
                    enabled = !uiState.isSubmitting,
                    onConfirmed = announcementsViewModel::confirmDelete
                )
            },
            dismissButton = {
                TextButton(
                    onClick = announcementsViewModel::dismissDeleteDialog,
                    enabled = !uiState.isSubmitting
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Announcements") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Admin Home"
                        )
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
            FloatingActionButton(
                onClick = announcementsViewModel::openCreateDialog,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(imageVector = Icons.Default.Add, contentDescription = "Post Announcement")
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
        KbSkeletonHandoff(
            isLoading = uiState.isLoading,
            skeleton = { ShimmerListPlaceholder(itemCount = 4, cardHeight = 112.dp) },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (uiState.announcements.isEmpty()) {
                KbEmptyState(
                    icon = Icons.Default.Campaign,
                    title = "No announcements yet",
                    message = "Tap below to publish a notice to all KB Gardens residents.",
                    actionLabel = "Post Announcement",
                    onAction = announcementsViewModel::openCreateDialog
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
                        top = 16.dp,
                        bottom = 88.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = uiState.announcements,
                        key = { it.id ?: "${it.title}_${it.createdAt}" }
                    ) { announcement ->
                        AnnouncementCard(
                            announcement = announcement,
                            onDelete = { announcementsViewModel.requestDelete(announcement) },
                            modifier = Modifier
                                .animateItem()
                                .kbVelocityTilt(scrollTilt)
                        )
                    }
                }
            }
        }
    }
}
