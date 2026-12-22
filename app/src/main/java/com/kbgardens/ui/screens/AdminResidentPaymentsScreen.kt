package com.kbgardens.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kbgardens.data.model.Payment
import com.kbgardens.data.model.User
import com.kbgardens.ui.bills.BillFormatters
import com.kbgardens.ui.payments.AdminPaymentsUiState
import com.kbgardens.ui.payments.AdminPaymentsViewModel
import com.kbgardens.ui.payments.PaymentFormatters
import com.kbgardens.ui.payments.ResidentPaymentsViewModel

/**
 * Admin per-resident payment history screen launched from Residents Management.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminResidentPaymentsScreen(
    residentUid: String,
    plotId: String,
    residentName: String,
    currentAdmin: User?,
    onNavigateBack: () -> Unit,
    paymentsViewModel: AdminPaymentsViewModel = viewModel()
) {
    val uiState by paymentsViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var lastSnackbarError by remember { mutableStateOf(false) }
    var statusFilter by rememberSaveable { mutableStateOf(AdminPaymentsUiState.FILTER_ALL) }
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

    val residentPayments = remember(uiState.allPayments, residentUid, plotId) {
        uiState.allPayments.filter { payment ->
            (plotId.isNotBlank() && payment.plotId == plotId) ||
                (residentUid.isNotBlank() && payment.residentUid == residentUid)
        }.sortedByDescending { it.submittedAt }
    }

    val filteredPayments = remember(residentPayments, statusFilter) {
        residentPayments.filter { payment ->
            statusFilter == AdminPaymentsUiState.FILTER_ALL ||
                payment.status.equals(statusFilter, ignoreCase = true)
        }
    }

    val summary = remember(residentPayments) {
        ResidentPaymentsViewModel.computeSummary(residentPayments)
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
            onApprove = { paymentsViewModel.approvePayment(inspectingPayment, currentAdmin) },
            onOpenReject = paymentsViewModel::openRejectPrompt,
            onCancelReject = paymentsViewModel::dismissRejectPrompt,
            onRejectReasonChanged = paymentsViewModel::onRejectReasonChanged,
            onConfirmReject = { paymentsViewModel.confirmRejectPayment(inspectingPayment, currentAdmin) },
            onDownloadPdf = { paymentsViewModel.downloadReceipt(inspectingPayment) },
            onSharePdf = { paymentsViewModel.shareReceipt(inspectingPayment) },
            onDismiss = paymentsViewModel::dismissPaymentPreview
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(residentName.ifBlank { "Resident Payment History" })
                        if (plotId.isNotBlank()) {
                            Text(
                                text = "Plot: $plotId",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Residents"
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
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Total Paid",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = BillFormatters.formatPkr(summary.totalApprovedPkr),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = "${summary.approvedCount} approved • ${summary.pendingCount} pending • ${summary.rejectedCount} rejected",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    AdminPaymentsUiState.FILTER_ALL to "All (${residentPayments.size})",
                    Payment.STATUS_PENDING to "Pending (${summary.pendingCount})",
                    Payment.STATUS_APPROVED to "Approved (${summary.approvedCount})",
                    Payment.STATUS_REJECTED to "Rejected (${summary.rejectedCount})"
                ).forEach { (status, label) ->
                    FilterChip(
                        selected = statusFilter == status,
                        onClick = { statusFilter = status },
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
                    skeleton = { ShimmerListPlaceholder(itemCount = 4, cardHeight = 136.dp) }
                ) {
                    if (filteredPayments.isEmpty()) {
                        KbEmptyState(
                            icon = Icons.Default.Payments,
                            title = "No payment submissions",
                            message = "No payment submissions recorded for this resident under the current filter."
                        )
                    } else {
                        val (tiltState, scrollTilt) = rememberKbScrollTiltState()
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(tiltState.connection),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(
                                items = filteredPayments,
                                key = { it.id ?: "${it.billId}_${it.submittedAt}" }
                            ) { payment ->
                                val isSettled = PaymentFormatters.isSettled(payment)
                                PaymentSummaryCard(
                                    payment = payment,
                                    showResidentAndPlot = false,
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
                                                Text("Review")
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
