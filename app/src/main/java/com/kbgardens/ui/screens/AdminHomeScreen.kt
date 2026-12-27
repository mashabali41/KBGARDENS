package com.kbgardens.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Dataset
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kbgardens.R
import com.kbgardens.data.model.Bill
import com.kbgardens.data.model.Complaint
import com.kbgardens.data.model.Payment
import com.kbgardens.data.model.Plot
import com.kbgardens.data.model.User
import com.kbgardens.ui.admin.AdminResidentsViewModel
import com.kbgardens.ui.announcements.AnnouncementsViewModel
import com.kbgardens.ui.bills.AdminBillsViewModel
import com.kbgardens.ui.bills.BillFormatters
import com.kbgardens.ui.complaints.AdminComplaintsViewModel
import com.kbgardens.ui.map.AmenityMarker
import com.kbgardens.ui.map.SocietyMapViewModel
import com.kbgardens.ui.payments.AdminPaymentsViewModel
import com.kbgardens.ui.payments.PaymentFormatters
import com.kbgardens.ui.settings.AppPreferencesState
import com.kbgardens.ui.settings.AppPreferencesViewModel
import com.kbgardens.ui.settings.LocalIsDarkTheme
import com.kbgardens.ui.settings.kbString
import com.kbgardens.ui.theme.KbDeepGreen
import com.kbgardens.ui.theme.KbEmeraldGlow
import com.kbgardens.ui.theme.KbGoldBright
import com.kbgardens.ui.theme.KbLeafGreen
import com.kbgardens.ui.theme.KbObsidianCanvas
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt

private enum class AdminMapLayer(val label: String) {
    OCCUPANCY("Occupancy"),
    BILLS("Bills"),
    COMPLAINTS("Complaints"),
    FOR_SALE("For Sale")
}

private enum class AdminRailDestination(
    val label: String,
    val icon: ImageVector
) {
    OVERVIEW("Overview", Icons.Default.Dashboard),
    RESIDENTS("Residents", Icons.Default.People),
    BILLS("Bills", Icons.AutoMirrored.Filled.ReceiptLong),
    PAYMENTS("Payments", Icons.Default.Payments),
    COMPLAINTS("Complaints", Icons.Default.ReportProblem),
    NOTICES("Notices", Icons.Default.Campaign),
    MAP("Map", Icons.Default.Map),
    ACCOUNTS("Accounts", Icons.Default.AccountBalance)
}

/**
 * Spatial OS-inspired Administration Dashboard for KB Gardens:
 * - Full-bleed interactive Society Master Plan floor canvas with plot & amenity pins
 * - Left collapsible glass navigation rail on tablets/landscape (`>= 600dp`)
 * - Floating glass top bar with search, notifications, language/theme toggles & profile
 * - Bottom-left analytics cards (Plot/Utility Mix arc gauge & Monthly Collections bar chart)
 * - Right inspector & KPI dock (2x2 overview, active lifecycle stage, recent alerts, selected plot)
 * - Responsive draggable BottomSheetScaffold on portrait phones preventing any label clipping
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
    onSignOut: () -> Unit,
    mapViewModel: SocietyMapViewModel = viewModel(),
    residentsViewModel: AdminResidentsViewModel = viewModel(),
    billsViewModel: AdminBillsViewModel = viewModel(),
    paymentsViewModel: AdminPaymentsViewModel = viewModel(),
    complaintsViewModel: AdminComplaintsViewModel = viewModel(),
    announcementsViewModel: AnnouncementsViewModel = viewModel()
) {
    val mapState by mapViewModel.uiState.collectAsStateWithLifecycle()
    val residentsState by residentsViewModel.uiState.collectAsStateWithLifecycle()
    val billsState by billsViewModel.uiState.collectAsStateWithLifecycle()
    val paymentsState by paymentsViewModel.uiState.collectAsStateWithLifecycle()
    val complaintsState by complaintsViewModel.uiState.collectAsStateWithLifecycle()
    val announcementsState by announcementsViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(currentUser?.uid, currentUser?.role, currentUser?.plotId) {
        mapViewModel.observePlotsForUser(currentUser)
        announcementsViewModel.observeForSignedInUser(currentUser?.uid)
    }

    val isCurrentlyDark = LocalIsDarkTheme.current
    var showAppearanceDialog by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedMapLayer by remember { mutableStateOf(AdminMapLayer.OCCUPANCY) }
    var railExpanded by remember { mutableStateOf(false) }
    var selectedBarIndex by remember { mutableIntStateOf(5) }
    var inspectedPlotId by remember { mutableStateOf<String?>(null) }
    var inspectedAmenity by remember { mutableStateOf<AmenityMarker?>(null) }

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

    // Derived live metrics from existing ViewModels
    val plots = remember(mapState.plots, residentsState.allPlots) {
        if (mapState.plots.isNotEmpty()) mapState.plots else residentsState.allPlots
    }
    val totalPlots = plots.size.coerceAtLeast(44)
    val occupiedPlots = remember(plots) { plots.count { it.status == Plot.STATUS_OCCUPIED } }
    val forSalePlots = remember(plots) { plots.count { SocietyMapViewModel.isPlotForSale(it) } }
    val vacantPlots = (plots.size - occupiedPlots - forSalePlots).coerceAtLeast(0)
    val occupancyPercent = if (totalPlots > 0) ((occupiedPlots * 100f) / totalPlots).roundToInt() else 0

    val activeResidents = remember(residentsState.allResidents) {
        residentsState.allResidents.count { it.user.isActive }
    }
    val totalResidents = residentsState.allResidents.size

    val unpaidOrPendingBills = remember(billsState.allBills) {
        billsState.allBills.filter { it.status != Bill.STATUS_PAID }
    }
    val overdueBillsCount = remember(billsState.allBills) {
        billsState.allBills.count { BillFormatters.isBillOverdue(it) }
    }
    val openComplaints = remember(complaintsState.allComplaints) {
        complaintsState.allComplaints.filter { it.status != Complaint.STATUS_RESOLVED }
    }

    // Default inspected plot when plots load
    LaunchedEffect(plots) {
        if (inspectedPlotId == null && inspectedAmenity == null && plots.isNotEmpty()) {
            val preferred = plots.firstOrNull { it.status == Plot.STATUS_OCCUPIED }
                ?: plots.first()
            inspectedPlotId = preferred.id
        }
    }

    val inspectedPlot = remember(plots, inspectedPlotId) {
        inspectedPlotId?.let { id -> plots.firstOrNull { it.id == id } }
    }

    // Search filtering across plots
    val matchingPlots = remember(plots, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) {
            plots
        } else {
            plots.filter { plot ->
                plot.plotNumber.orEmpty().lowercase(Locale.ROOT).contains(q) ||
                    plot.street.orEmpty().lowercase(Locale.ROOT).contains(q) ||
                    plot.residentName.orEmpty().lowercase(Locale.ROOT).contains(q) ||
                    plot.id.orEmpty().lowercase(Locale.ROOT).contains(q)
            }
        }
    }

    // Auto-focus first matching plot when searching
    LaunchedEffect(searchQuery, matchingPlots) {
        if (searchQuery.isNotBlank() && matchingPlots.isNotEmpty()) {
            inspectedAmenity = null
            inspectedPlotId = matchingPlots.first().id
        }
    }

    // Monthly revenue/collections bars (last 6 months from live payments + billed totals)
    val monthlyEntries = remember(paymentsState.allPayments, billsState.allBills) {
        buildMonthlyCollectionBars(
            payments = paymentsState.allPayments,
            bills = billsState.allBills
        )
    }

    val billSparkline = remember(billsState.allBills) {
        val grouped = billsState.allBills
            .groupBy { it.billingMonth.orEmpty() }
            .toSortedMap()
            .values
            .toList()
            .takeLast(7)
            .map { list -> list.size.toFloat() }
        if (grouped.size >= 2) grouped else listOf(4f, 7f, 5f, 9f, 8f, 11f)
    }

    val adminDisplayName = currentUser?.name?.trim()?.takeIf { it.isNotEmpty() } ?: "Admin"

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isCurrentlyDark) KbObsidianCanvas else MaterialTheme.colorScheme.background)
    ) {
        val isWideSpatial = maxWidth >= 600.dp

        if (isWideSpatial) {
            // ==================== TABLET / LANDSCAPE SPATIAL LAYOUT ====================
            Box(modifier = Modifier.fillMaxSize()) {
                // 1. Full-Bleed Interactive Society Master Plan Floor Canvas
                AdminSpatialMapBackdrop(
                    mapBitmap = mapState.mapBitmap,
                    plots = matchingPlots,
                    plotPositions = mapState.plotPositions,
                    amenities = mapState.amenities,
                    bills = billsState.allBills,
                    complaints = complaintsState.allComplaints,
                    selectedLayer = selectedMapLayer,
                    inspectedPlotId = inspectedPlotId,
                    inspectedAmenityId = inspectedAmenity?.id,
                    onSelectPlot = { plot ->
                        inspectedAmenity = null
                        inspectedPlotId = plot.id
                    },
                    onSelectAmenity = { amenity ->
                        inspectedPlotId = null
                        inspectedAmenity = amenity
                    }
                )

                // Ambient edge vignette for crisp glass readability
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    (if (isCurrentlyDark) KbObsidianCanvas else Color.Black).copy(alpha = 0.42f),
                                    Color.Transparent,
                                    (if (isCurrentlyDark) KbObsidianCanvas else Color.Black).copy(alpha = 0.50f)
                                )
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 2. Top Floating Glass Bar
                    AdminTopFloatingBar(
                        adminName = adminDisplayName,
                        searchQuery = searchQuery,
                        onSearchQueryChange = { searchQuery = it },
                        unreadNotificationsCount = unreadNotificationsCount,
                        preferences = preferences,
                        isCurrentlyDark = isCurrentlyDark,
                        onOpenNotifications = onOpenNotifications,
                        onToggleLanguage = appPreferencesViewModel::toggleLanguage,
                        onToggleTheme = { appPreferencesViewModel.toggleDarkMode(isCurrentlyDark) },
                        onOpenAppearanceDialog = { showAppearanceDialog = true },
                        onSelectLanguage = appPreferencesViewModel::setLanguage,
                        onSelectThemeMode = appPreferencesViewModel::setThemeMode,
                        onOpenSignOut = { showSignOutDialog = true }
                    )

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // 3. Left Collapsible Navigation Rail
                        AdminNavigationRail(
                            expanded = railExpanded,
                            onToggleExpand = { railExpanded = !railExpanded },
                            onSelectDestination = { dest ->
                                when (dest) {
                                    AdminRailDestination.OVERVIEW -> Unit
                                    AdminRailDestination.RESIDENTS -> onOpenResidents()
                                    AdminRailDestination.BILLS -> onOpenBills()
                                    AdminRailDestination.PAYMENTS -> onOpenPayments()
                                    AdminRailDestination.COMPLAINTS -> onOpenComplaints()
                                    AdminRailDestination.NOTICES -> onOpenAnnouncements()
                                    AdminRailDestination.MAP -> onOpenSocietyMap()
                                    AdminRailDestination.ACCOUNTS -> onOpenPaymentSettings()
                                }
                            }
                        )

                        // Center Map Controls + Bottom-Left Floating Charts
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            // Map Layer Filter Chips floating top-center of map viewport
                            AdminMapFilterChipRow(
                                selectedLayer = selectedMapLayer,
                                onSelectLayer = { selectedMapLayer = it },
                                modifier = Modifier.align(Alignment.TopStart)
                            )

                            // 4. Bottom-Left Floating Cards (Plot/Utility Mix + Collections Forecast)
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                PlotAndUtilityMixCard(
                                    occupiedPlots = occupiedPlots,
                                    forSalePlots = forSalePlots,
                                    vacantPlots = vacantPlots,
                                    bills = billsState.allBills,
                                    modifier = Modifier.weight(1f)
                                )
                                MonthlyCollectionsCard(
                                    entries = monthlyEntries,
                                    selectedIndex = selectedBarIndex,
                                    onSelectIndex = { selectedBarIndex = it },
                                    totalSettledPkr = paymentsState.approvedTotalPkr,
                                    modifier = Modifier.weight(1.15f)
                                )
                            }
                        }

                        // 5. Right Floating Inspector & Metrics Dock
                        Column(
                            modifier = Modifier
                                .widthIn(min = 300.dp, max = 360.dp)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AdminOverviewGridCard(
                                pendingBillsCount = unpaidOrPendingBills.size,
                                overdueBillsCount = overdueBillsCount,
                                sparkline = billSparkline,
                                activeResidents = activeResidents,
                                totalResidents = totalResidents,
                                settledTotalPkr = paymentsState.approvedTotalPkr,
                                pendingPaymentsCount = paymentsState.pendingCount,
                                occupancyPercent = occupancyPercent,
                                occupiedPlots = occupiedPlots,
                                totalPlots = totalPlots,
                                onOpenBills = onOpenBills,
                                onOpenResidents = onOpenResidents,
                                onOpenPayments = onOpenPayments,
                                onOpenMap = onOpenSocietyMap
                            )

                            ActiveStageProgressCard(
                                latestPayment = paymentsState.allPayments.firstOrNull { it.status == Payment.STATUS_PENDING }
                                    ?: paymentsState.allPayments.firstOrNull(),
                                latestComplaint = openComplaints.firstOrNull(),
                                onOpenPayments = onOpenPayments,
                                onOpenComplaints = onOpenComplaints
                            )

                            RecentAlertsCard(
                                pendingPaymentsCount = paymentsState.pendingCount,
                                openComplaintsCount = openComplaints.size,
                                anomalyCount = billsState.anomalyAlerts.size,
                                latestAnnouncement = announcementsState.announcements.firstOrNull()?.title,
                                onOpenPayments = onOpenPayments,
                                onOpenComplaints = onOpenComplaints,
                                onOpenBills = onOpenBills,
                                onOpenAnnouncements = onOpenAnnouncements
                            )

                            SelectedInspectorCard(
                                plot = inspectedPlot,
                                amenity = inspectedAmenity,
                                bills = billsState.allBills,
                                complaints = complaintsState.allComplaints,
                                onOpenBills = onOpenBills,
                                onOpenMap = onOpenSocietyMap,
                                onOpenResidents = onOpenResidents
                            )

                            AdminUtilityActionsCard(
                                isSeedingPlots = isSeedingPlots,
                                plotSeedStatus = plotSeedStatus,
                                onOpenPaymentSettings = onOpenPaymentSettings,
                                onOpenAnnouncements = onOpenAnnouncements,
                                onSeedPlots = onSeedPlots
                            )
                        }
                    }
                }
            }
        } else {
            // ==================== PORTRAIT PHONE RESPONSIVE LAYOUT ====================
            val scaffoldState = rememberBottomSheetScaffoldState(
                bottomSheetState = rememberStandardBottomSheetState(
                    initialValue = SheetValue.PartiallyExpanded,
                    skipHiddenState = true
                )
            )
            val sheetContainer = if (isCurrentlyDark) {
                Color(0xF20C1611)
            } else {
                MaterialTheme.colorScheme.surface.copy(alpha = 0.97f)
            }

            BottomSheetScaffold(
                scaffoldState = scaffoldState,
                sheetPeekHeight = 360.dp,
                sheetContainerColor = sheetContainer,
                sheetContentColor = MaterialTheme.colorScheme.onSurface,
                sheetShape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                sheetShadowElevation = 14.dp,
                containerColor = if (isCurrentlyDark) KbObsidianCanvas else MaterialTheme.colorScheme.background,
                sheetDragHandle = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(50))
                                .background(kbGlassBorderColor())
                        )
                    }
                },
                sheetContent = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp)
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Quick navigation pills so every admin screen is 1 tap away on phones
                        AdminPhoneQuickNavRow(
                            pendingPaymentsCount = paymentsState.pendingCount,
                            openComplaintsCount = openComplaints.size,
                            onOpenResidents = onOpenResidents,
                            onOpenBills = onOpenBills,
                            onOpenPayments = onOpenPayments,
                            onOpenComplaints = onOpenComplaints,
                            onOpenAnnouncements = onOpenAnnouncements,
                            onOpenPaymentSettings = onOpenPaymentSettings,
                            onOpenSocietyMap = onOpenSocietyMap
                        )

                        AdminOverviewGridCard(
                            pendingBillsCount = unpaidOrPendingBills.size,
                            overdueBillsCount = overdueBillsCount,
                            sparkline = billSparkline,
                            activeResidents = activeResidents,
                            totalResidents = totalResidents,
                            settledTotalPkr = paymentsState.approvedTotalPkr,
                            pendingPaymentsCount = paymentsState.pendingCount,
                            occupancyPercent = occupancyPercent,
                            occupiedPlots = occupiedPlots,
                            totalPlots = totalPlots,
                            onOpenBills = onOpenBills,
                            onOpenResidents = onOpenResidents,
                            onOpenPayments = onOpenPayments,
                            onOpenMap = onOpenSocietyMap
                        )

                        // Horizontally scrollable charts so zero labels clip on narrow screens
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            PlotAndUtilityMixCard(
                                occupiedPlots = occupiedPlots,
                                forSalePlots = forSalePlots,
                                vacantPlots = vacantPlots,
                                bills = billsState.allBills,
                                modifier = Modifier.width(292.dp)
                            )
                            MonthlyCollectionsCard(
                                entries = monthlyEntries,
                                selectedIndex = selectedBarIndex,
                                onSelectIndex = { selectedBarIndex = it },
                                totalSettledPkr = paymentsState.approvedTotalPkr,
                                modifier = Modifier.width(310.dp)
                            )
                        }

                        ActiveStageProgressCard(
                            latestPayment = paymentsState.allPayments.firstOrNull { it.status == Payment.STATUS_PENDING }
                                ?: paymentsState.allPayments.firstOrNull(),
                            latestComplaint = openComplaints.firstOrNull(),
                            onOpenPayments = onOpenPayments,
                            onOpenComplaints = onOpenComplaints
                        )

                        SelectedInspectorCard(
                            plot = inspectedPlot,
                            amenity = inspectedAmenity,
                            bills = billsState.allBills,
                            complaints = complaintsState.allComplaints,
                            onOpenBills = onOpenBills,
                            onOpenMap = onOpenSocietyMap,
                            onOpenResidents = onOpenResidents
                        )

                        RecentAlertsCard(
                            pendingPaymentsCount = paymentsState.pendingCount,
                            openComplaintsCount = openComplaints.size,
                            anomalyCount = billsState.anomalyAlerts.size,
                            latestAnnouncement = announcementsState.announcements.firstOrNull()?.title,
                            onOpenPayments = onOpenPayments,
                            onOpenComplaints = onOpenComplaints,
                            onOpenBills = onOpenBills,
                            onOpenAnnouncements = onOpenAnnouncements
                        )

                        AdminUtilityActionsCard(
                            isSeedingPlots = isSeedingPlots,
                            plotSeedStatus = plotSeedStatus,
                            onOpenPaymentSettings = onOpenPaymentSettings,
                            onOpenAnnouncements = onOpenAnnouncements,
                            onSeedPlots = onSeedPlots
                        )
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 320.dp.coerceAtMost(innerPadding.calculateBottomPadding() + 320.dp))
                ) {
                    AdminSpatialMapBackdrop(
                        mapBitmap = mapState.mapBitmap,
                        plots = matchingPlots,
                        plotPositions = mapState.plotPositions,
                        amenities = mapState.amenities,
                        bills = billsState.allBills,
                        complaints = complaintsState.allComplaints,
                        selectedLayer = selectedMapLayer,
                        inspectedPlotId = inspectedPlotId,
                        inspectedAmenityId = inspectedAmenity?.id,
                        onSelectPlot = { plot ->
                            inspectedAmenity = null
                            inspectedPlotId = plot.id
                        },
                        onSelectAmenity = { amenity ->
                            inspectedPlotId = null
                            inspectedAmenity = amenity
                        }
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AdminTopFloatingBar(
                            adminName = adminDisplayName,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            unreadNotificationsCount = unreadNotificationsCount,
                            preferences = preferences,
                            isCurrentlyDark = isCurrentlyDark,
                            onOpenNotifications = onOpenNotifications,
                            onToggleLanguage = appPreferencesViewModel::toggleLanguage,
                            onToggleTheme = { appPreferencesViewModel.toggleDarkMode(isCurrentlyDark) },
                            onOpenAppearanceDialog = { showAppearanceDialog = true },
                            onSelectLanguage = appPreferencesViewModel::setLanguage,
                            onSelectThemeMode = appPreferencesViewModel::setThemeMode,
                            onOpenSignOut = { showSignOutDialog = true }
                        )

                        AdminMapFilterChipRow(
                            selectedLayer = selectedMapLayer,
                            onSelectLayer = { selectedMapLayer = it }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminSpatialMapBackdrop(
    mapBitmap: android.graphics.Bitmap?,
    plots: List<Plot>,
    plotPositions: Map<String, com.kbgardens.ui.map.NormalizedPoint>,
    amenities: List<AmenityMarker>,
    bills: List<Bill>,
    complaints: List<Complaint>,
    selectedLayer: AdminMapLayer,
    inspectedPlotId: String?,
    inspectedAmenityId: String?,
    onSelectPlot: (Plot) -> Unit,
    onSelectAmenity: (AmenityMarker) -> Unit
) {
    val camera = rememberKbMapCameraState(
        initialScale = 1.15f,
        minScale = 1f,
        maxScale = 4.2f,
        freePanAtBaseScale = true
    )
    var viewportW by remember { mutableFloatStateOf(1080f) }
    var viewportH by remember { mutableFloatStateOf(1080f) }

    val unpaidPlotIds = remember(bills) {
        bills.filter { it.status != Bill.STATUS_PAID }.mapNotNull { it.plotId }.toSet()
    }
    val openComplaintPlotIds = remember(complaints) {
        complaints.filter { it.status != Complaint.STATUS_RESOLVED }.mapNotNull { it.plotId }.toSet()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KbObsidianCanvas)
            .onSizeChanged { sz ->
                viewportW = sz.width.toFloat()
                viewportH = sz.height.toFloat()
            }
            .kbSmoothMapGestures(camera = camera, doubleTapScale = 2.35f),
        contentAlignment = Alignment.Center
    ) {
        if (mapBitmap != null) {
            val aspectRatio = remember(mapBitmap) {
                mapBitmap.width.toFloat() / mapBitmap.height.coerceAtLeast(1).toFloat()
            }
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspectRatio)
                    .graphicsLayer {
                        scaleX = camera.scale.value
                        scaleY = camera.scale.value
                        translationX = camera.offsetX.value
                        translationY = camera.offsetY.value
                        transformOrigin = TransformOrigin.Center
                    }
            ) {
                val density = LocalDensity.current
                val widthPx = with(density) { maxWidth.toPx() }
                val heightPx = with(density) { maxHeight.toPx() }

                LaunchedEffect(viewportW, viewportH, widthPx, heightPx) {
                    camera.updateViewport(viewportW, viewportH, widthPx, heightPx)
                }

                Image(
                    bitmap = mapBitmap.asImageBitmap(),
                    contentDescription = kbString(R.string.society_master_plan_title),
                    contentScale = ContentScale.FillBounds,
                    alpha = 0.96f,
                    modifier = Modifier.fillMaxSize()
                )

                // Plot Pins
                plots.forEach { plot ->
                    val pos = plotPositions[plot.id] ?: return@forEach
                    val xPx = (pos.x * widthPx).roundToInt()
                    val yPx = (pos.y * heightPx).roundToInt()
                    val isSelected = plot.id == inspectedPlotId
                    val hasUnpaid = plot.id in unpaidPlotIds
                    val hasComplaint = plot.id in openComplaintPlotIds
                    val isForSale = SocietyMapViewModel.isPlotForSale(plot)

                    val showPin = when (selectedLayer) {
                        AdminMapLayer.OCCUPANCY -> true
                        AdminMapLayer.BILLS -> hasUnpaid || isSelected
                        AdminMapLayer.COMPLAINTS -> hasComplaint || isSelected
                        AdminMapLayer.FOR_SALE -> isForSale || isSelected
                    }
                    if (!showPin) return@forEach

                    val pinColor = when {
                        selectedLayer == AdminMapLayer.BILLS && hasUnpaid -> Color(0xFFF59E0B)
                        selectedLayer == AdminMapLayer.COMPLAINTS && hasComplaint -> Color(0xFFFF6B6B)
                        isForSale -> KbGoldBright
                        plot.status == Plot.STATUS_OCCUPIED -> KbEmeraldGlow
                        else -> Color(0xFF64748B)
                    }

                    val pinSizePx = with(density) { (if (isSelected) 28.dp else 20.dp).toPx() }
                    Surface(
                        onClick = { onSelectPlot(plot) },
                        shape = CircleShape,
                        color = pinColor,
                        border = BorderStroke(
                            width = if (isSelected) 2.5.dp else 1.2.dp,
                            color = if (isSelected) Color.White else KbObsidianCanvas
                        ),
                        shadowElevation = if (isSelected) 8.dp else 2.dp,
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    x = xPx - (pinSizePx / 2f).roundToInt(),
                                    y = yPx - (pinSizePx / 2f).roundToInt()
                                )
                            }
                            .size(if (isSelected) 28.dp else 20.dp)
                            .graphicsLayer {
                                val inv = (1f / sqrt(camera.scale.value)).coerceIn(0.50f, 1f)
                                scaleX = inv
                                scaleY = inv
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = plot.plotNumber.orEmpty(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = KbObsidianCanvas,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Amenity Pins
                amenities.forEach { amenity ->
                    val xPx = (amenity.x * widthPx).roundToInt()
                    val yPx = (amenity.y * heightPx).roundToInt()
                    val isSelected = amenity.id == inspectedAmenityId
                    val pinSizePx = with(density) { (if (isSelected) 30.dp else 24.dp).toPx() }
                    Surface(
                        onClick = { onSelectAmenity(amenity) },
                        shape = CircleShape,
                        color = if (isSelected) KbGoldBright else KbDeepGreen,
                        border = BorderStroke(1.5.dp, KbGoldBright),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    x = xPx - (pinSizePx / 2f).roundToInt(),
                                    y = yPx - (pinSizePx / 2f).roundToInt()
                                )
                            }
                            .size(if (isSelected) 30.dp else 24.dp)
                            .graphicsLayer {
                                val inv = (1f / sqrt(camera.scale.value)).coerceIn(0.50f, 1f)
                                scaleX = inv
                                scaleY = inv
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.LocationOn,
                                contentDescription = amenity.title,
                                tint = if (isSelected) KbObsidianCanvas else Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        } else {
            KbSpatialBackground {
                Box(modifier = Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun AdminTopFloatingBar(
    adminName: String,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    unreadNotificationsCount: Int,
    preferences: AppPreferencesState,
    isCurrentlyDark: Boolean,
    onOpenNotifications: () -> Unit,
    onToggleLanguage: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenAppearanceDialog: () -> Unit,
    onSelectLanguage: (com.kbgardens.ui.settings.AppLanguage) -> Unit,
    onSelectThemeMode: (com.kbgardens.ui.settings.AppThemeMode) -> Unit,
    onOpenSignOut: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val primaryAccent = if (isDark) KbEmeraldGlow else KbDeepGreen

    KbSpatialGlassCard(
        cornerRadius = 22.dp,
        alpha = 0.90f,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        color = primaryAccent.copy(alpha = 0.16f),
                        border = BorderStroke(1.2.dp, KbGoldBright.copy(alpha = 0.7f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_kb_gardens_logo),
                                contentDescription = kbString(R.string.logo_content_description),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "KB Gardens",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.ExtraBold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "ADMIN DASHBOARD · ${adminName.uppercase(Locale.ROOT)}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            ),
                            color = KbGoldBright,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    NotificationBellTopAction(
                        unreadCount = unreadNotificationsCount,
                        iconTint = MaterialTheme.colorScheme.onSurface,
                        onClick = onOpenNotifications
                    )
                    LanguageAndThemeTopActions(
                        preferences = preferences,
                        isCurrentlyDark = isCurrentlyDark,
                        onToggleLanguage = onToggleLanguage,
                        onToggleTheme = onToggleTheme,
                        onOpenSettingsDialog = onOpenAppearanceDialog,
                        onSelectLanguage = onSelectLanguage,
                        onSelectThemeMode = onSelectThemeMode,
                        onLightSurface = !isCurrentlyDark
                    )
                    IconButton(
                        onClick = onOpenSignOut,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = kbString(R.string.cd_sign_out),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Rounded pill search bar (no label truncation)
            Surface(
                shape = RoundedCornerShape(50),
                color = kbGlassElevatedColor(),
                border = BorderStroke(1.dp, kbGlassBorderColor()),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = primaryAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search plots (St#1), residents, or bills...",
                                style = MaterialTheme.typography.bodySmall,
                                color = kbMutedLabelColor(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(primaryAccent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear search",
                            tint = kbMutedLabelColor(),
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { onSearchQueryChange("") }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminMapFilterChipRow(
    selectedLayer: AdminMapLayer,
    onSelectLayer: (AdminMapLayer) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val accent = if (isDark) KbEmeraldGlow else KbDeepGreen

    LazyRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 2.dp)
    ) {
        items(AdminMapLayer.entries) { layer ->
            val selected = layer == selectedLayer
            Surface(
                onClick = { onSelectLayer(layer) },
                shape = RoundedCornerShape(50),
                color = if (selected) accent else kbGlassContainerColor(0.90f),
                border = BorderStroke(
                    1.dp,
                    if (selected) accent else kbGlassBorderColor()
                ),
                shadowElevation = 4.dp
            ) {
                Text(
                    text = layer.label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (selected) {
                        if (isDark) KbObsidianCanvas else Color.White
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun AdminNavigationRail(
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onSelectDestination: (AdminRailDestination) -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val activeBg = if (isDark) KbEmeraldGlow.copy(alpha = 0.22f) else KbDeepGreen.copy(alpha = 0.14f)
    val activeFg = if (isDark) KbEmeraldGlow else KbDeepGreen

    KbSpatialGlassCard(
        cornerRadius = 22.dp,
        alpha = 0.90f,
        modifier = Modifier
            .fillMaxHeight()
            .width(if (expanded) 168.dp else 64.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = if (expanded) Alignment.Start else Alignment.CenterHorizontally
        ) {
            IconButton(
                onClick = onToggleExpand,
                modifier = Modifier.align(if (expanded) Alignment.End else Alignment.CenterHorizontally)
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Default.ChevronLeft else Icons.Default.ChevronRight,
                    contentDescription = if (expanded) "Collapse rail" else "Expand rail",
                    tint = kbMutedLabelColor()
                )
            }

            AdminRailDestination.entries.forEach { dest ->
                val isOverview = dest == AdminRailDestination.OVERVIEW
                Surface(
                    onClick = { onSelectDestination(dest) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (isOverview) activeBg else Color.Transparent,
                    border = if (isOverview) BorderStroke(1.dp, activeFg.copy(alpha = 0.45f)) else null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center
                    ) {
                        Icon(
                            imageVector = dest.icon,
                            contentDescription = dest.label,
                            tint = if (isOverview) activeFg else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        if (expanded) {
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = dest.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isOverview) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (isOverview) activeFg else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminPhoneQuickNavRow(
    pendingPaymentsCount: Int,
    openComplaintsCount: Int,
    onOpenResidents: () -> Unit,
    onOpenBills: () -> Unit,
    onOpenPayments: () -> Unit,
    onOpenComplaints: () -> Unit,
    onOpenAnnouncements: () -> Unit,
    onOpenPaymentSettings: () -> Unit,
    onOpenSocietyMap: () -> Unit
) {
    val actions = listOf(
        Triple("Residents", Icons.Default.People, onOpenResidents),
        Triple("Utility Bills", Icons.AutoMirrored.Filled.ReceiptLong, onOpenBills),
        Triple(
            if (pendingPaymentsCount > 0) "Payments ($pendingPaymentsCount)" else "Payments",
            Icons.Default.Payments,
            onOpenPayments
        ),
        Triple(
            if (openComplaintsCount > 0) "Complaints ($openComplaintsCount)" else "Complaints",
            Icons.Default.ReportProblem,
            onOpenComplaints
        ),
        Triple("Notices", Icons.Default.Campaign, onOpenAnnouncements),
        Triple("Accounts", Icons.Default.AccountBalance, onOpenPaymentSettings),
        Triple("Full Map", Icons.Default.Map, onOpenSocietyMap)
    )

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(actions) { (label, icon, onClick) ->
            Surface(
                onClick = onClick,
                shape = RoundedCornerShape(16.dp),
                color = kbGlassElevatedColor(),
                border = BorderStroke(1.dp, kbGlassBorderColor())
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (LocalIsDarkTheme.current) KbEmeraldGlow else KbDeepGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminOverviewGridCard(
    pendingBillsCount: Int,
    overdueBillsCount: Int,
    sparkline: List<Float>,
    activeResidents: Int,
    totalResidents: Int,
    settledTotalPkr: Double,
    pendingPaymentsCount: Int,
    occupancyPercent: Int,
    occupiedPlots: Int,
    totalPlots: Int,
    onOpenBills: () -> Unit,
    onOpenResidents: () -> Unit,
    onOpenPayments: () -> Unit,
    onOpenMap: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val emerald = if (isDark) KbEmeraldGlow else KbDeepGreen
    val amber = Color(0xFFF59E0B)

    KbSpatialGlassCard(cornerRadius = 22.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Society Overview",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = emerald.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, emerald.copy(alpha = 0.45f))
            ) {
                Text(
                    text = "LIVE",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = emerald,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Row 1: Bills + Residents
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                onClick = onOpenBills,
                shape = RoundedCornerShape(16.dp),
                color = kbGlassElevatedColor(),
                border = BorderStroke(1.dp, kbGlassBorderColor()),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = Modifier.padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Open Bills",
                        style = MaterialTheme.typography.labelSmall,
                        color = kbMutedLabelColor(),
                        maxLines = 1
                    )
                    Text(
                        text = pendingBillsCount.toString(),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    KbSparklineChart(
                        values = sparkline,
                        lineColor = if (overdueBillsCount > 0) amber else emerald,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp)
                    )
                    Text(
                        text = if (overdueBillsCount > 0) "$overdueBillsCount overdue" else "All on schedule",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (overdueBillsCount > 0) amber else emerald,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                onClick = onOpenResidents,
                shape = RoundedCornerShape(16.dp),
                color = kbGlassElevatedColor(),
                border = BorderStroke(1.dp, kbGlassBorderColor()),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = Modifier.padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Residents",
                        style = MaterialTheme.typography.labelSmall,
                        color = kbMutedLabelColor(),
                        maxLines = 1
                    )
                    Text(
                        text = "$activeResidents/$totalResidents",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    KbTickBarIndicator(
                        filledFraction = if (totalResidents > 0) activeResidents.toFloat() / totalResidents else 0.5f,
                        activeColor = emerald,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp)
                    )
                    Text(
                        text = "Active accounts",
                        style = MaterialTheme.typography.labelSmall,
                        color = kbMutedLabelColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Row 2: Collections + Occupancy Gauge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                onClick = onOpenPayments,
                shape = RoundedCornerShape(16.dp),
                color = kbGlassElevatedColor(),
                border = BorderStroke(1.dp, kbGlassBorderColor()),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = Modifier.padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Collected",
                        style = MaterialTheme.typography.labelSmall,
                        color = kbMutedLabelColor(),
                        maxLines = 1
                    )
                    Text(
                        text = formatCompactPkr(settledTotalPkr),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = KbGoldBright,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (pendingPaymentsCount > 0) amber.copy(alpha = 0.2f) else emerald.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = if (pendingPaymentsCount > 0) "$pendingPaymentsCount pending" else "Queue clear",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (pendingPaymentsCount > 0) amber else emerald,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Surface(
                onClick = onOpenMap,
                shape = RoundedCornerShape(16.dp),
                color = kbGlassElevatedColor(),
                border = BorderStroke(1.dp, kbGlassBorderColor()),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    KbSemiCircularArcGauge(
                        segments = listOf(
                            KbGaugeSegment("Occupied", occupiedPlots.toFloat(), emerald)
                        ),
                        centerValue = "$occupancyPercent%",
                        centerSubtitle = "$occupiedPlots/$totalPlots plots",
                        strokeWidth = 8.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun PlotAndUtilityMixCard(
    occupiedPlots: Int,
    forSalePlots: Int,
    vacantPlots: Int,
    bills: List<Bill>,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val emerald = if (isDark) KbEmeraldGlow else KbDeepGreen
    val leaf = KbLeafGreen
    val gold = KbGoldBright
    val slate = Color(0xFF64748B)

    val hasBills = bills.isNotEmpty()
    val segments = remember(hasBills, bills, occupiedPlots, forSalePlots, vacantPlots) {
        if (hasBills) {
            val water = bills.count { it.utilityType == Bill.TYPE_WATER }.toFloat()
            val elec = bills.count { it.utilityType == Bill.TYPE_ELECTRICITY }.toFloat()
            val gas = bills.count { it.utilityType == Bill.TYPE_GAS }.toFloat()
            val maint = bills.count { it.utilityType == Bill.TYPE_MAINTENANCE }.toFloat()
            listOf(
                KbGaugeSegment("Maintenance", maint, emerald),
                KbGaugeSegment("Water", water, leaf),
                KbGaugeSegment("Electricity", elec, gold),
                KbGaugeSegment("Gas", gas, Color(0xFFEF6C00))
            )
        } else {
            listOf(
                KbGaugeSegment("Occupied", occupiedPlots.toFloat(), emerald),
                KbGaugeSegment("For Sale", forSalePlots.toFloat(), gold),
                KbGaugeSegment("Vacant", vacantPlots.toFloat(), slate)
            )
        }
    }
    val totalCount = segments.sumOf { it.value.toInt() }

    KbSpatialGlassCard(cornerRadius = 22.dp, modifier = modifier) {
        Text(
            text = if (hasBills) "Utility Billing Mix" else "Plot Status Mix",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        KbSemiCircularArcGauge(
            segments = segments,
            centerValue = totalCount.toString(),
            centerSubtitle = if (hasBills) "Total Bills" else "Master Plan Plots",
            strokeWidth = 10.dp,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            segments.forEach { seg ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(seg.color)
                        )
                        Text(
                            text = seg.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = seg.value.toInt().toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = kbMutedLabelColor()
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthlyCollectionsCard(
    entries: List<KbBarEntry>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    totalSettledPkr: Double,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val accent = if (isDark) KbEmeraldGlow else KbDeepGreen

    KbSpatialGlassCard(cornerRadius = 22.dp, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Collections Trend",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = "Total settled: ${BillFormatters.formatPkr(totalSettledPkr)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = kbMutedLabelColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        KbMonthlyBarChart(
            entries = entries,
            selectedIndex = selectedIndex,
            onSelectIndex = onSelectIndex,
            accentColor = accent
        )
    }
}

@Composable
private fun ActiveStageProgressCard(
    latestPayment: Payment?,
    latestComplaint: Complaint?,
    onOpenPayments: () -> Unit,
    onOpenComplaints: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val emerald = if (isDark) KbEmeraldGlow else KbDeepGreen
    val amber = Color(0xFFF59E0B)

    KbSpatialGlassCard(cornerRadius = 22.dp) {
        if (latestPayment != null) {
            val stageIdx = when (latestPayment.status) {
                Payment.STATUS_APPROVED, Payment.STATUS_PAID -> 2
                Payment.STATUS_PENDING -> 1
                else -> 0
            }
            val stageColor = when (stageIdx) {
                2 -> emerald
                1 -> amber
                else -> MaterialTheme.colorScheme.error
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Latest Payment Verification",
                        style = MaterialTheme.typography.labelSmall,
                        color = kbMutedLabelColor()
                    )
                    Text(
                        text = "${PaymentFormatters.formatPlotDisplay(latestPayment)} · ${BillFormatters.formatPkr(latestPayment.amountPkr)}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    onClick = onOpenPayments,
                    shape = RoundedCornerShape(50),
                    color = stageColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = "Review",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = stageColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            KbSegmentedStatusPills(
                stages = listOf("Submitted", "Pending", "Verified"),
                activeStageIndex = stageIdx,
                activeColor = stageColor
            )
        } else if (latestComplaint != null) {
            val stageIdx = when (latestComplaint.status) {
                Complaint.STATUS_RESOLVED -> 2
                Complaint.STATUS_IN_PROGRESS -> 1
                else -> 0
            }
            val stageColor = if (stageIdx == 2) emerald else amber
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Active Complaint Triage",
                        style = MaterialTheme.typography.labelSmall,
                        color = kbMutedLabelColor()
                    )
                    Text(
                        text = "${latestComplaint.street ?: ""} Plot ${latestComplaint.plotNumber ?: ""} · ${latestComplaint.title ?: latestComplaint.category ?: "Ticket"}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    onClick = onOpenComplaints,
                    shape = RoundedCornerShape(50),
                    color = stageColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = "Triage",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = stageColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            KbSegmentedStatusPills(
                stages = listOf("Open", "In Progress", "Resolved"),
                activeStageIndex = stageIdx,
                activeColor = stageColor
            )
        } else {
            Text(
                text = "Operations Pipeline",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "No pending payment verifications or unresolved complaints.",
                style = MaterialTheme.typography.bodySmall,
                color = kbMutedLabelColor()
            )
        }
    }
}

@Composable
private fun RecentAlertsCard(
    pendingPaymentsCount: Int,
    openComplaintsCount: Int,
    anomalyCount: Int,
    latestAnnouncement: String?,
    onOpenPayments: () -> Unit,
    onOpenComplaints: () -> Unit,
    onOpenBills: () -> Unit,
    onOpenAnnouncements: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val emerald = if (isDark) KbEmeraldGlow else KbDeepGreen
    val amber = Color(0xFFF59E0B)
    val crimson = Color(0xFFFF6B6B)

    KbSpatialGlassCard(cornerRadius = 22.dp) {
        Text(
            text = "Alerts & Activity",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AlertRowItem(
                initials = "PY",
                title = "Payment Verification",
                subtitle = if (pendingPaymentsCount > 0) "$pendingPaymentsCount receipts waiting approval" else "All submissions reviewed",
                accent = if (pendingPaymentsCount > 0) amber else emerald,
                onClick = onOpenPayments
            )
            AlertRowItem(
                initials = "CM",
                title = "Resident Complaints",
                subtitle = if (openComplaintsCount > 0) "$openComplaintsCount open maintenance tickets" else "No open complaints",
                accent = if (openComplaintsCount > 0) crimson else emerald,
                onClick = onOpenComplaints
            )
            AlertRowItem(
                initials = "AN",
                title = "Bill Anomaly Detector",
                subtitle = if (anomalyCount > 0) "$anomalyCount bills exceed 3-mo average by >40%" else "No billing anomalies detected",
                accent = if (anomalyCount > 0) amber else emerald,
                onClick = onOpenBills
            )
            AlertRowItem(
                initials = "NT",
                title = "Society Notices",
                subtitle = latestAnnouncement ?: "Publish announcements & push alerts",
                accent = KbGoldBright,
                onClick = onOpenAnnouncements
            )
        }
    }
}

@Composable
private fun AlertRowItem(
    initials: String,
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = kbGlassElevatedColor(),
        border = BorderStroke(1.dp, kbGlassBorderColor())
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = accent.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = initials,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = accent
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = kbMutedLabelColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SelectedInspectorCard(
    plot: Plot?,
    amenity: AmenityMarker?,
    bills: List<Bill>,
    complaints: List<Complaint>,
    onOpenBills: () -> Unit,
    onOpenMap: () -> Unit,
    onOpenResidents: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val emerald = if (isDark) KbEmeraldGlow else KbDeepGreen

    KbSpatialGlassCard(cornerRadius = 22.dp) {
        if (amenity != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Selected Amenity",
                        style = MaterialTheme.typography.labelSmall,
                        color = kbMutedLabelColor()
                    )
                    Text(
                        text = amenity.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = KbGoldBright.copy(alpha = 0.2f),
                    border = BorderStroke(1.dp, KbGoldBright.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = amenity.type.uppercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = KbGoldBright,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = amenity.description,
                style = MaterialTheme.typography.bodySmall,
                color = kbMutedLabelColor(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (amenity.timings.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Hours: ${amenity.timings}",
                    style = MaterialTheme.typography.labelSmall,
                    color = emerald
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onOpenMap,
                colors = ButtonDefaults.buttonColors(
                    containerColor = emerald,
                    contentColor = if (isDark) KbObsidianCanvas else Color.White
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Open Society Map")
            }
        } else if (plot != null) {
            val isForSale = SocietyMapViewModel.isPlotForSale(plot)
            val statusColor = when {
                isForSale -> KbGoldBright
                plot.status == Plot.STATUS_OCCUPIED -> emerald
                else -> kbMutedLabelColor()
            }
            val plotUnpaidCount = bills.count { it.plotId == plot.id && it.status != Bill.STATUS_PAID }
            val plotOpenComplaints = complaints.count {
                it.plotId == plot.id && it.status != Complaint.STATUS_RESOLVED
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Plot Inspector",
                        style = MaterialTheme.typography.labelSmall,
                        color = kbMutedLabelColor()
                    )
                    Text(
                        text = "${plot.street ?: ""} · Plot ${plot.plotNumber ?: ""}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = statusColor.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = if (isForSale) "FOR SALE" else plot.status.orEmpty(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = buildString {
                    append("${plot.dimensions ?: "25x50 ft"} · ${plot.areaMarla} Marla")
                    if (!plot.residentName.isNullOrBlank()) {
                        append(" · ${plot.residentName}")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = kbMutedLabelColor(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = kbGlassElevatedColor(),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Text("Open Bills", style = MaterialTheme.typography.labelSmall, color = kbMutedLabelColor())
                        Text(
                            plotUnpaidCount.toString(),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = kbGlassElevatedColor(),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Text("Tickets", style = MaterialTheme.typography.labelSmall, color = kbMutedLabelColor())
                        Text(
                            plotOpenComplaints.toString(),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenMap,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = emerald,
                        contentColor = if (isDark) KbObsidianCanvas else Color.White
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Open Map", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = if (plotUnpaidCount > 0) onOpenBills else onOpenResidents,
                    border = BorderStroke(1.dp, kbGlassBorderColor()),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (plotUnpaidCount > 0) "View Bills" else "Residents",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            Text(
                text = "Tap any plot or amenity pin on the map to inspect details.",
                style = MaterialTheme.typography.bodySmall,
                color = kbMutedLabelColor()
            )
        }
    }
}

@Composable
private fun AdminUtilityActionsCard(
    isSeedingPlots: Boolean,
    plotSeedStatus: String?,
    onOpenPaymentSettings: () -> Unit,
    onOpenAnnouncements: () -> Unit,
    onSeedPlots: () -> Unit
) {
    KbSpatialGlassCard(cornerRadius = 22.dp) {
        Text(
            text = "Administration Controls",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = plotSeedStatus
                ?: "Manage society payment accounts, notices, or verify St#1–St#11 master plots.",
            style = MaterialTheme.typography.bodySmall,
            color = kbMutedLabelColor()
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onOpenPaymentSettings,
                border = BorderStroke(1.dp, kbGlassBorderColor()),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.AccountBalance, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Accounts", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = onOpenAnnouncements,
                border = BorderStroke(1.dp, kbGlassBorderColor()),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Campaign, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Notices", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        KbInlineLoadingButton(
            text = "Verify / Seed Plots",
            loadingText = "Verifying Plots...",
            isLoading = isSeedingPlots,
            onClick = onSeedPlots,
            enabled = !isSeedingPlots,
            outlined = true
        )
    }
}

private fun buildMonthlyCollectionBars(
    payments: List<Payment>,
    bills: List<Bill>
): List<KbBarEntry> {
    val monthFmt = SimpleDateFormat("yyyy-MM", Locale.US)
    val labelFmt = SimpleDateFormat("MMM", Locale.US)

    val cal = Calendar.getInstance()
    val keysAndLabels = (5 downTo 0).map { offset ->
        val c = (cal.clone() as Calendar).apply { add(Calendar.MONTH, -offset) }
        monthFmt.format(c.time) to labelFmt.format(c.time)
    }

    val settledByMonth = payments
        .filter { PaymentFormatters.isSettled(it) }
        .groupBy { payment ->
            payment.billingMonth?.takeIf { it.matches(Regex("\\d{4}-\\d{2}")) }
                ?: monthFmt.format(
                    java.util.Date(
                        when {
                            payment.reviewedAt > 0L -> payment.reviewedAt
                            payment.submittedAt > 0L -> payment.submittedAt
                            else -> System.currentTimeMillis()
                        }
                    )
                )
        }
        .mapValues { (_, list) -> list.sumOf { it.amountPkr } }

    val billedByMonth = bills
        .groupBy { it.billingMonth.orEmpty() }
        .mapValues { (_, list) -> list.sumOf { it.amountPkr } }

    return keysAndLabels.map { (key, shortLabel) ->
        val amount = settledByMonth[key] ?: billedByMonth[key] ?: 0.0
        KbBarEntry(
            label = shortLabel,
            amount = amount,
            formattedTooltip = formatCompactPkr(amount)
        )
    }
}

private fun formatCompactPkr(amount: Double): String {
    return when {
        amount >= 1_000_000.0 -> String.format(Locale.US, "Rs. %.1fM", amount / 1_000_000.0)
        amount >= 1_000.0 -> String.format(Locale.US, "Rs. %.1fk", amount / 1_000.0)
        else -> String.format(Locale.US, "Rs. %.0f", amount)
    }
}
