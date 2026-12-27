package com.kbgardens.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kbgardens.R
import com.kbgardens.data.model.Complaint
import com.kbgardens.data.model.Plot
import com.kbgardens.data.model.User
import com.kbgardens.ui.announcements.AnnouncementsViewModel
import com.kbgardens.ui.bills.BillFormatters
import com.kbgardens.ui.bills.ResidentBillsViewModel
import com.kbgardens.ui.complaints.ResidentComplaintsViewModel
import com.kbgardens.ui.map.AmenityMarker
import com.kbgardens.ui.map.NormalizedPoint
import com.kbgardens.ui.map.SocietyMapViewModel
import com.kbgardens.ui.settings.AppPreferencesState
import com.kbgardens.ui.settings.AppPreferencesViewModel
import com.kbgardens.ui.settings.LocalIsDarkTheme
import com.kbgardens.ui.settings.kbString
import com.kbgardens.ui.theme.KbCream
import com.kbgardens.ui.theme.KbDeepGreen
import com.kbgardens.ui.theme.KbDeepGreenDark
import com.kbgardens.ui.theme.KbGold
import com.kbgardens.ui.theme.KbLeafGreen
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt

private enum class ResidentMapFilter(val label: String) {
    MY_AND_SOCIETY("My Plot & Society"),
    AMENITIES("Amenities"),
    FOR_SALE("For Sale")
}

/**
 * Distinct Resident Home Portal for KB Gardens:
 * - Preserves the live, smooth interactive Society Master Plan map right on the dashboard
 * - Scrolls completely all the way up inside a single unified scroll container (no stuck bottom sheet)
 * - Uses a distinct resident-focused layout (Welcome Banner, Shortcut Carousel, Wallet Dues Card,
 *   AI Assistant bar, Complaint Tracker, Upcoming Bills, and Announcements) rather than the
 *   Admin telemetry control room.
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
    onSignOut: () -> Unit,
    mapViewModel: SocietyMapViewModel = viewModel()
) {
    val billsUiState by residentBillsViewModel.uiState.collectAsStateWithLifecycle()
    val complaintsUiState by residentComplaintsViewModel.uiState.collectAsStateWithLifecycle()
    val announcementsUiState by announcementsViewModel.uiState.collectAsStateWithLifecycle()
    val mapState by mapViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(currentUser?.uid, currentUser?.role, currentUser?.plotId) {
        mapViewModel.observePlotsForUser(currentUser)
    }

    val openComplaints = remember(complaintsUiState.allComplaints) {
        complaintsUiState.allComplaints.filter { it.status != Complaint.STATUS_RESOLVED }
    }
    val openComplaintsCount = openComplaints.size
    val summary = billsUiState.summary
    val (warnContainer, onWarnContainer, _) = warningColors()
    val isCurrentlyDark = LocalIsDarkTheme.current

    var showAppearanceDialog by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }
    var quickFabExpanded by remember { mutableStateOf(false) }
    var mapFilter by remember { mutableStateOf(ResidentMapFilter.MY_AND_SOCIETY) }
    var selectedPinPlot by remember { mutableStateOf<Plot?>(null) }
    var selectedPinAmenity by remember { mutableStateOf<AmenityMarker?>(null) }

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

    val residentPlotId = currentUser?.plotId?.trim()?.takeIf { it.isNotEmpty() }
    val totalBillsCount = billsUiState.allBills.size
    val paidBillsCount = billsUiState.paidBills.size
    val paidProgress = if (totalBillsCount > 0) {
        (paidBillsCount.toFloat() / totalBillsCount.toFloat()).coerceIn(0f, 1f)
    } else {
        1f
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
                colors = kbTopBarColors()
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
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWide = maxWidth >= 600.dp

            if (isWide) {
                // Tablet / Landscape split: Left live interactive map, Right full-scroll Resident portal
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ResidentInteractiveMapStage(
                        mapBitmap = mapState.mapBitmap,
                        plots = mapState.plots,
                        plotPositions = mapState.plotPositions,
                        amenities = mapState.amenities,
                        residentPlotId = residentPlotId,
                        selectedFilter = mapFilter,
                        onSelectFilter = { mapFilter = it },
                        selectedPinPlot = selectedPinPlot,
                        selectedPinAmenity = selectedPinAmenity,
                        onSelectPlot = { plot ->
                            selectedPinAmenity = null
                            selectedPinPlot = plot
                        },
                        onSelectAmenity = { amenity ->
                            selectedPinPlot = null
                            selectedPinAmenity = amenity
                        },
                        onClearSelection = {
                            selectedPinPlot = null
                            selectedPinAmenity = null
                        },
                        onOpenFullMap = onOpenSocietyMap,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(24.dp))
                    )

                    PullToRefreshBox(
                        isRefreshing = billsUiState.isRefreshing || complaintsUiState.isRefreshing,
                        onRefresh = {
                            residentBillsViewModel.refresh()
                            residentComplaintsViewModel.refresh()
                            announcementsViewModel.refresh()
                        },
                        modifier = Modifier
                            .weight(1.1f)
                            .fillMaxHeight()
                    ) {
                        val (tiltState, scrollTilt) = rememberKbScrollTiltState()
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(tiltState.connection)
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = 84.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            ResidentPortalBody(
                                currentUser = currentUser,
                                billsUiState = billsUiState,
                                openComplaints = openComplaints,
                                allComplaints = complaintsUiState.allComplaints,
                                announcementsUiState = announcementsUiState,
                                totalBillsCount = totalBillsCount,
                                paidBillsCount = paidBillsCount,
                                paidProgress = paidProgress,
                                warnContainer = warnContainer,
                                onWarnContainer = onWarnContainer,
                                scrollTilt = scrollTilt,
                                onOpenBills = onOpenBills,
                                onOpenBillDetail = onOpenBillDetail,
                                onPayBill = onPayBill,
                                onOpenPaymentHistory = onOpenPaymentHistory,
                                onOpenComplaints = onOpenComplaints,
                                onOpenSocietyMap = onOpenSocietyMap,
                                onOpenAiAssistant = onOpenAiAssistant
                            )
                        }
                    }
                }
            } else {
                // Portrait Phone: Unified full-scroll container with live interactive map header at top!
                // Scrolls all the way up cleanly past the map with zero stuck sheet.
                PullToRefreshBox(
                    isRefreshing = billsUiState.isRefreshing || complaintsUiState.isRefreshing,
                    onRefresh = {
                        residentBillsViewModel.refresh()
                        residentComplaintsViewModel.refresh()
                        announcementsViewModel.refresh()
                    },
                    modifier = Modifier.fillMaxSize()
                ) {
                    val (tiltState, scrollTilt) = rememberKbScrollTiltState()
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(tiltState.connection)
                            .verticalScroll(rememberScrollState())
                    ) {
                        // Top Live Interactive Green Society Map Stage
                        ResidentInteractiveMapStage(
                            mapBitmap = mapState.mapBitmap,
                            plots = mapState.plots,
                            plotPositions = mapState.plotPositions,
                            amenities = mapState.amenities,
                            residentPlotId = residentPlotId,
                            selectedFilter = mapFilter,
                            onSelectFilter = { mapFilter = it },
                            selectedPinPlot = selectedPinPlot,
                            selectedPinAmenity = selectedPinAmenity,
                            onSelectPlot = { plot ->
                                selectedPinAmenity = null
                                selectedPinPlot = plot
                            },
                            onSelectAmenity = { amenity ->
                                selectedPinPlot = null
                                selectedPinAmenity = amenity
                            },
                            onClearSelection = {
                                selectedPinPlot = null
                                selectedPinAmenity = null
                            },
                            onOpenFullMap = onOpenSocietyMap,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp)
                        )

                        // Overlapping rounded Resident Portal surface that scrolls all the way up
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset(y = (-22).dp),
                            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                            color = MaterialTheme.colorScheme.background,
                            shadowElevation = 10.dp
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(top = 14.dp, bottom = 92.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterHorizontally)
                                        .width(38.dp)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(MaterialTheme.colorScheme.outlineVariant)
                                )

                                ResidentPortalBody(
                                    currentUser = currentUser,
                                    billsUiState = billsUiState,
                                    openComplaints = openComplaints,
                                    allComplaints = complaintsUiState.allComplaints,
                                    announcementsUiState = announcementsUiState,
                                    totalBillsCount = totalBillsCount,
                                    paidBillsCount = paidBillsCount,
                                    paidProgress = paidProgress,
                                    warnContainer = warnContainer,
                                    onWarnContainer = onWarnContainer,
                                    scrollTilt = scrollTilt,
                                    onOpenBills = onOpenBills,
                                    onOpenBillDetail = onOpenBillDetail,
                                    onPayBill = onPayBill,
                                    onOpenPaymentHistory = onOpenPaymentHistory,
                                    onOpenComplaints = onOpenComplaints,
                                    onOpenSocietyMap = onOpenSocietyMap,
                                    onOpenAiAssistant = onOpenAiAssistant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResidentInteractiveMapStage(
    mapBitmap: android.graphics.Bitmap?,
    plots: List<Plot>,
    plotPositions: Map<String, NormalizedPoint>,
    amenities: List<AmenityMarker>,
    residentPlotId: String?,
    selectedFilter: ResidentMapFilter,
    onSelectFilter: (ResidentMapFilter) -> Unit,
    selectedPinPlot: Plot?,
    selectedPinAmenity: AmenityMarker?,
    onSelectPlot: (Plot) -> Unit,
    onSelectAmenity: (AmenityMarker) -> Unit,
    onClearSelection: () -> Unit,
    onOpenFullMap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val camera = rememberKbMapCameraState(
        initialScale = 1.12f,
        minScale = 1f,
        maxScale = 4.2f,
        freePanAtBaseScale = true
    )
    var viewportW by remember { mutableFloatStateOf(1080f) }
    var viewportH by remember { mutableFloatStateOf(600f) }

    Box(
        modifier = modifier
            .clipToBounds()
            .background(KbDeepGreenDark)
            .onSizeChanged { sz ->
                viewportW = sz.width.toFloat()
                viewportH = sz.height.toFloat()
            }
            .kbSmoothMapGestures(camera = camera, doubleTapScale = 2.3f),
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
                    modifier = Modifier.fillMaxSize()
                )

                // Plot Pins (own plot & for sale)
                if (selectedFilter != ResidentMapFilter.AMENITIES) {
                    plots.forEach { plot ->
                        val pos = plotPositions[plot.id] ?: return@forEach
                        val isOwn = !residentPlotId.isNullOrBlank() && plot.id == residentPlotId
                        val isForSale = SocietyMapViewModel.isPlotForSale(plot)
                        val show = when (selectedFilter) {
                            ResidentMapFilter.MY_AND_SOCIETY -> isOwn || isForSale
                            ResidentMapFilter.FOR_SALE -> isForSale
                            ResidentMapFilter.AMENITIES -> false
                        }
                        if (!show) return@forEach

                        val isSelected = selectedPinPlot?.id == plot.id
                        val xPx = (pos.x * widthPx).roundToInt()
                        val yPx = (pos.y * heightPx).roundToInt()
                        val pinSizePx = with(density) { (if (isSelected) 28.dp else 22.dp).toPx() }

                        Surface(
                            onClick = { onSelectPlot(plot) },
                            shape = CircleShape,
                            color = if (isOwn) KbLeafGreen else KbGold,
                            border = BorderStroke(if (isSelected) 2.5.dp else 1.5.dp, Color.White),
                            shadowElevation = 5.dp,
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        x = xPx - (pinSizePx / 2f).roundToInt(),
                                        y = yPx - (pinSizePx / 2f).roundToInt()
                                    )
                                }
                                .size(if (isSelected) 28.dp else 22.dp)
                                .graphicsLayer {
                                    val inv = (1f / sqrt(camera.scale.value)).coerceIn(0.5f, 1f)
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
                                    color = if (isOwn) Color.White else Color(0xFF2B2000),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Amenity Pins
                if (selectedFilter != ResidentMapFilter.FOR_SALE) {
                    amenities.forEach { amenity ->
                        val xPx = (amenity.x * widthPx).roundToInt()
                        val yPx = (amenity.y * heightPx).roundToInt()
                        val isSelected = selectedPinAmenity?.id == amenity.id
                        val pinSizePx = with(density) { (if (isSelected) 28.dp else 22.dp).toPx() }

                        Surface(
                            onClick = { onSelectAmenity(amenity) },
                            shape = CircleShape,
                            color = if (isSelected) KbGold else KbDeepGreen,
                            border = BorderStroke(1.5.dp, KbGold),
                            shadowElevation = 5.dp,
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        x = xPx - (pinSizePx / 2f).roundToInt(),
                                        y = yPx - (pinSizePx / 2f).roundToInt()
                                    )
                                }
                                .size(if (isSelected) 28.dp else 22.dp)
                                .graphicsLayer {
                                    val inv = (1f / sqrt(camera.scale.value)).coerceIn(0.5f, 1f)
                                    scaleX = inv
                                    scaleY = inv
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.LocationOn,
                                    contentDescription = amenity.title,
                                    tint = if (isSelected) Color(0xFF2B2000) else Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top Filter Chips + Full Map Expand Button inside the map stage
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(ResidentMapFilter.entries) { filter ->
                    val selected = filter == selectedFilter
                    Surface(
                        onClick = { onSelectFilter(filter) },
                        shape = RoundedCornerShape(50),
                        color = if (selected) KbLeafGreen else KbDeepGreenDark.copy(alpha = 0.86f),
                        border = BorderStroke(1.dp, if (selected) Color.White.copy(alpha = 0.7f) else KbGold.copy(alpha = 0.45f)),
                        shadowElevation = 4.dp
                    ) {
                        Text(
                            text = filter.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Surface(
                onClick = onOpenFullMap,
                shape = CircleShape,
                color = KbDeepGreenDark.copy(alpha = 0.88f),
                border = BorderStroke(1.dp, KbGold.copy(alpha = 0.6f)),
                shadowElevation = 4.dp,
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.OpenInFull,
                        contentDescription = kbString(R.string.open_society_map),
                        tint = KbCream,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Inline Selected Pin Pill (appears above bottom edge of map when a pin is tapped)
        if (selectedPinAmenity != null || selectedPinPlot != null) {
            Surface(
                onClick = onOpenFullMap,
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 30.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedPinAmenity?.title
                                ?: "${selectedPinPlot?.street ?: ""} · Plot ${selectedPinPlot?.plotNumber ?: ""}",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = selectedPinAmenity?.timings?.takeIf { it.isNotBlank() }
                                ?: selectedPinAmenity?.description
                                ?: "${selectedPinPlot?.dimensions ?: "25x50 ft"} · ${selectedPinPlot?.status ?: ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onClearSelection, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResidentPortalBody(
    currentUser: User?,
    billsUiState: com.kbgardens.ui.bills.ResidentBillsUiState,
    openComplaints: List<Complaint>,
    allComplaints: List<Complaint>,
    announcementsUiState: com.kbgardens.ui.announcements.AnnouncementsUiState,
    totalBillsCount: Int,
    paidBillsCount: Int,
    paidProgress: Float,
    warnContainer: Color,
    onWarnContainer: Color,
    scrollTilt: Float,
    onOpenBills: () -> Unit,
    onOpenBillDetail: (String) -> Unit,
    onPayBill: (String) -> Unit,
    onOpenPaymentHistory: () -> Unit,
    onOpenComplaints: () -> Unit,
    onOpenSocietyMap: () -> Unit,
    onOpenAiAssistant: () -> Unit
) {
    val summary = billsUiState.summary

    // 1. Botanical Welcome Header
    ResidentWelcomeBanner(
        residentName = currentUser?.name?.takeIf { it.isNotBlank() } ?: "Resident",
        email = currentUser?.email ?: "Khuda Bakhsh Housing Project • Near DHA Phase 6",
        plotId = currentUser?.plotId,
        unpaidCount = billsUiState.unpaidBills.size,
        modifier = Modifier.kbVelocityTilt(scrollTilt)
    )

    // 2. Horizontal Quick Services Shortcut Strip
    ResidentShortcutCarousel(
        unpaidCount = billsUiState.unpaidBills.size,
        openComplaintsCount = openComplaints.size,
        onOpenBills = onOpenBills,
        onOpenComplaints = onOpenComplaints,
        onOpenSocietyMap = onOpenSocietyMap,
        onOpenPaymentHistory = onOpenPaymentHistory,
        onOpenAiAssistant = onOpenAiAssistant
    )

    // 3. Wallet-Style Dues & Payment Progress Card
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .kb3dTilt(maxTiltDeg = 4f)
            .kbVelocityTilt(scrollTilt),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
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
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.AccountBalanceWallet,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Text(
                        text = kbString(R.string.billing_summary),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                KbStateSwap(
                    targetState = billsUiState.isLoading to (summary.totalDuePkr <= 0.0),
                    label = "residentWalletBadge"
                ) { (loading, caughtUp) ->
                    when {
                        loading -> CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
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
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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
                        if (totalBillsCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                            ) {
                                Text(
                                    text = "$paidBillsCount/$totalBillsCount paid",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    LinearProgressIndicator(
                        progress = { paidProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(50)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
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
                BillAnomalyBanner(alert = billsUiState.anomalyAlerts.values.first())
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
                    Icon(Icons.Default.Payment, contentDescription = null, modifier = Modifier.size(18.dp))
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
                        Text(kbString(R.string.view_bills), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                } else {
                    OutlinedButton(
                        onClick = onOpenBills,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(kbString(R.string.view_bills), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                OutlinedButton(
                    onClick = onOpenPaymentHistory,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(kbString(R.string.receipts_short), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    // 4. Ask AI Assistant Card
    Surface(
        onClick = onOpenAiAssistant,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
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

    // 5. Active Complaint Progress Tracker
    val latestComplaint = openComplaints.firstOrNull() ?: allComplaints.firstOrNull()
    if (latestComplaint != null) {
        val stageIdx = when (latestComplaint.status) {
            Complaint.STATUS_RESOLVED -> 2
            Complaint.STATUS_IN_PROGRESS -> 1
            else -> 0
        }
        val stageColor = if (stageIdx == 2) MaterialTheme.colorScheme.primary else Color(0xFFD97706)
        Card(
            onClick = onOpenComplaints,
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = kbString(R.string.my_complaints_title),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = latestComplaint.title?.takeIf { it.isNotBlank() }
                                ?: latestComplaint.category ?: "Maintenance Request",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = kbString(R.string.see_all),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                KbSegmentedStatusPills(
                    stages = listOf("Open", "In Progress", "Resolved"),
                    activeStageIndex = stageIdx,
                    activeColor = stageColor
                )
            }
        }
    }

    // 6. Upcoming & Overdue Bills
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

    // 7. Society Announcements Feed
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

@Composable
private fun ResidentWelcomeBanner(
    residentName: String,
    email: String,
    plotId: String?,
    unpaidCount: Int,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .kb3dTilt(maxTiltDeg = 5.5f),
        shape = MaterialTheme.shapes.large,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, KbGold.copy(alpha = 0.5f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(KbDeepGreenDark, KbDeepGreen, KbLeafGreen.copy(alpha = 0.90f))
                    )
                )
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 34.dp, y = (-26).dp)
                    .size(116.dp)
                    .clip(CircleShape)
                    .background(KbGold.copy(alpha = 0.11f))
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = KbGold.copy(alpha = 0.22f),
                        border = BorderStroke(1.5.dp, KbGold.copy(alpha = 0.75f)),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Home,
                                contentDescription = null,
                                tint = KbCream,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Welcome home, $residentName",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = email,
                            style = MaterialTheme.typography.bodySmall,
                            color = KbCream.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = KbGold.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, KbGold.copy(alpha = 0.65f))
                    ) {
                        Text(
                            text = plotId?.takeIf { it.isNotBlank() }?.let { "Plot: $it" } ?: "Verified Resident",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = KbCream,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))
                    ) {
                        Text(
                            text = if (unpaidCount > 0) "$unpaidCount open bill(s)" else "Dues cleared",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

private data class ResidentShortcutItem(
    val label: String,
    val icon: ImageVector,
    val badgeCount: Int = 0,
    val onClick: () -> Unit
)

@Composable
private fun ResidentShortcutCarousel(
    unpaidCount: Int,
    openComplaintsCount: Int,
    onOpenBills: () -> Unit,
    onOpenComplaints: () -> Unit,
    onOpenSocietyMap: () -> Unit,
    onOpenPaymentHistory: () -> Unit,
    onOpenAiAssistant: () -> Unit
) {
    val items = listOf(
        ResidentShortcutItem(kbString(R.string.nav_bills), Icons.AutoMirrored.Filled.ReceiptLong, unpaidCount, onOpenBills),
        ResidentShortcutItem(kbString(R.string.nav_complaints), Icons.Default.ReportProblem, openComplaintsCount, onOpenComplaints),
        ResidentShortcutItem(kbString(R.string.nav_map), Icons.Default.Map, 0, onOpenSocietyMap),
        ResidentShortcutItem(kbString(R.string.receipts_short), Icons.Default.History, 0, onOpenPaymentHistory),
        ResidentShortcutItem("AI Guide", Icons.Default.AutoAwesome, 0, onOpenAiAssistant)
    )

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(items) { item ->
            Surface(
                onClick = item.onClick,
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                tonalElevation = 1.dp,
                shadowElevation = 1.dp,
                modifier = Modifier
                    .width(86.dp)
                    .kbMagnetic(maxPullDp = 4.dp)
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BadgedBox(
                        badge = {
                            if (item.badgeCount > 0) {
                                Badge {
                                    Text(if (item.badgeCount > 99) "99+" else item.badgeCount.toString())
                                }
                            }
                        }
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = item.label,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun DashboardMetricTile(
    label: String,
    value: String,
    containerColor: Color,
    contentColor: Color,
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
                color = contentColor.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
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
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
