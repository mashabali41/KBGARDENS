package com.kbgardens.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kbgardens.data.model.Plot
import com.kbgardens.ui.admin.AdminResidentsViewModel
import com.kbgardens.ui.admin.ResidentFormState
import com.kbgardens.ui.admin.ResidentListItem

/**
 * Admin screen for searching, adding, editing, and deactivating KB Gardens residents.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminResidentsScreen(
    onNavigateBack: () -> Unit,
    onOpenResidentPayments: (ResidentListItem) -> Unit = {},
    residentsViewModel: AdminResidentsViewModel = viewModel()
) {
    val uiState by residentsViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var lastSnackbarWasError by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        residentsViewModel.snackbarEvents.collect { event ->
            lastSnackbarWasError = event.isError
            snackbarHostState.showSnackbar(
                message = event.message,
                duration = SnackbarDuration.Short
            )
        }
    }

    if (uiState.showFormDialog) {
        ResidentFormDialog(
            formState = uiState.formState,
            streets = uiState.streets,
            allPlots = uiState.allPlots,
            isSaving = uiState.isSaving,
            onNameChanged = residentsViewModel::onFormNameChanged,
            onEmailChanged = residentsViewModel::onFormEmailChanged,
            onPhoneChanged = residentsViewModel::onFormPhoneChanged,
            onStreetSelected = residentsViewModel::onFormStreetSelected,
            onPlotSelected = residentsViewModel::onFormPlotSelected,
            onPasswordChanged = residentsViewModel::onFormPasswordChanged,
            onSubmit = residentsViewModel::submitResidentForm,
            onDismiss = residentsViewModel::dismissFormDialog
        )
    }

    uiState.residentPendingToggle?.let { item ->
        val willActivate = !item.user.isActive
        val displayName = item.user.name?.takeIf { it.isNotBlank() } ?: item.user.email.orEmpty()
        AlertDialog(
            onDismissRequest = residentsViewModel::dismissToggleDialog,
            title = {
                Text(if (willActivate) "Reactivate Resident" else "Deactivate Resident")
            },
            text = {
                Text(
                    if (willActivate) {
                        "Restore login access for $displayName?"
                    } else {
                        "Set active = false for $displayName? They will be blocked from signing in until reactivated."
                    }
                )
            },
            confirmButton = {
                if (!willActivate) {
                    KbHoldToConfirmButton(
                        label = "Deactivate",
                        holdHint = "Hold",
                        icon = Icons.Default.Block,
                        enabled = !uiState.isSaving,
                        onConfirmed = residentsViewModel::confirmToggleActive
                    )
                } else {
                    KbInlineLoadingButton(
                        text = "Reactivate",
                        isLoading = uiState.isSaving,
                        onClick = residentsViewModel::confirmToggleActive,
                        enabled = !uiState.isSaving
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = residentsViewModel::dismissToggleDialog,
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
                title = { Text("Residents") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Admin Home"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = residentsViewModel::loadResidentsAndPlots,
                        enabled = !uiState.isLoading
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh Residents"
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
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = residentsViewModel::openAddResidentForm,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(imageVector = Icons.Default.Add, contentDescription = "Add Resident")
            }
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = if (lastSnackbarWasError) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    contentColor = if (lastSnackbarWasError) {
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
            KbExpandableSearchBar(
                query = uiState.searchQuery,
                onQueryChange = residentsViewModel::onSearchQueryChanged,
                placeholder = "Search by name, street (St#1), or plot #",
                collapsedLabel = "Search residents...",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )

            val activeCount = uiState.allResidents.count { it.user.isActive }
            val inactiveCount = uiState.allResidents.size - activeCount
            Text(
                text = "${uiState.filteredResidents.size} shown • $activeCount active • $inactiveCount inactive",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Spacer(modifier = Modifier.height(8.dp))

            KbSkeletonHandoff(
                isLoading = uiState.isLoading,
                skeleton = { ShimmerListPlaceholder(itemCount = 4, cardHeight = 148.dp) },
                modifier = Modifier.weight(1f)
            ) {
                when {
                    uiState.loadError != null && uiState.allResidents.isEmpty() -> {
                        KbErrorState(
                            message = uiState.loadError.orEmpty(),
                            onRetry = residentsViewModel::loadResidentsAndPlots
                        )
                    }
                    uiState.filteredResidents.isEmpty() -> {
                        KbEmptyState(
                            icon = Icons.Default.People,
                            title = if (uiState.searchQuery.isBlank()) {
                                "No residents registered yet"
                            } else {
                                "No residents match \"${uiState.searchQuery}\""
                            },
                            message = if (uiState.searchQuery.isBlank()) {
                                "Tap + to add a resident and assign their plot."
                            } else {
                                "Try searching by resident name, street (e.g. St#1), or plot number."
                            },
                            actionLabel = if (uiState.searchQuery.isBlank()) "Add Resident" else null,
                            onAction = if (uiState.searchQuery.isBlank()) {
                                residentsViewModel::openAddResidentForm
                            } else null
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
                                items = uiState.filteredResidents,
                                key = { it.user.uid ?: it.user.email.orEmpty() }
                            ) { item ->
                                ResidentCard(
                                    item = item,
                                    modifier = Modifier.kbVelocityTilt(scrollTilt),
                                    onEdit = { residentsViewModel.openEditResidentForm(item) },
                                    onViewPayments = { onOpenResidentPayments(item) },
                                    onToggleActive = { residentsViewModel.requestToggleActive(item) }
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
private fun ResidentCard(
    item: ResidentListItem,
    modifier: Modifier = Modifier,
    onEdit: () -> Unit,
    onViewPayments: () -> Unit,
    onToggleActive: () -> Unit
) {
    val user = item.user
    val plot = item.plot
    val isActive = user.isActive

    val displayName = user.name?.takeIf { it.isNotBlank() } ?: "Unnamed Resident"
    val initials = displayName.trim()
        .split(Regex("\\s+"))
        .take(2)
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
        .joinToString("")
        .ifEmpty { "R" }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) {
                MaterialTheme.colorScheme.surface
            } else {
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) {
                MaterialTheme.colorScheme.outlineVariant
            } else {
                MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
                        color = if (isActive) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = initials,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                }
                            )
                        }
                    }
                    Column {
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = user.email.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    color = if (isActive) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = if (isActive) "Active" else "Inactive",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isActive) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (!user.phone.isNullOrBlank()) {
                Text(
                    text = "Phone: ${user.phone}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val plotText = if (plot != null) {
                "${plot.street} • Plot ${plot.plotNumber} (${plot.dimensions})"
            } else if (!user.plotId.isNullOrBlank()) {
                "Plot ID: ${user.plotId}"
            } else {
                "No plot assigned"
            }

            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = MaterialTheme.shapes.small
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Home,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = plotText,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onViewPayments) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Payments")
                }

                Spacer(modifier = Modifier.width(4.dp))

                OutlinedButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Edit")
                }

                Spacer(modifier = Modifier.width(4.dp))

                TextButton(
                    onClick = onToggleActive,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = if (isActive) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                ) {
                    Icon(
                        imageVector = if (isActive) Icons.Default.Block else Icons.Default.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isActive) "Deactivate" else "Reactivate")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ResidentFormDialog(
    formState: ResidentFormState,
    streets: List<String>,
    allPlots: List<Plot>,
    isSaving: Boolean,
    onNameChanged: (String) -> Unit,
    onEmailChanged: (String) -> Unit,
    onPhoneChanged: (String) -> Unit,
    onStreetSelected: (String) -> Unit,
    onPlotSelected: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    var streetMenuExpanded by remember { mutableStateOf(false) }
    var plotMenuExpanded by remember { mutableStateOf(false) }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }

    val plotsOnStreet = remember(allPlots, formState.selectedStreet) {
        AdminResidentsViewModel.plotsForStreet(allPlots, formState.selectedStreet)
    }
    val selectedPlot = remember(plotsOnStreet, formState.selectedPlotId) {
        plotsOnStreet.firstOrNull { it.id == formState.selectedPlotId }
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
                text = if (formState.isEditing) "Edit Resident" else "Add Resident",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = formState.name,
                    onValueChange = onNameChanged,
                    label = { Text("Full Name") },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                    isError = formState.nameError != null,
                    supportingText = formState.nameError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = formState.email,
                    onValueChange = onEmailChanged,
                    label = { Text("Email Address") },
                    leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                    isError = formState.emailError != null,
                    supportingText = formState.emailError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    enabled = !isSaving && !formState.isEditing,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = formState.phone,
                    onValueChange = onPhoneChanged,
                    label = { Text("Phone Number") },
                    leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                    isError = formState.phoneError != null,
                    supportingText = formState.phoneError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )

                ExposedDropdownMenuBox(
                    expanded = streetMenuExpanded,
                    onExpandedChange = {
                        if (!isSaving) streetMenuExpanded = !streetMenuExpanded
                    }
                ) {
                    OutlinedTextField(
                        value = formState.selectedStreet,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Street") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = streetMenuExpanded)
                        },
                        enabled = !isSaving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = streetMenuExpanded,
                        onDismissRequest = { streetMenuExpanded = false }
                    ) {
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

                ExposedDropdownMenuBox(
                    expanded = plotMenuExpanded,
                    onExpandedChange = {
                        if (!isSaving) plotMenuExpanded = !plotMenuExpanded
                    }
                ) {
                    val plotLabel = when {
                        selectedPlot != null -> {
                            val occupied = !AdminResidentsViewModel.isPlotSelectable(
                                selectedPlot,
                                formState.editingUid
                            )
                            val tag = if (occupied) "Occupied" else "Available"
                            "Plot ${selectedPlot.plotNumber} (${selectedPlot.dimensions}) • $tag"
                        }
                        plotsOnStreet.isEmpty() -> "No plots seeded for ${formState.selectedStreet}"
                        else -> "Select plot number"
                    }

                    OutlinedTextField(
                        value = plotLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Plot Number") },
                        isError = formState.plotError != null,
                        supportingText = formState.plotError?.let { { Text(it) } },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = plotMenuExpanded)
                        },
                        enabled = !isSaving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = plotMenuExpanded,
                        onDismissRequest = { plotMenuExpanded = false }
                    ) {
                        plotsOnStreet.forEach { plot ->
                            val selectable = AdminResidentsViewModel.isPlotSelectable(
                                plot,
                                formState.editingUid
                            )
                            val label = if (selectable) {
                                "Plot ${plot.plotNumber} (${plot.dimensions}) • Available"
                            } else {
                                "Plot ${plot.plotNumber} (${plot.dimensions}) • Occupied"
                            }
                            DropdownMenuItem(
                                text = { Text(label) },
                                enabled = selectable,
                                onClick = {
                                    plot.id?.let(onPlotSelected)
                                    plotMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                if (!formState.isEditing) {
                    OutlinedTextField(
                        value = formState.temporaryPassword,
                        onValueChange = onPasswordChanged,
                        label = { Text("Temporary Password (min. 8 chars)") },
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) {
                                        Icons.Default.VisibilityOff
                                    } else {
                                        Icons.Default.Visibility
                                    },
                                    contentDescription = if (passwordVisible) {
                                        "Hide password"
                                    } else {
                                        "Show password"
                                    }
                                )
                            }
                        },
                        visualTransformation = if (passwordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        isError = formState.passwordError != null,
                        supportingText = formState.passwordError?.let { { Text(it) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier.fillMaxWidth()
                    )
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
                    enabled = !isSaving,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Box(modifier = Modifier.weight(1.5f)) {
                    KbMorphingProgressButton(
                        text = if (formState.isEditing) "Save Changes" else "Create Resident",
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
