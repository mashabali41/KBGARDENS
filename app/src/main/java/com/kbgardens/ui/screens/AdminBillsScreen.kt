package com.kbgardens.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kbgardens.R
import com.kbgardens.data.model.Plot
import com.kbgardens.ui.admin.AdminResidentsViewModel
import com.kbgardens.ui.bills.AdminBillsUiState
import com.kbgardens.ui.bills.AdminBillsViewModel
import com.kbgardens.ui.bills.BillFormState
import com.kbgardens.ui.bills.BillFormatters
import com.kbgardens.ui.bills.BulkBillFormState
import com.kbgardens.ui.bills.BulkBillScope
import com.kbgardens.ui.settings.kbString

/**
 * Admin bills management screen with live Firestore updates, filters by status/type/street,
 * single bill create/edit, bulk bill creation, and bill deletion.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminBillsScreen(
    onNavigateBack: (() -> Unit)? = null,
    billsViewModel: AdminBillsViewModel = viewModel()
) {
    val uiState by billsViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var lastSnackbarError by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        billsViewModel.snackbarEvents.collect { event ->
            lastSnackbarError = event.isError
            snackbarHostState.showSnackbar(
                message = event.message,
                duration = SnackbarDuration.Short
            )
        }
    }

    if (uiState.showSingleFormDialog) {
        SingleBillFormDialog(
            form = uiState.singleForm,
            streets = uiState.streets,
            allPlots = uiState.allPlots,
            isSaving = uiState.isSaving,
            onUtilityTypeSelected = billsViewModel::onSingleUtilityTypeSelected,
            onStreetSelected = billsViewModel::onSingleStreetSelected,
            onPlotSelected = billsViewModel::onSinglePlotSelected,
            onAmountChanged = billsViewModel::onSingleAmountChanged,
            onMonthChanged = billsViewModel::onSingleMonthChanged,
            onDueDateSelected = billsViewModel::onSingleDueDateSelected,
            onStatusSelected = billsViewModel::onSingleStatusSelected,
            onNotesChanged = billsViewModel::onSingleNotesChanged,
            onSubmit = billsViewModel::submitSingleBill,
            onDismiss = billsViewModel::dismissSingleBillDialog
        )
    }

    if (uiState.showBulkFormDialog) {
        BulkBillFormDialog(
            form = uiState.bulkForm,
            streets = uiState.streets,
            allPlots = uiState.allPlots,
            isSaving = uiState.isSaving,
            onUtilityTypeSelected = billsViewModel::onBulkUtilityTypeSelected,
            onScopeSelected = billsViewModel::onBulkScopeSelected,
            onStreetSelected = billsViewModel::onBulkStreetSelected,
            onOccupiedOnlyChanged = billsViewModel::onBulkOccupiedOnlyChanged,
            onAmountChanged = billsViewModel::onBulkAmountChanged,
            onMonthChanged = billsViewModel::onBulkMonthChanged,
            onDueDateSelected = billsViewModel::onBulkDueDateSelected,
            onNotesChanged = billsViewModel::onBulkNotesChanged,
            onSubmit = billsViewModel::submitBulkCreateBills,
            onDismiss = billsViewModel::dismissBulkCreateDialog
        )
    }

    uiState.billPendingDelete?.let { bill ->
        AlertDialog(
            onDismissRequest = billsViewModel::dismissDeleteDialog,
            title = { Text("Delete Bill") },
            text = {
                Text(
                    "Delete ${BillFormatters.utilityDisplayName(bill.utilityType)} bill (${BillFormatters.formatPkr(bill.amountPkr)}) for ${bill.street ?: ""} Plot ${bill.plotNumber ?: ""}?"
                )
            },
            confirmButton = {
                KbHoldToConfirmButton(
                    label = "Delete",
                    holdHint = "Hold",
                    icon = Icons.Default.Delete,
                    enabled = !uiState.isSaving,
                    onConfirmed = billsViewModel::confirmDeleteBill
                )
            },
            dismissButton = {
                TextButton(
                    onClick = billsViewModel::dismissDeleteDialog,
                    enabled = !uiState.isSaving
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(kbString(R.string.utility_bills_title)) },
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
                    Surface(
                        onClick = billsViewModel::openBulkCreateDialog,
                        shape = RoundedCornerShape(50),
                        color = Color.White.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DynamicFeed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Bulk Create",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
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
        floatingActionButton = {
            FloatingActionButton(
                onClick = billsViewModel::openCreateSingleBillDialog,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(imageVector = Icons.Default.Add, contentDescription = "Create Bill")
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
            BillFilterBar(
                allBillsCount = uiState.allBills.size,
                statusCounts = BillFormatters.BILL_STATUSES.associateWith { status ->
                    uiState.allBills.count { it.status == status }
                },
                statusFilter = uiState.statusFilter,
                typeFilter = uiState.typeFilter,
                streetFilter = uiState.streetFilter,
                streets = uiState.streets,
                onStatusSelected = billsViewModel::onStatusFilterSelected,
                onTypeSelected = billsViewModel::onTypeFilterSelected,
                onStreetSelected = billsViewModel::onStreetFilterSelected
            )

            Text(
                text = "${uiState.filteredBills.size} bills shown • ${kbString(R.string.swipe_hint_admin)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )

            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = billsViewModel::refresh,
                modifier = Modifier.weight(1f)
            ) {
                KbSkeletonHandoff(
                    isLoading = uiState.isLoading,
                    skeleton = { ShimmerListPlaceholder(itemCount = 4, cardHeight = 140.dp) }
                ) {
                    when {
                        uiState.loadError != null && uiState.allBills.isEmpty() -> {
                            KbErrorState(
                                message = uiState.loadError.orEmpty(),
                                onRetry = billsViewModel::refresh
                            )
                        }
                        uiState.filteredBills.isEmpty() -> {
                            KbEmptyState(
                                icon = Icons.AutoMirrored.Filled.ReceiptLong,
                                title = "No utility bills match these filters",
                                message = "Tap + to create a single bill or use Bulk Create in the top bar.",
                                actionLabel = "Create Bill",
                                onAction = billsViewModel::openCreateSingleBillDialog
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
                                    top = 6.dp,
                                    bottom = 88.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(
                                    items = uiState.filteredBills,
                                    key = { it.id ?: "${it.plotId}_${it.utilityType}_${it.createdAt}" }
                                ) { bill ->
                                    SwipeableBillCard(
                                        startToEndLabel = "Edit",
                                        startToEndIcon = Icons.Default.Edit,
                                        onSwipeStartToEnd = { billsViewModel.openEditBillDialog(bill) },
                                        endToStartLabel = "Delete",
                                        endToStartIcon = Icons.Default.Delete,
                                        endToStartColor = MaterialTheme.colorScheme.errorContainer,
                                        endToStartContentColor = MaterialTheme.colorScheme.onErrorContainer,
                                        onSwipeEndToStart = { billsViewModel.requestDeleteBill(bill) }
                                    ) {
                                        BillSummaryCard(
                                            bill = bill,
                                            showPlotLocation = true,
                                            anomalyAlert = bill.id?.let(uiState.anomalyAlerts::get),
                                            modifier = Modifier.kbVelocityTilt(scrollTilt),
                                            actions = {
                                                OutlinedButton(onClick = { billsViewModel.openEditBillDialog(bill) }) {
                                                    Icon(
                                                        imageVector = Icons.Default.Edit,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Edit")
                                                }
                                                Spacer(modifier = Modifier.width(8.dp))
                                                TextButton(
                                                    onClick = { billsViewModel.requestDeleteBill(bill) },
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BillFilterBar(
    allBillsCount: Int,
    statusCounts: Map<String, Int>,
    statusFilter: String,
    typeFilter: String,
    streetFilter: String,
    streets: List<String>,
    onStatusSelected: (String) -> Unit,
    onTypeSelected: (String) -> Unit,
    onStreetSelected: (String) -> Unit
) {
    var streetMenuExpanded by remember { mutableStateOf(false) }
    var showAdvancedFilters by rememberSaveable { mutableStateOf(false) }
    val activeExtraCount = (if (typeFilter != AdminBillsUiState.FILTER_ALL) 1 else 0) +
        (if (streetFilter != AdminBillsUiState.FILTER_ALL) 1 else 0)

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
            listOf(AdminBillsUiState.FILTER_ALL)
                .plus(BillFormatters.BILL_STATUSES)
                .forEach { status ->
                    val count = if (status == AdminBillsUiState.FILTER_ALL) {
                        allBillsCount
                    } else {
                        statusCounts[status] ?: 0
                    }
                    FilterChip(
                        selected = statusFilter == status,
                        onClick = { onStatusSelected(status) },
                        label = {
                            Text(
                                if (status == AdminBillsUiState.FILTER_ALL) {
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
                    listOf(AdminBillsUiState.FILTER_ALL)
                        .plus(BillFormatters.UTILITY_TYPES)
                        .forEach { type ->
                            FilterChip(
                                selected = typeFilter == type,
                                onClick = { onTypeSelected(type) },
                                label = {
                                    Text(
                                        if (type == AdminBillsUiState.FILTER_ALL) {
                                            "All Types"
                                        } else {
                                            BillFormatters.utilityDisplayName(type)
                                        }
                                    )
                                }
                            )
                        }
                }

                ExposedDropdownMenuBox(
                    expanded = streetMenuExpanded,
                    onExpandedChange = { streetMenuExpanded = !streetMenuExpanded },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    OutlinedTextField(
                        value = if (streetFilter == AdminBillsUiState.FILTER_ALL) "All Streets (St#1–St#11)" else streetFilter,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Street Filter") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = streetMenuExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = streetMenuExpanded,
                        onDismissRequest = { streetMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("All Streets (St#1–St#11)") },
                            onClick = {
                                onStreetSelected(AdminBillsUiState.FILTER_ALL)
                                streetMenuExpanded = false
                            }
                        )
                        streets.forEach { street ->
                            DropdownMenuItem(
                                text = { Text(street) },
                                onClick = {
                                    onStreetSelected(street)
                                    streetMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                if (activeExtraCount > 0) {
                    TextButton(
                        onClick = {
                            onTypeSelected(AdminBillsUiState.FILTER_ALL)
                            onStreetSelected(AdminBillsUiState.FILTER_ALL)
                        },
                        modifier = Modifier
                            .align(Alignment.End)
                            .padding(end = 12.dp)
                    ) {
                        Text("Clear Type & Street Filters")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SingleBillFormDialog(
    form: BillFormState,
    streets: List<String>,
    allPlots: List<Plot>,
    isSaving: Boolean,
    onUtilityTypeSelected: (String) -> Unit,
    onStreetSelected: (String) -> Unit,
    onPlotSelected: (String) -> Unit,
    onAmountChanged: (String) -> Unit,
    onMonthChanged: (String) -> Unit,
    onDueDateSelected: (Long) -> Unit,
    onStatusSelected: (String) -> Unit,
    onNotesChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    var typeExpanded by remember { mutableStateOf(false) }
    var streetExpanded by remember { mutableStateOf(false) }
    var plotExpanded by remember { mutableStateOf(false) }
    var statusExpanded by remember { mutableStateOf(false) }

    val plotsOnStreet = remember(allPlots, form.selectedStreet) {
        AdminResidentsViewModel.plotsForStreet(allPlots, form.selectedStreet)
    }
    val selectedPlot = remember(plotsOnStreet, form.selectedPlotId) {
        plotsOnStreet.firstOrNull { it.id == form.selectedPlotId }
    }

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
                text = if (form.isEditing) "Edit Bill" else "Create Bill",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ExposedDropdownMenuBox(
                    expanded = typeExpanded,
                    onExpandedChange = { if (!isSaving) typeExpanded = !typeExpanded }
                ) {
                    OutlinedTextField(
                        value = BillFormatters.utilityDisplayName(form.utilityType),
                        onValueChange = {},
                        readOnly = true,
                        enabled = !isSaving,
                        label = { Text("Bill Type") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = typeExpanded,
                        onDismissRequest = { typeExpanded = false }
                    ) {
                        BillFormatters.UTILITY_TYPES.forEach { type ->
                            DropdownMenuItem(
                                text = { Text(BillFormatters.utilityDisplayName(type)) },
                                onClick = {
                                    onUtilityTypeSelected(type)
                                    typeExpanded = false
                                }
                            )
                        }
                    }
                }

                if (!form.isEditing) {
                    ExposedDropdownMenuBox(
                        expanded = streetExpanded,
                        onExpandedChange = { if (!isSaving) streetExpanded = !streetExpanded }
                    ) {
                        OutlinedTextField(
                            value = form.selectedStreet,
                            onValueChange = {},
                            readOnly = true,
                            enabled = !isSaving,
                            label = { Text("Street") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = streetExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = streetExpanded,
                            onDismissRequest = { streetExpanded = false }
                        ) {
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

                    ExposedDropdownMenuBox(
                        expanded = plotExpanded,
                        onExpandedChange = { if (!isSaving) plotExpanded = !plotExpanded }
                    ) {
                        val plotLabel = selectedPlot?.let {
                            val residentHint = it.residentName?.takeIf { n -> n.isNotBlank() }?.let { n -> " • $n" } ?: ""
                            "Plot ${it.plotNumber} (${it.dimensions})$residentHint"
                        } ?: "Select plot"
                        OutlinedTextField(
                            value = plotLabel,
                            onValueChange = {},
                            readOnly = true,
                            enabled = !isSaving,
                            isError = form.plotError != null,
                            supportingText = form.plotError?.let { { Text(it) } },
                            label = { Text("Plot") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = plotExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = plotExpanded,
                            onDismissRequest = { plotExpanded = false }
                        ) {
                            plotsOnStreet.forEach { plot ->
                                val residentHint = plot.residentName?.takeIf { n -> n.isNotBlank() }?.let { n -> " • $n" } ?: ""
                                DropdownMenuItem(
                                    text = { Text("Plot ${plot.plotNumber} (${plot.dimensions})$residentHint") },
                                    onClick = {
                                        plot.id?.let(onPlotSelected)
                                        plotExpanded = false
                                    }
                                )
                            }
                        }
                    }
                } else {
                    ExposedDropdownMenuBox(
                        expanded = statusExpanded,
                        onExpandedChange = { if (!isSaving) statusExpanded = !statusExpanded }
                    ) {
                        OutlinedTextField(
                            value = form.status,
                            onValueChange = {},
                            readOnly = true,
                            enabled = !isSaving,
                            label = { Text("Status") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = statusExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = statusExpanded,
                            onDismissRequest = { statusExpanded = false }
                        ) {
                            BillFormatters.BILL_STATUSES.forEach { status ->
                                DropdownMenuItem(
                                    text = { Text(status) },
                                    onClick = {
                                        onStatusSelected(status)
                                        statusExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = form.amountText,
                    onValueChange = onAmountChanged,
                    label = { Text("Amount (PKR)") },
                    isError = form.amountError != null,
                    supportingText = form.amountError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )

                form.anomalyWarning?.let { alert ->
                    BillAnomalyBanner(alert = alert)
                }

                OutlinedTextField(
                    value = form.billingMonth,
                    onValueChange = onMonthChanged,
                    label = { Text("Billing Month (YYYY-MM)") },
                    isError = form.monthError != null,
                    supportingText = form.monthError?.let { { Text(it) } },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )

                BillDueDatePickerField(
                    dueDateMillis = form.dueDateMillis,
                    enabled = !isSaving,
                    onDateSelected = onDueDateSelected
                )

                OutlinedTextField(
                    value = form.notes,
                    onValueChange = onNotesChanged,
                    label = { Text("Note (optional)") },
                    enabled = !isSaving,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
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
                        text = if (form.isEditing) "Save Changes" else "Create Bill",
                        isLoading = isSaving,
                        onClick = onSubmit,
                        enabled = !isSaving,
                        buttonHeight = 48.dp
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BulkBillFormDialog(
    form: BulkBillFormState,
    streets: List<String>,
    allPlots: List<Plot>,
    isSaving: Boolean,
    onUtilityTypeSelected: (String) -> Unit,
    onScopeSelected: (BulkBillScope) -> Unit,
    onStreetSelected: (String) -> Unit,
    onOccupiedOnlyChanged: (Boolean) -> Unit,
    onAmountChanged: (String) -> Unit,
    onMonthChanged: (String) -> Unit,
    onDueDateSelected: (Long) -> Unit,
    onNotesChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    var typeExpanded by remember { mutableStateOf(false) }
    var streetExpanded by remember { mutableStateOf(false) }

    val targetPlots = remember(allPlots, form.scope, form.selectedStreet, form.occupiedPlotsOnly) {
        AdminBillsViewModel.resolveBulkTargetPlots(allPlots, form)
    }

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
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Bulk Create Bills",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = "${targetPlots.size} plots",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ExposedDropdownMenuBox(
                    expanded = typeExpanded,
                    onExpandedChange = { if (!isSaving) typeExpanded = !typeExpanded }
                ) {
                    OutlinedTextField(
                        value = BillFormatters.utilityDisplayName(form.utilityType),
                        onValueChange = {},
                        readOnly = true,
                        enabled = !isSaving,
                        label = { Text("Bill Type") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = typeExpanded,
                        onDismissRequest = { typeExpanded = false }
                    ) {
                        BillFormatters.UTILITY_TYPES.forEach { type ->
                            DropdownMenuItem(
                                text = { Text(BillFormatters.utilityDisplayName(type)) },
                                onClick = {
                                    onUtilityTypeSelected(type)
                                    typeExpanded = false
                                }
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = form.scope == BulkBillScope.ALL_PLOTS,
                        onClick = { if (!isSaving) onScopeSelected(BulkBillScope.ALL_PLOTS) },
                        label = { Text("All Plots") }
                    )
                    FilterChip(
                        selected = form.scope == BulkBillScope.CHOSEN_STREET,
                        onClick = { if (!isSaving) onScopeSelected(BulkBillScope.CHOSEN_STREET) },
                        label = { Text("Chosen Street") }
                    )
                }

                if (form.scope == BulkBillScope.CHOSEN_STREET) {
                    ExposedDropdownMenuBox(
                        expanded = streetExpanded,
                        onExpandedChange = { if (!isSaving) streetExpanded = !streetExpanded }
                    ) {
                        OutlinedTextField(
                            value = form.selectedStreet,
                            onValueChange = {},
                            readOnly = true,
                            enabled = !isSaving,
                            label = { Text("Target Street") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = streetExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = streetExpanded,
                            onDismissRequest = { streetExpanded = false }
                        ) {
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
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Occupied plots only",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    KbSquashSwitch(
                        checked = form.occupiedPlotsOnly,
                        onCheckedChange = { if (!isSaving) onOccupiedOnlyChanged(it) },
                        enabled = !isSaving
                    )
                }

                Text(
                    text = form.targetError ?: "Target: ${targetPlots.size} plots",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (form.targetError != null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )

                OutlinedTextField(
                    value = form.amountText,
                    onValueChange = onAmountChanged,
                    label = { Text("Amount per Plot (PKR)") },
                    isError = form.amountError != null,
                    supportingText = form.amountError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = form.billingMonth,
                    onValueChange = onMonthChanged,
                    label = { Text("Billing Month (YYYY-MM)") },
                    isError = form.monthError != null,
                    supportingText = form.monthError?.let { { Text(it) } },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )

                BillDueDatePickerField(
                    dueDateMillis = form.dueDateMillis,
                    enabled = !isSaving,
                    onDateSelected = onDueDateSelected
                )

                OutlinedTextField(
                    value = form.notes,
                    onValueChange = onNotesChanged,
                    label = { Text("Note (optional)") },
                    enabled = !isSaving,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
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
                        text = "Create (${targetPlots.size})",
                        isLoading = isSaving,
                        onClick = onSubmit,
                        enabled = !isSaving,
                        buttonHeight = 48.dp
                    )
                }
            }
        }
    }
}
