package com.kbgardens.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import com.kbgardens.R
import com.kbgardens.data.model.User
import com.kbgardens.ui.settings.AppPreferencesState
import com.kbgardens.ui.settings.AppPreferencesViewModel
import com.kbgardens.ui.settings.LocalIsDarkTheme
import com.kbgardens.ui.settings.kbString

/**
 * Administration dashboard screen for KB Gardens administrators.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminHomeScreen(
    currentUser: User?,
    preferences: AppPreferencesState,
    appPreferencesViewModel: AppPreferencesViewModel,
    isSeedingPlots: Boolean,
    plotSeedStatus: String?,
    onOpenResidents: () -> Unit,
    onOpenBills: () -> Unit,
    onOpenPayments: () -> Unit,
    onOpenPaymentSettings: () -> Unit,
    onOpenComplaints: () -> Unit,
    onOpenAnnouncements: () -> Unit,
    onOpenSocietyMap: () -> Unit,
    onOpenNotifications: () -> Unit,
    unreadNotificationsCount: Int = 0,
    onSeedPlots: () -> Unit,
    onSignOut: () -> Unit
) {
    val isCurrentlyDark = LocalIsDarkTheme.current
    var showAppearanceDialog by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }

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
                        text = kbString(R.string.admin_portal_title),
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
        }
    ) { innerPadding ->
        val (tiltState, scrollTilt) = rememberKbScrollTiltState()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .nestedScroll(tiltState.connection)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            KbHeroHeaderCard(
                title = currentUser?.name?.takeIf { it.isNotBlank() } ?: "Administration Console",
                subtitle = currentUser?.email ?: "Manage residents, plot billing, complaints, notices & collections",
                badgeText = "Role: ADMIN • Verified",
                icon = Icons.Default.AdminPanelSettings,
                modifier = Modifier.kbVelocityTilt(scrollTilt)
            )

            KbSectionHeader(title = "Society Operations")

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KbQuickActionTile(
                        title = "Residents & Plots",
                        subtitle = "St#1–St#11 assignments & access",
                        icon = Icons.Default.People,
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = onOpenResidents,
                        modifier = Modifier.weight(1f)
                    )
                    KbQuickActionTile(
                        title = "Utility Bills",
                        subtitle = "Single, bulk & anomaly alerts",
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        onClick = onOpenBills,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KbQuickActionTile(
                        title = "Review Payments",
                        subtitle = "Approve receipts & issue PDFs",
                        icon = Icons.Default.Payments,
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = onOpenPayments,
                        modifier = Modifier.weight(1f)
                    )
                    KbQuickActionTile(
                        title = "Payment Accounts",
                        subtitle = "Bank, Raast & Mobile Wallet",
                        icon = Icons.Default.AccountBalance,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        onClick = onOpenPaymentSettings,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KbQuickActionTile(
                        title = "Complaints",
                        subtitle = "AI triage, status & replies",
                        icon = Icons.Default.ReportProblem,
                        accentColor = MaterialTheme.colorScheme.error,
                        onClick = onOpenComplaints,
                        modifier = Modifier.weight(1f)
                    )
                    KbQuickActionTile(
                        title = "Announcements",
                        subtitle = "Notices & push alerts",
                        icon = Icons.Default.Campaign,
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = onOpenAnnouncements,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Card(
                onClick = onOpenSocietyMap,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Map,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Text(
                            text = "Interactive Society Map",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "View the society master plan, inspect amenities, and mark plots as AVAILABLE_FOR_SALE for residents.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onOpenSocietyMap,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .kbMagnetic()
                    ) {
                        Text("Open Society Map")
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Society Plots Seed (St#1–St#11)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Text(
                        text = plotSeedStatus
                            ?: "Sample 25x50 ft plots from assets/seed_plots.json are seeded automatically if Firestore is empty.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    OutlinedButton(
                        onClick = onSeedPlots,
                        enabled = !isSeedingPlots,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        if (isSeedingPlots) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text("Verify / Seed Plots")
                        }
                    }
                }
            }
        }
    }
}
