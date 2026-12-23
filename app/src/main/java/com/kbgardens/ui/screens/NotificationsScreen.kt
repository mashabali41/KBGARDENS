package com.kbgardens.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kbgardens.R
import com.kbgardens.notifications.KbNotificationCategory
import com.kbgardens.notifications.KbNotificationFilter
import com.kbgardens.notifications.KbNotificationHelper
import com.kbgardens.notifications.KbNotificationItem
import com.kbgardens.notifications.KbNotificationPrefs
import com.kbgardens.notifications.NotificationsViewModel
import com.kbgardens.ui.complaints.ComplaintFormatters
import com.kbgardens.ui.settings.kbString

/**
 * Reusable TopAppBar bell action showing live unread notification badge count.
 */
@Composable
internal fun NotificationBellTopAction(
    unreadCount: Int,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick) {
        BadgedBox(
            badge = {
                if (unreadCount > 0) {
                    Badge {
                        Text(if (unreadCount > 99) "99+" else unreadCount.toString())
                    }
                }
            }
        ) {
            Icon(
                imageVector = Icons.Default.Notifications,
                contentDescription = kbString(R.string.cd_notifications)
            )
        }
    }
}

/**
 * In-app Notification Center displaying bill alerts, due-date reminders, payment updates,
 * complaint updates, announcements, and admin alerts with deep-link navigation and settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    notificationsViewModel: NotificationsViewModel,
    onOpenNotificationTarget: (KbNotificationItem) -> Unit,
    onNavigateBack: () -> Unit
) {
    val uiState by notificationsViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        notificationsViewModel.refreshPermissionState()
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            title = { Text(kbString(R.string.clear_all_notifications)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Hold below to permanently clear all notifications from this device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    KbHoldToConfirmButton(
                        label = kbString(R.string.clear_all_notifications),
                        holdHint = "Hold to clear inbox",
                        onConfirmed = {
                            showClearConfirmDialog = false
                            notificationsViewModel.clearAll()
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showClearConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (uiState.showSettingsDialog) {
        NotificationSettingsDialog(
            prefs = uiState.prefs,
            isAdmin = uiState.isAdmin,
            hasNotificationPermission = uiState.hasNotificationPermission,
            onRequestPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onOpenSystemSettings = { KbNotificationHelper.openSystemNotificationSettings(context) },
            onUpdatePrefs = notificationsViewModel::updatePrefs,
            onDismiss = notificationsViewModel::dismissSettingsDialog
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(kbString(R.string.notifications_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = kbString(R.string.cd_back)
                        )
                    }
                },
                actions = {
                    if (uiState.unreadCount > 0) {
                        IconButton(onClick = notificationsViewModel::markAllRead) {
                            Icon(
                                imageVector = Icons.Default.DoneAll,
                                contentDescription = kbString(R.string.mark_all_read)
                            )
                        }
                    }
                    if (uiState.items.isNotEmpty()) {
                        IconButton(onClick = { showClearConfirmDialog = true }) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = kbString(R.string.clear_all_notifications)
                            )
                        }
                    }
                    IconButton(onClick = notificationsViewModel::openSettingsDialog) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = kbString(R.string.notification_settings_title)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (!uiState.hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                NotificationPermissionBanner(
                    onEnableClick = {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    },
                    onSystemSettingsClick = {
                        KbNotificationHelper.openSystemNotificationSettings(context)
                    }
                )
            }

            val filterOptions = if (uiState.isAdmin) {
                listOf(
                    KbNotificationFilter.ALL to "All",
                    KbNotificationFilter.ADMIN_ALERT to "Admin Alerts",
                    KbNotificationFilter.ANNOUNCEMENT to "Announcements"
                )
            } else {
                listOf(
                    KbNotificationFilter.ALL to "All",
                    KbNotificationFilter.BILL to "Bills",
                    KbNotificationFilter.PAYMENT to "Payments",
                    KbNotificationFilter.COMPLAINT to "Complaints",
                    KbNotificationFilter.ANNOUNCEMENT to "Notices"
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filterOptions.forEach { (filter, label) ->
                    FilterChip(
                        selected = uiState.selectedFilter == filter,
                        onClick = { notificationsViewModel.selectFilter(filter) },
                        label = { Text(label) }
                    )
                }
            }

            if (uiState.filteredItems.isEmpty()) {
                KbEmptyState(
                    icon = if (uiState.prefs.enabled) Icons.Default.Notifications else Icons.Default.NotificationsOff,
                    title = kbString(R.string.empty_notifications_title),
                    message = kbString(R.string.empty_notifications_body),
                    actionLabel = kbString(R.string.notification_settings_title),
                    onAction = notificationsViewModel::openSettingsDialog,
                    modifier = Modifier.weight(1f)
                )
            } else {
                val (scrollTiltState, tiltDegrees) = rememberKbScrollTiltState()
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .nestedScroll(scrollTiltState.connection),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uiState.filteredItems, key = { it.id }) { item ->
                        NotificationItemCard(
                            item = item,
                            onClick = {
                                notificationsViewModel.markAsRead(item.id)
                                onOpenNotificationTarget(item)
                            },
                            onDismiss = {
                                notificationsViewModel.deleteNotification(item.id)
                            },
                            modifier = Modifier
                                .animateItem()
                                .kbVelocityTilt(tiltDegrees)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationPermissionBanner(
    onEnableClick: () -> Unit,
    onSystemSettingsClick: () -> Unit
) {
    val (warnContainer, onWarnContainer, warnAccent) = warningColors()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        colors = CardDefaults.cardColors(containerColor = warnContainer),
        border = BorderStroke(1.dp, warnAccent)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = kbString(R.string.notification_permission_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = onWarnContainer
            )
            Text(
                text = kbString(R.string.notification_permission_body),
                style = MaterialTheme.typography.bodySmall,
                color = onWarnContainer
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onEnableClick) {
                    Text(kbString(R.string.allow_notifications))
                }
                OutlinedButton(onClick = onSystemSettingsClick) {
                    Text(kbString(R.string.open_settings))
                }
            }
        }
    }
}

@Composable
private fun NotificationItemCard(
    item: KbNotificationItem,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (icon, accentColor, categoryLabel) = categoryMeta(item.category)
    val containerColor = if (item.isRead) {
        MaterialTheme.colorScheme.surface
    } else {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
    }

    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(
            width = if (item.isRead) 1.dp else 1.5.dp,
            color = if (item.isRead) {
                MaterialTheme.colorScheme.outlineVariant
            } else {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Surface(
                shape = CircleShape,
                color = accentColor.copy(alpha = 0.14f),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = accentColor.copy(alpha = 0.12f),
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = categoryLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = accentColor,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (!item.isRead) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(8.dp)
                            ) {}
                        }
                        Text(
                            text = ComplaintFormatters.formatTimestamp(item.createdAtMillis),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (item.isRead) FontWeight.Medium else FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = item.body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Remove notification",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationSettingsDialog(
    prefs: KbNotificationPrefs,
    isAdmin: Boolean,
    hasNotificationPermission: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onUpdatePrefs: ((KbNotificationPrefs) -> KbNotificationPrefs) -> Unit,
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
            Text(
                text = kbString(R.string.notification_settings_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NotificationToggleRow(
                    title = "Enable Notifications",
                    subtitle = "Master toggle for push and local alerts",
                    checked = prefs.enabled,
                    onCheckedChange = { checked ->
                        onUpdatePrefs { it.copy(enabled = checked) }
                    }
                )

                HorizontalDivider()

                if (!isAdmin) {
                    NotificationToggleRow(
                        title = "Utility Bills & Due Reminders",
                        subtitle = "New bills, upcoming due dates, and overdue alerts",
                        checked = prefs.billsAndDueReminders,
                        enabled = prefs.enabled,
                        onCheckedChange = { checked ->
                            onUpdatePrefs { it.copy(billsAndDueReminders = checked) }
                        }
                    )

                    if (prefs.enabled && prefs.billsAndDueReminders) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Remind before bill due date",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(1, 3, 5).forEach { days ->
                                    FilterChip(
                                        selected = prefs.billReminderDaysBefore == days,
                                        onClick = {
                                            onUpdatePrefs { it.copy(billReminderDaysBefore = days) }
                                        },
                                        label = { Text("$days day${if (days > 1) "s" else ""}") }
                                    )
                                }
                            }
                        }
                    }

                    NotificationToggleRow(
                        title = "Payment Updates",
                        subtitle = "Receipt approvals, rejections, and online confirmations",
                        checked = prefs.payments,
                        enabled = prefs.enabled,
                        onCheckedChange = { checked ->
                            onUpdatePrefs { it.copy(payments = checked) }
                        }
                    )

                    NotificationToggleRow(
                        title = "Complaint Updates",
                        subtitle = "Status transitions and administration remarks",
                        checked = prefs.complaints,
                        enabled = prefs.enabled,
                        onCheckedChange = { checked ->
                            onUpdatePrefs { it.copy(complaints = checked) }
                        }
                    )
                } else {
                    NotificationToggleRow(
                        title = "Admin Action Alerts",
                        subtitle = "New payment receipts, complaints, and listing inquiries",
                        checked = prefs.adminAlerts,
                        enabled = prefs.enabled,
                        onCheckedChange = { checked ->
                            onUpdatePrefs { it.copy(adminAlerts = checked) }
                        }
                    )
                }

                NotificationToggleRow(
                    title = "Society Announcements",
                    subtitle = "Official notices and urgent alerts from administration",
                    checked = prefs.announcements,
                    enabled = prefs.enabled,
                    onCheckedChange = { checked ->
                        onUpdatePrefs { it.copy(announcements = checked) }
                    }
                )

                if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onRequestPermission) {
                            Text(kbString(R.string.allow_notifications))
                        }
                        TextButton(onClick = onOpenSystemSettings) {
                            Text(kbString(R.string.open_settings))
                        }
                    }
                }
            }
            HorizontalDivider()
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(kbString(R.string.done))
            }
        }
    }
}

@Composable
private fun NotificationToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        KbSquashSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}

@Composable
private fun categoryMeta(category: KbNotificationCategory): Triple<ImageVector, Color, String> {
    return when (category) {
        KbNotificationCategory.BILL -> Triple(
            Icons.AutoMirrored.Filled.ReceiptLong,
            MaterialTheme.colorScheme.primary,
            "Bill"
        )
        KbNotificationCategory.PAYMENT -> Triple(
            Icons.Default.Payments,
            MaterialTheme.colorScheme.secondary,
            "Payment"
        )
        KbNotificationCategory.COMPLAINT -> Triple(
            Icons.Default.ReportProblem,
            MaterialTheme.colorScheme.error,
            "Complaint"
        )
        KbNotificationCategory.ANNOUNCEMENT -> Triple(
            Icons.Default.Campaign,
            MaterialTheme.colorScheme.tertiary,
            "Notice"
        )
        KbNotificationCategory.ADMIN_ALERT -> Triple(
            Icons.Default.AdminPanelSettings,
            MaterialTheme.colorScheme.primary,
            "Admin"
        )
        KbNotificationCategory.GENERAL -> Triple(
            Icons.Default.Notifications,
            MaterialTheme.colorScheme.primary,
            "Alert"
        )
    }
}
