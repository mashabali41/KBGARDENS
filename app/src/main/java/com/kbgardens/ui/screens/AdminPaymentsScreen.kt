package com.kbgardens.ui.screens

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.kbgardens.data.model.Payment
import com.kbgardens.data.model.User
import com.kbgardens.ui.bills.BillFormatters
import com.kbgardens.ui.payments.AdminPaymentsUiState
import com.kbgardens.ui.payments.AdminPaymentsViewModel
import com.kbgardens.ui.payments.PaymentFormatters

/**
 * Admin payment verification queue and ledger: inspect uploaded receipts,
 * Approve (marks linked bill PAID & issues receipt #) or Reject (reverts bill UNPAID with reason).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminPaymentsScreen(
    currentUser: User?,
    onOpenPaymentSettings: () -> Unit,
    onNavigateBack: () -> Unit,
    paymentsViewModel: AdminPaymentsViewModel = viewModel()
) {
    val uiState by paymentsViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var lastSnackbarError by remember { mutableStateOf(false) }
    var fullScreenReceiptUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        paymentsViewModel.snackbarEvents.collect { event ->
            lastSnackbarError = event.isError
            snackbarHostState.showSnackbar(
                message = event.message,
                duration = SnackbarDuration.Short
            )
        }
    }

    fullScreenReceiptUrl?.let { url ->
        ReceiptImagePreviewDialog(
            imageUrl = url,
            title = "Payment Receipt Preview",
            onDismiss = { fullScreenReceiptUrl = null }
        )
    }

    val inspectingPayment = uiState.allPayments.firstOrNull {
        it.id == uiState.inspectingPaymentId
    }
    if (inspectingPayment != null) {
        AdminPaymentReviewDialog(
            payment = inspectingPayment,
            showRejectDialog = uiState.showRejectDialog,
            rejectReason = uiState.rejectReason,
            rejectReasonError = uiState.rejectReasonError,
            isProcessing = uiState.isProcessing,
            onExpandReceipt = { url -> fullScreenReceiptUrl = url },
            onApprove = { paymentsViewModel.approvePayment(inspectingPayment, currentUser) },
            onOpenReject = paymentsViewModel::openRejectPrompt,
            onCancelReject = paymentsViewModel::dismissRejectPrompt,
            onRejectReasonChanged = paymentsViewModel::onRejectReasonChanged,
            onConfirmReject = { paymentsViewModel.confirmRejectPayment(inspectingPayment, currentUser) },
            onDownloadPdf = { paymentsViewModel.downloadReceipt(inspectingPayment) },
            onSharePdf = { paymentsViewModel.shareReceipt(inspectingPayment) },
            onDismiss = paymentsViewModel::dismissPaymentPreview
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Payments & Verification") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenPaymentSettings) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Payment Account Settings"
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
        snackbarHost = {
            KbToastSnackbarHost(hostState = snackbarHostState, isError = lastSnackbarError)
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .kb3dTilt(maxTiltDeg = 4.5f),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val pendingSubmitters = remember(uiState.allPayments) {
                            uiState.allPayments
                                .filter { it.status == Payment.STATUS_PENDING }
                                .mapNotNull { it.residentName?.takeIf { n -> n.isNotBlank() } }
                                .distinct()
                                .map { KbAvatarEntry(label = it) }
                        }
                        if (pendingSubmitters.isNotEmpty()) {
                            KbAvatarGroup(
                                entries = pendingSubmitters,
                                totalCount = pendingSubmitters.size,
                                maxVisible = 3,
                                avatarSize = 32.dp,
                                overlap = 9.dp
                            )
                        }
                        Column {
                            Text(
                                text = "Pending Queue",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            KbNumberPopInt(
                                count = uiState.pendingCount,
                                suffix = " awaiting review",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "Verified Collections",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        KbNumberPopAmount(
                            amount = uiState.approvedTotalPkr,
                            formatAmount = BillFormatters::formatPkr,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            KbExpandableSearchBar(
                query = uiState.searchQuery,
                onQueryChange = paymentsViewModel::onSearchQueryChanged,
                placeholder = "Search resident, plot, TID, or receipt #",
                collapsedLabel = "Search payments...",
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            val approvedCount = uiState.allPayments.count { PaymentFormatters.isSettled(it) }
            val rejectedCount = uiState.allPayments.count {
                it.status == Payment.STATUS_REJECTED || it.status == Payment.STATUS_FAILED
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    Payment.STATUS_PENDING to "Pending (${uiState.pendingCount})",
                    Payment.STATUS_APPROVED to "Approved ($approvedCount)",
                    Payment.STATUS_REJECTED to "Rejected ($rejectedCount)",
                    AdminPaymentsUiState.FILTER_ALL to "All (${uiState.allPayments.size})"
                ).forEach { (status, label) ->
                    FilterChip(
                        selected = uiState.statusFilter == status,
                        onClick = { paymentsViewModel.onStatusFilterSelected(status) },
                        label = { Text(label) }
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = paymentsViewModel::refresh,
                modifier = Modifier.weight(1f)
            ) {
                KbSkeletonHandoff(
                    isLoading = uiState.isLoading,
                    skeleton = { ShimmerListPlaceholder(itemCount = 4, cardHeight = 148.dp) }
                ) {
                    when {
                        uiState.loadError != null && uiState.allPayments.isEmpty() -> {
                            KbErrorState(
                                message = uiState.loadError.orEmpty(),
                                onRetry = paymentsViewModel::refresh
                            )
                        }
                        uiState.filteredPayments.isEmpty() -> {
                            KbEmptyState(
                                icon = Icons.Default.Payments,
                                title = if (uiState.statusFilter == Payment.STATUS_PENDING) {
                                    "No pending payment receipts"
                                } else {
                                    "No payments match this filter"
                                },
                                message = "Resident payment submissions appear here automatically for review."
                            )
                        }
                        else -> {
                            val (tiltState, scrollTilt) = rememberKbScrollTiltState()
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .nestedScroll(tiltState.connection),
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(
                                    items = uiState.filteredPayments,
                                    key = { it.id ?: "${it.billId}_${it.submittedAt}" }
                                ) { payment ->
                                    val isSettled = PaymentFormatters.isSettled(payment)
                                    PaymentSummaryCard(
                                        payment = payment,
                                        showResidentAndPlot = true,
                                        modifier = Modifier.kbVelocityTilt(scrollTilt),
                                        onClick = { paymentsViewModel.openPaymentPreview(payment) },
                                        onPreviewReceiptImage = { url -> fullScreenReceiptUrl = url },
                                        onDownloadPdf = if (isSettled) {
                                            { paymentsViewModel.downloadReceipt(payment) }
                                        } else null,
                                        onSharePdf = if (isSettled) {
                                            { paymentsViewModel.shareReceipt(payment) }
                                        } else null,
                                        actions = if (payment.status == Payment.STATUS_PENDING) {
                                            {
                                                OutlinedButton(onClick = { paymentsViewModel.openPaymentPreview(payment) }) {
                                                    Text("Review Receipt")
                                                }
                                            }
                                        } else null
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdminPaymentReviewDialog(
    payment: Payment,
    showRejectDialog: Boolean,
    rejectReason: String,
    rejectReasonError: String?,
    isProcessing: Boolean,
    onExpandReceipt: (String) -> Unit,
    onApprove: () -> Unit,
    onOpenReject: () -> Unit,
    onCancelReject: () -> Unit,
    onRejectReasonChanged: (String) -> Unit,
    onConfirmReject: () -> Unit,
    onDownloadPdf: () -> Unit,
    onSharePdf: () -> Unit,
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
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = PaymentFormatters.formatBillLabel(payment),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "${payment.residentName ?: "Resident"} • ${PaymentFormatters.formatPlotDisplay(payment)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                PaymentStatusBadge(status = payment.status)
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Amount",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = BillFormatters.formatPkr(payment.amountPkr),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = PaymentFormatters.methodDisplayName(payment.method),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                Text(
                    text = "Transaction ID: ${payment.referenceNumber ?: "—"}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = "Submitted: ${PaymentFormatters.formatDateTimeLocal(payment.submittedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!payment.receiptUrl.isNullOrBlank()) {
                    Text(
                        text = "Uploaded Receipt (tap to enlarge)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AsyncImage(
                        model = payment.receiptUrl,
                        contentDescription = "Receipt image",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .clickable { onExpandReceipt(payment.receiptUrl.orEmpty()) }
                    )
                }

                if (payment.status == Payment.STATUS_REJECTED && !payment.rejectionReason.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Rejection Reason: ${payment.rejectionReason}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (PaymentFormatters.isSettled(payment)) {
                    Text(
                        text = "Receipt #: ${PaymentFormatters.resolveReceiptNumber(payment)}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = onDownloadPdf, modifier = Modifier.weight(1f)) {
                            Text("Download PDF")
                        }
                        OutlinedButton(onClick = onSharePdf, modifier = Modifier.weight(1f)) {
                            Text("Share PDF")
                        }
                    }
                }

                if (showRejectDialog && payment.status == Payment.STATUS_PENDING) {
                    HorizontalDivider()
                    OutlinedTextField(
                        value = rejectReason,
                        onValueChange = onRejectReasonChanged,
                        label = { Text("Rejection Reason") },
                        placeholder = { Text("e.g. Receipt image unclear or TID mismatch") },
                        isError = rejectReasonError != null,
                        supportingText = rejectReasonError?.let { { Text(it) } },
                        minLines = 2,
                        maxLines = 4,
                        enabled = !isProcessing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .kbErrorShake(rejectReasonError)
                    )
                }
            }

            HorizontalDivider()

            when {
                payment.status != Payment.STATUS_PENDING -> {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Close")
                    }
                }
                showRejectDialog -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onCancelReject,
                            enabled = !isProcessing,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Back")
                        }
                        Box(modifier = Modifier.weight(1.7f)) {
                            KbHoldToConfirmButton(
                                label = if (isProcessing) "Rejecting..." else "Confirm Reject",
                                holdHint = "Hold to reject receipt",
                                onConfirmed = onConfirmReject,
                                enabled = !isProcessing
                            )
                        }
                    }
                }
                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onOpenReject,
                            enabled = !isProcessing,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reject")
                        }
                        Box(modifier = Modifier.weight(1.4f)) {
                            KbMorphingProgressButton(
                                text = "Approve",
                                isLoading = isProcessing,
                                onClick = onApprove,
                                enabled = !isProcessing,
                                icon = Icons.Default.Check,
                                buttonHeight = 46.dp
                            )
                        }
                    }
                }
            }
        }
    }
}
