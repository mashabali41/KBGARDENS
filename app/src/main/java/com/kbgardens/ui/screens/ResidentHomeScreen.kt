package com.kbgardens.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kbgardens.R
import com.kbgardens.data.model.Complaint
import com.kbgardens.data.model.User
import com.kbgardens.ui.announcements.AnnouncementsViewModel
import com.kbgardens.ui.bills.BillFormatters
import com.kbgardens.ui.bills.ResidentBillsViewModel
import com.kbgardens.ui.complaints.ResidentComplaintsViewModel
import com.kbgardens.ui.settings.AppPreferencesState
import com.kbgardens.ui.settings.AppPreferencesViewModel
import com.kbgardens.ui.settings.LocalIsDarkTheme
import com.kbgardens.ui.settings.kbString

/**
 * Dashboard screen for authenticated KB Gardens residents showing live billing dues,
 * overdue count, next due date, upcoming bills, and module access.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResidentHomeScreen(
    currentUser: User?,
    preferences: AppPreferencesState,
    appPreferencesViewModel: AppPreferencesViewModel,
    residentBillsViewModel: ResidentBillsViewModel,
    residentComplaintsViewModel: ResidentComplaintsViewModel,
    announcementsViewModel: AnnouncementsViewModel,
    onOpenBills: () -> Unit,
    onOpenBillDetail: (String) -> Unit,
    onPayBill: (String) -> Unit = {},
    onOpenPaymentHistory: () -> Unit,
    onOpenSocietyMap: () -> Unit,
    onOpenComplaints: () -> Unit,
    onOpenAiAssistant: () -> Unit,
    onOpenNotifications: () -> Unit,
    unreadNotificationsCount: Int = 0,
    onSignOut: () -> Unit
) {
    val billsUiState by residentBillsViewModel.uiState.collectAsStateWithLifecycle()
    val complaintsUiState by residentComplaintsViewModel.uiState.collectAsStateWithLifecycle()
    val announcementsUiState by announcementsViewModel.uiState.collectAsStateWithLifecycle()
    val openComplaintsCount = complaintsUiState.allComplaints.count {
        it.status != Complaint.STATUS_RESOLVED
    }
    val summary = billsUiState.summary
    val (warnContainer, onWarnContainer, _) = warningColors()
    val isCurrentlyDark = LocalIsDarkTheme.current
    var showAppearanceDialog by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }
    var quickFabExpanded by remember { mutableStateOf(false) }

    if (showAppearanceDialog) {
        AppearanceAndLanguageDialog(
            preferences = preferences,
            onSelectLanguage = appPreferencesViewModel::setLanguage,
            onSelectThemeMode = appPreferencesViewModel::setThemeMode,
            onDismiss = { showAppearanceDialog = false }
        )
    }

    if (showSignOutDialog) {
        ConfirmSignOutDialog(
            onConfirm = {
                showSignOutDialog = false
                onSignOut()
            },
            onDismiss = { showSignOutDialog = false }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = kbString(R.string.resident_portal_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    NotificationBellTopAction(
                        unreadCount = unreadNotificationsCount,
                        onClick = onOpenNotifications
                    )
                    LanguageAndThemeTopActions(
                        preferences = preferences,
                        isCurrentlyDark = isCurrentlyDark,
                        onToggleLanguage = appPreferencesViewModel::toggleLanguage,
                        onToggleTheme = { appPreferencesViewModel.toggleDarkMode(isCurrentlyDark) },
                        onOpenSettingsDialog = { showAppearanceDialog = true },
                        onSelectLanguage = appPreferencesViewModel::setLanguage,
                        onSelectThemeMode = appPreferencesViewModel::setThemeMode
                    )
                    IconButton(onClick = { showSignOutDialog = true }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = kbString(R.string.cd_sign_out)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        floatingActionButton = {
            val nextPayableId = billsUiState.unpaidBills.firstOrNull()?.id
            val gooeyActions = remember(nextPayableId) {
                listOf(
                    KbGooeyFabAction(
                        label = if (nextPayableId != null) "Pay Next Bill" else "View Bills",
                        icon = Icons.Default.Payment,
                        onClick = {
                            if (nextPayableId != null) onPayBill(nextPayableId) else onOpenBills()
                        }
                    ),
                    KbGooeyFabAction(
                        label = "New Complaint",
                        icon = Icons.Default.ReportProblem,
                        onClick = onOpenComplaints
                    ),
                    KbGooeyFabAction(
                        label = "Ask AI Guide",
                        icon = Icons.Default.AutoAwesome,
                        onClick = onOpenAiAssistant
                    ),
                    KbGooeyFabAction(
                        label = "Society Map",
                        icon = Icons.Default.Map,
                        onClick = onOpenSocietyMap
                    )
                )
            }
            KbGooeyPlusFab(
                actions = gooeyActions,
                expanded = quickFabExpanded,
                onExpandedChange = { quickFabExpanded = it }
            )
        }
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = billsUiState.isRefreshing || complaintsUiState.isRefreshing,
            onRefresh = {
                residentBillsViewModel.refresh()
                residentComplaintsViewModel.refresh()
                announcementsViewModel.refresh()
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val (tiltState, scrollTilt) = rememberKbScrollTiltState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(tiltState.connection)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            KbHeroHeaderCard(
                title = currentUser?.name?.takeIf { it.isNotBlank() } ?: "Resident Portal",
                subtitle = currentUser?.email ?: "Khuda Bakhsh Housing Project • Near DHA Phase 6",
                badgeText = currentUser?.plotId?.takeIf { it.isNotBlank() }?.let { "Assigned Plot: $it" }
                    ?: "Verified Resident",
                icon = Icons.Default.Home,
                modifier = Modifier.kbVelocityTilt(scrollTilt)
            )

            // Quick AI Assistant launch pill
            Surface(
                onClick = onOpenAiAssistant,
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                shadowElevation = 2.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .kbMagnetic(maxPullDp = 5.dp)
                    .kbVelocityTilt(scrollTilt)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = kbString(R.string.open_ai_assistant),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = kbString(R.string.ai_assistant_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Live Billing Dashboard Summary
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .kb3dTilt(maxTiltDeg = 4.5f)
                    .kbVelocityTilt(scrollTilt),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = kbString(R.string.billing_summary),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        KbStateSwap(
                            targetState = billsUiState.isLoading to (summary.totalDuePkr <= 0.0),
                            label = "homeBillingBadgeSwap"
                        ) { (loading, caughtUp) ->
                            when {
                                loading -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                }
                                caughtUp -> {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(50)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = kbString(R.string.all_caught_up),
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = kbString(R.string.total_due),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                )
                                KbNumberPopAmount(
                                    amount = summary.totalDuePkr,
                                    formatAmount = BillFormatters::formatPkr,
                                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (billsUiState.unpaidBills.isNotEmpty()) {
                                KbNumberPopInt(
                                    count = billsUiState.unpaidBills.size,
                                    suffix = " unpaid",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DashboardMetricTile(
                            label = kbString(R.string.overdue),
                            value = "${summary.overdueCount} bill(s)",
                            countValue = summary.overdueCount,
                            countSuffix = " bill(s)",
                            containerColor = if (summary.overdueCount > 0) {
                                warnContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            },
                            contentColor = if (summary.overdueCount > 0) {
                                onWarnContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.weight(1f)
                        )
                        DashboardMetricTile(
                            label = kbString(R.string.next_due_date),
                            value = summary.nextDueDateMillis?.let { BillFormatters.formatDateUtc(it) }
                                ?: kbString(R.string.no_unpaid_bills),
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (summary.pendingTotalPkr > 0.0) {
                        Text(
                            text = "Pending verification: ${BillFormatters.formatPkr(summary.pendingTotalPkr)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (billsUiState.anomalyAlerts.isNotEmpty()) {
                        val firstAlert = billsUiState.anomalyAlerts.values.first()
                        BillAnomalyBanner(alert = firstAlert)
                    }

                    val nextPayableBillId = billsUiState.unpaidBills.firstOrNull()?.id
                    if (nextPayableBillId != null) {
                        Button(
                            onClick = { onPayBill(nextPayableBillId) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .kbMagnetic()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Payment,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(kbString(R.string.pay_next_bill))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (nextPayableBillId == null) {
                            Button(
                                onClick = onOpenBills,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(kbString(R.string.view_bills))
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = onOpenBills,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(kbString(R.string.view_bills))
                            }
                        }
                        OutlinedButton(
                            onClick = onOpenPaymentHistory,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(kbString(R.string.receipts_short))
                        }
                    }
                }
            }

            // 2x2 Quick Services Grid
            KbSectionHeader(title = kbString(R.string.quick_services))

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KbQuickActionTile(
                        title = kbString(R.string.ai_assistant_title),
                        subtitle = "Guided bills, FAQs & Urdu/EN",
                        icon = Icons.Default.AutoAwesome,
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = onOpenAiAssistant,
                        modifier = Modifier.weight(1f)
                    )
                    KbQuickActionTile(
                        title = kbString(R.string.my_complaints_title),
                        subtitle = if (openComplaintsCount > 0) {
                            "Track active updates"
                        } else {
                            "Report plot or utility issue"
                        },
                        icon = Icons.Default.ReportProblem,
                        badgeText = if (openComplaintsCount > 0) "$openComplaintsCount open" else null,
                        accentColor = if (openComplaintsCount > 0) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.secondary
                        },
                        onClick = onOpenComplaints,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KbQuickActionTile(
                        title = kbString(R.string.interactive_society_map),
                        subtitle = "Amenities & available plots",
                        icon = Icons.Default.Map,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        onClick = onOpenSocietyMap,
                        modifier = Modifier.weight(1f)
                    )
                    KbQuickActionTile(
                        title = kbString(R.string.payment_history_title),
                        subtitle = "Verified receipts & PDFs",
                        icon = Icons.Default.History,
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = onOpenPaymentHistory,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (billsUiState.unpaidBills.isNotEmpty()) {
                KbSectionHeader(
                    title = kbString(R.string.upcoming_overdue_bills),
                    actionLabel = kbString(R.string.see_all),
                    onAction = onOpenBills
                )

                billsUiState.unpaidBills.take(3).forEach { bill ->
                    BillSummaryCard(
                        bill = bill,
                        showPlotLocation = false,
                        anomalyAlert = bill.id?.let(billsUiState.anomalyAlerts::get),
                        onClick = { bill.id?.let(onOpenBillDetail) }
                    )
                }
            }

            KbSectionHeader(title = kbString(R.string.society_announcements))

            KbSkeletonHandoff(
                isLoading = announcementsUiState.isLoading,
                skeleton = {
                    val organicBrush = rememberKbOrganicShimmerBrush()
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.55f)
                                    .height(16.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(organicBrush)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.85f)
                                    .height(14.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(organicBrush)
                            )
                            KbShimmerText(
                                text = "Syncing society updates...",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            ) {
                if (announcementsUiState.announcements.isEmpty()) {
                    PlaceholderModuleCard(
                        title = "No Announcements Yet",
                        description = kbString(R.string.empty_announcements)
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        announcementsUiState.announcements.take(5).forEach { announcement ->
                            AnnouncementCard(announcement = announcement)
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun DashboardMetricTile(
    label: String,
    value: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    countValue: Int? = null,
    countSuffix: String = ""
) {
    Card(
        modifier = modifier.kb3dTilt(maxTiltDeg = 5f),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor.copy(alpha = 0.8f)
            )
            if (countValue != null) {
                KbNumberPopInt(
                    count = countValue,
                    suffix = countSuffix,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = contentColor
                )
            } else {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = contentColor
                )
            }
        }
    }
}

@Composable
internal fun PlaceholderModuleCard(
    title: String,
    description: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
