package com.kbgardens.ui.screens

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mosque
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButtonDefaults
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
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kbgardens.R
import com.kbgardens.data.model.Plot
import com.kbgardens.data.model.User
import com.kbgardens.ui.bills.BillFormatters
import com.kbgardens.ui.map.AmenityMarker
import com.kbgardens.ui.map.MapFilterMode
import com.kbgardens.ui.map.SocietyMapViewModel
import com.kbgardens.ui.settings.kbString
import com.kbgardens.ui.theme.KbDeepGreen
import com.kbgardens.ui.theme.KbGold
import com.kbgardens.ui.theme.KbLeafGreen
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Interactive zoomable, pannable KB Gardens society master plan map with tappable
 * amenity markers, highlighted AVAILABLE_FOR_SALE plots, detail bottom sheets,
 * and Admin plot sale management.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SocietyMapScreen(
    currentUser: User?,
    onNavigateBack: (() -> Unit)? = null,
    mapViewModel: SocietyMapViewModel = viewModel()
) {
    val uiState by mapViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var lastSnackbarError by remember { mutableStateOf(false) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(currentUser?.uid, currentUser?.role, currentUser?.plotId) {
        mapViewModel.observePlotsForUser(currentUser)
    }

    LaunchedEffect(Unit) {
        mapViewModel.snackbarEvents.collect { event ->
            lastSnackbarError = event.isError
            snackbarHostState.showSnackbar(
                message = event.message,
                duration = SnackbarDuration.Short
            )
        }
    }

    val selectedAmenity = uiState.selectedAmenity
    if (selectedAmenity != null) {
        ModalBottomSheet(
            onDismissRequest = mapViewModel::dismissDetailSheet,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            AmenityDetailSheetContent(
                amenity = selectedAmenity,
                onClose = mapViewModel::dismissDetailSheet
            )
        }
    }

    val selectedPlot = uiState.selectedPlot
    if (selectedPlot != null) {
        ModalBottomSheet(
            onDismissRequest = mapViewModel::dismissDetailSheet,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            PlotDetailSheetContent(
                plot = selectedPlot,
                isAdmin = uiState.isAdmin,
                isOwnPlot = !uiState.residentPlotId.isNullOrBlank() && selectedPlot.id == uiState.residentPlotId,
                isSaving = uiState.isSavingPlot,
                salePriceInput = uiState.salePriceInput,
                saleNotesInput = uiState.saleNotesInput,
                salePriceError = uiState.salePriceError,
                onSalePriceChanged = mapViewModel::onSalePriceChanged,
                onSaleNotesChanged = mapViewModel::onSaleNotesChanged,
                onMarkForSale = { mapViewModel.markPlotAvailableForSale(selectedPlot) },
                onMarkNotForSale = { mapViewModel.markPlotNotForSale(selectedPlot) },
                onClose = mapViewModel::dismissDetailSheet
            )
        }
    }

    if (uiState.showManagePlotsSheet && uiState.isAdmin) {
        ModalBottomSheet(
            onDismissRequest = mapViewModel::dismissManagePlotsSheet,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            AdminManagePlotsSheetContent(
                plots = uiState.plots,
                searchQuery = uiState.plotSearchQuery,
                onSearchQueryChanged = mapViewModel::onPlotSearchQueryChanged,
                onPlotClick = { plot ->
                    mapViewModel.selectPlot(plot)
                }
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(kbString(R.string.society_master_plan_title)) },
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
                actions = {
                    if (uiState.isAdmin) {
                        TextButton(onClick = mapViewModel::openManagePlotsSheet) {
                            Icon(
                                imageVector = Icons.Default.EditLocationAlt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "For-Sale Plots",
                                color = MaterialTheme.colorScheme.onPrimary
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
            // Filter & quick-amenity bar wrapped in subtle tonal surface
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = uiState.filterMode == MapFilterMode.ALL,
                            onClick = { mapViewModel.onFilterModeSelected(MapFilterMode.ALL) },
                            label = { Text("All") }
                        )
                        FilterChip(
                            selected = uiState.filterMode == MapFilterMode.AMENITIES_ONLY,
                            onClick = { mapViewModel.onFilterModeSelected(MapFilterMode.AMENITIES_ONLY) },
                            label = { Text("Amenities (${uiState.amenities.size})") }
                        )
                        FilterChip(
                            selected = uiState.filterMode == MapFilterMode.FOR_SALE_ONLY,
                            onClick = { mapViewModel.onFilterModeSelected(MapFilterMode.FOR_SALE_ONLY) },
                            label = { Text("For Sale (${uiState.forSalePlotsCount})") }
                        )
                        if (uiState.isAdmin) {
                            FilterChip(
                                selected = uiState.filterMode == MapFilterMode.ALL_PLOTS,
                                onClick = { mapViewModel.onFilterModeSelected(MapFilterMode.ALL_PLOTS) },
                                label = { Text("All Plots (${uiState.plots.size})") }
                            )
                        }
                    }

                    // Quick amenity selector row
                    if (uiState.amenities.isNotEmpty() && uiState.filterMode != MapFilterMode.FOR_SALE_ONLY) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            uiState.amenities.forEach { amenity ->
                                Surface(
                                    onClick = { mapViewModel.selectAmenity(amenity) },
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = amenityIcon(amenity.type),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = shortAmenityLabel(amenity),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                uiState.mapImageLoadError != null || uiState.mapBitmap == null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = uiState.mapImageLoadError ?: "Society map image is unavailable.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                else -> {
                    val bitmap = uiState.mapBitmap!!
                    val imageAspect = (bitmap.width.toFloat() / bitmap.height.toFloat()).coerceAtLeast(0.2f)
                    val visiblePlots = remember(
                        uiState.plots,
                        uiState.isAdmin,
                        uiState.residentPlotId,
                        uiState.filterMode
                    ) {
                        SocietyMapViewModel.visiblePlotsOnMap(
                            plots = uiState.plots,
                            isAdmin = uiState.isAdmin,
                            residentPlotId = uiState.residentPlotId,
                            filterMode = uiState.filterMode
                        )
                    }
                    val showAmenities = uiState.filterMode == MapFilterMode.ALL ||
                        uiState.filterMode == MapFilterMode.AMENITIES_ONLY

                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        if (zoomScale > 1.2f) {
                                            zoomScale = 1f
                                            panOffset = Offset.Zero
                                        } else {
                                            zoomScale = 2.5f
                                        }
                                    }
                                )
                            }
                            .pointerInput(imageAspect) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val nextScale = (zoomScale * zoom).coerceIn(1f, 4.5f)
                                    val viewportW = size.width.toFloat()
                                    val viewportH = size.height.toFloat()
                                    val maxPanX = (viewportW * (nextScale - 1f) / 2f) + viewportW * 0.15f
                                    val maxPanY = (viewportH * (nextScale - 1f) / 2f) + viewportH * 0.15f
                                    val candidate = if (nextScale <= 1.01f) {
                                        Offset.Zero
                                    } else {
                                        Offset(
                                            x = (panOffset.x + pan.x).coerceIn(-maxPanX, maxPanX),
                                            y = (panOffset.y + pan.y).coerceIn(-maxPanY, maxPanY)
                                        )
                                    }
                                    zoomScale = nextScale
                                    panOffset = candidate
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val density = LocalDensity.current
                        val viewportW = constraints.maxWidth.toFloat()
                        val viewportH = constraints.maxHeight.toFloat()
                        val (fittedW, fittedH) = if (viewportW / viewportH > imageAspect) {
                            (viewportH * imageAspect) to viewportH
                        } else {
                            viewportW to (viewportW / imageAspect)
                        }
                        val fittedWDp = with(density) { fittedW.toDp() }
                        val fittedHDp = with(density) { fittedH.toDp() }

                        // Map image + synchronized marker layer
                        Box(
                            modifier = Modifier
                                .size(fittedWDp, fittedHDp)
                                .graphicsLayer {
                                    scaleX = zoomScale
                                    scaleY = zoomScale
                                    translationX = panOffset.x
                                    translationY = panOffset.y
                                }
                        ) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "KB Gardens Society Master Plan",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.matchParentSize()
                            )

                            val inversePinScale = (1f / sqrt(zoomScale)).coerceIn(0.45f, 1f)

                            // Plot markers
                            visiblePlots.forEach { plot ->
                                val plotId = plot.id ?: return@forEach
                                val point = uiState.plotPositions[plotId] ?: return@forEach
                                val isForSale = SocietyMapViewModel.isPlotForSale(plot)
                                val isOwn = !uiState.residentPlotId.isNullOrBlank() && plotId == uiState.residentPlotId

                                val touchTargetPx = with(density) { 48.dp.toPx() }
                                val offsetX = (point.x * fittedW - touchTargetPx / 2f).roundToInt()
                                val offsetY = (point.y * fittedH - touchTargetPx / 2f).roundToInt()

                                PlotMapMarker(
                                    plot = plot,
                                    isForSale = isForSale,
                                    isOwnPlot = isOwn,
                                    pinScale = inversePinScale,
                                    modifier = Modifier.offset { IntOffset(offsetX, offsetY) },
                                    onClick = { mapViewModel.selectPlot(plot) }
                                )
                            }

                            // Amenity markers
                            if (showAmenities) {
                                uiState.amenities.forEach { amenity ->
                                    val touchTargetPx = with(density) { 48.dp.toPx() }
                                    val offsetX = (amenity.x * fittedW - touchTargetPx / 2f).roundToInt()
                                    val offsetY = (amenity.y * fittedH - touchTargetPx / 2f).roundToInt()

                                    AmenityMapMarker(
                                        amenity = amenity,
                                        pinScale = inversePinScale,
                                        modifier = Modifier.offset { IntOffset(offsetX, offsetY) },
                                        onClick = { mapViewModel.selectAmenity(amenity) }
                                    )
                                }
                            }
                        }

                        // Floating translucent legend pill
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shadowElevation = 2.dp,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LegendDot(color = KbDeepGreen, label = "Amenity")
                                LegendDot(color = KbGold, label = "For Sale")
                                if (!uiState.residentPlotId.isNullOrBlank()) {
                                    LegendDot(color = KbLeafGreen, label = "My Plot")
                                }
                                if (uiState.isAdmin) {
                                    LegendDot(color = Color(0xFF64748B), label = "Plot")
                                }
                            }
                        }

                        // Unified zoom pill toolbar overlay
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(14.dp),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            tonalElevation = 4.dp,
                            shadowElevation = 6.dp,
                            border = BorderStroke(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                            )
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                IconButton(
                                    onClick = {
                                        zoomScale = (zoomScale * 1.4f).coerceIn(1f, 4.5f)
                                    },
                                    modifier = Modifier
                                        .size(42.dp)
                                        .kbMagnetic(maxPullDp = 3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = "Zoom In",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                HorizontalDivider(
                                    modifier = Modifier.width(24.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                )
                                IconButton(
                                    onClick = {
                                        val next = (zoomScale / 1.4f).coerceIn(1f, 4.5f)
                                        zoomScale = next
                                        if (next <= 1.01f) panOffset = Offset.Zero
                                    },
                                    modifier = Modifier
                                        .size(42.dp)
                                        .kbMagnetic(maxPullDp = 3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Remove,
                                        contentDescription = "Zoom Out",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                if (zoomScale > 1.05f || panOffset != Offset.Zero) {
                                    HorizontalDivider(
                                        modifier = Modifier.width(24.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                    )
                                    IconButton(
                                        onClick = {
                                            zoomScale = 1f
                                            panOffset = Offset.Zero
                                        },
                                        modifier = Modifier
                                            .size(42.dp)
                                            .kbMagnetic(maxPullDp = 3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CenterFocusStrong,
                                            contentDescription = "Reset Map View",
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Zoom percentage indicator
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(14.dp)
                        ) {
                            Text(
                                text = "Pinch or double-tap to zoom (${(zoomScale * 100).roundToInt()}%)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AmenityMapMarker(
    amenity: AmenityMarker,
    pinScale: Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .clickable(
                onClickLabel = amenity.title,
                onClick = onClick
            )
    ) {
        Surface(
            shape = CircleShape,
            color = KbDeepGreen,
            contentColor = Color.White,
            border = BorderStroke(2.dp, Color.White),
            shadowElevation = 4.dp,
            modifier = Modifier
                .size(32.dp)
                .graphicsLayer {
                    scaleX = pinScale
                    scaleY = pinScale
                    transformOrigin = TransformOrigin.Center
                }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = amenityIcon(amenity.type),
                    contentDescription = amenity.title,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun PlotMapMarker(
    plot: Plot,
    isForSale: Boolean,
    isOwnPlot: Boolean,
    pinScale: Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgColor = when {
        isForSale -> KbGold
        isOwnPlot -> KbLeafGreen
        plot.status == Plot.STATUS_OCCUPIED -> Color(0xFF475569)
        else -> Color(0xFF94A3B8)
    }
    val contentColor = if (isForSale) Color(0xFF2B2000) else Color.White
    val borderColor = if (isForSale) Color(0xFF78350F) else Color.White
    val plotDescription = "${plot.street ?: ""} Plot ${plot.plotNumber ?: ""}"

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .clickable(
                onClickLabel = plotDescription,
                onClick = onClick
            )
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = bgColor,
            contentColor = contentColor,
            border = BorderStroke(if (isForSale) 2.dp else 1.dp, borderColor),
            shadowElevation = if (isForSale) 5.dp else 2.dp,
            modifier = Modifier
                .size(28.dp)
                .graphicsLayer {
                    scaleX = pinScale
                    scaleY = pinScale
                    transformOrigin = TransformOrigin.Center
                }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = plot.plotNumber ?: "?",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AmenityDetailSheetContent(
    amenity: AmenityMarker,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = amenityIcon(amenity.type),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = amenity.title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
                if (amenity.subtitle.isNotBlank()) {
                    Text(
                        text = amenity.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (amenity.description.isNotBlank()) {
            Text(
                text = amenity.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        HorizontalDivider()

        if (amenity.locationHint.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = amenity.locationHint,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        if (amenity.timings.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = amenity.timings,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Button(
            onClick = onClose,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Done")
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun PlotDetailSheetContent(
    plot: Plot,
    isAdmin: Boolean,
    isOwnPlot: Boolean,
    isSaving: Boolean,
    salePriceInput: String,
    saleNotesInput: String,
    salePriceError: String?,
    onSalePriceChanged: (String) -> Unit,
    onSaleNotesChanged: (String) -> Unit,
    onMarkForSale: () -> Unit,
    onMarkNotForSale: () -> Unit,
    onClose: () -> Unit
) {
    val isForSale = SocietyMapViewModel.isPlotForSale(plot)
    val isOccupied = plot.status == Plot.STATUS_OCCUPIED && !plot.residentUid.isNullOrBlank()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (isForSale) Icons.Default.Sell else Icons.Default.Home,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "${plot.street ?: ""} • Plot ${plot.plotNumber ?: ""}",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            }

            Surface(
                color = when {
                    isForSale -> KbGold.copy(alpha = 0.25f)
                    isOwnPlot -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant
                },
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = when {
                        isForSale -> "AVAILABLE FOR SALE"
                        isOwnPlot -> "MY PLOT"
                        else -> plot.status ?: "VACANT"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            )
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Dimensions: ${plot.dimensions ?: "25x50 ft"} (${plot.areaMarla} Marla)",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (isOccupied && isAdmin && !plot.residentName.isNullOrBlank()) {
                    Text(
                        text = "Assigned Resident: ${plot.residentName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (isForSale) {
                    val priceDisplay = if (plot.salePricePkr > 0.0) {
                        BillFormatters.formatPkr(plot.salePricePkr)
                    } else {
                        "Contact KB Gardens Administration for price"
                    }
                    Text(
                        text = "Asking Price: $priceDisplay",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (!plot.saleNotes.isNullOrBlank()) {
                        Text(
                            text = plot.saleNotes.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (isAdmin) {
            HorizontalDivider()
            Text(
                text = "Admin Sale Status Controls",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
            )

            if (isOccupied) {
                Text(
                    text = "This plot is occupied by a resident. Reassign the resident in Residents Management before marking it AVAILABLE_FOR_SALE.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                OutlinedTextField(
                    value = salePriceInput,
                    onValueChange = onSalePriceChanged,
                    label = { Text("Asking Price (PKR, optional)") },
                    placeholder = { Text("e.g. 5500000") },
                    isError = salePriceError != null,
                    supportingText = salePriceError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = saleNotesInput,
                    onValueChange = onSaleNotesChanged,
                    label = { Text("Sale Notes (optional)") },
                    placeholder = { Text("e.g. Corner plot, possession ready") },
                    minLines = 2,
                    maxLines = 3,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = onMarkForSale,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(if (isForSale) "Update AVAILABLE_FOR_SALE Details" else "Mark AVAILABLE_FOR_SALE")
                    }
                }
                if (isForSale) {
                    OutlinedButton(
                        onClick = onMarkNotForSale,
                        enabled = !isSaving,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Remove For-Sale Highlight (Mark VACANT)")
                    }
                }
            }
        }

        TextButton(
            onClick = onClose,
            modifier = Modifier.align(Alignment.End)
        ) {
            Text("Close")
        }
        Spacer(modifier = Modifier.height(10.dp))
    }
}

@Composable
private fun AdminManagePlotsSheetContent(
    plots: List<Plot>,
    searchQuery: String,
    onSearchQueryChanged: (String) -> Unit,
    onPlotClick: (Plot) -> Unit
) {
    val filteredPlots = remember(plots, searchQuery) {
        SocietyMapViewModel.filterManageablePlots(plots, searchQuery)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(520.dp)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Manage Plots Available for Sale",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
        )
        KbExpandableSearchBar(
            query = searchQuery,
            onQueryChange = onSearchQueryChanged,
            placeholder = "Search street (St#1), plot #, or status",
            collapsedLabel = "Search plots..."
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(
                items = filteredPlots,
                key = { it.id ?: "${it.street}_${it.plotNumber}" }
            ) { plot ->
                val isForSale = SocietyMapViewModel.isPlotForSale(plot)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPlotClick(plot) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isForSale) {
                            KbGold.copy(alpha = 0.2f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "${plot.street ?: ""} • Plot ${plot.plotNumber ?: ""}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Text(
                                text = "${plot.dimensions ?: "25x50 ft"} • ${plot.status ?: "VACANT"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isForSale) {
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
                    }
                }
            }
        }
    }
}

private fun amenityIcon(type: String): ImageVector = when (type.uppercase()) {
    "MASJID" -> Icons.Default.Mosque
    "SCHOOL" -> Icons.Default.School
    "DISPENSARY" -> Icons.Default.LocalHospital
    "GYM" -> Icons.Default.FitnessCenter
    "LIBRARY" -> Icons.Default.LocalLibrary
    "COMMERCIAL_PARKING" -> Icons.Default.LocalParking
    "MAIN_GATE" -> Icons.Default.Security
    else -> Icons.Default.LocationOn
}

private fun shortAmenityLabel(amenity: AmenityMarker): String = when (amenity.type.uppercase()) {
    "MASJID" -> "Masjid"
    "SCHOOL" -> "School"
    "DISPENSARY" -> "Dispensary"
    "GYM" -> "Gym"
    "LIBRARY" -> "Library"
    "COMMERCIAL_PARKING" -> "Parking"
    "MAIN_GATE" -> "Main Gate"
    else -> amenity.title
}
