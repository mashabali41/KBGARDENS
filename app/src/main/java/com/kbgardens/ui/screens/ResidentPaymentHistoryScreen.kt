package com.kbgardens.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kbgardens.data.model.Payment
import com.kbgardens.ui.bills.BillFormatters
import com.kbgardens.ui.payments.PaymentFormatters
import com.kbgardens.ui.payments.ResidentPaymentsUiState
import com.kbgardens.ui.payments.ResidentPaymentsViewModel

/**
 * Resident payment history screen displaying all submitted payments, rejection reasons,
 * receipt previews, and Download / Share / Open PDF receipts for approved payments.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResidentPaymentHistoryScreen(
    residentPaymentsViewModel: ResidentPaymentsViewModel,
    onNavigateBack: () -> Unit
) {
    val uiState by residentPaymentsViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var lastSnackbarError by remember { mutableStateOf(false) }
    var previewReceiptUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        residentPaymentsViewModel.snackbarEvents.collect { event ->
            lastSnackbarError = event.isError
            snackbarHostState.showSnackbar(
                message = event.message,
                duration = SnackbarDuration.Short
            )
        }
    }

    previewReceiptUrl?.let { url ->
        ReceiptImagePreviewDialog(
            imageUrl = url,
            title = "Uploaded Payment Receipt",
            onDismiss = { previewReceiptUrl = null }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Payment History") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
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
                            text = "Total Verified Paid",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = BillFormatters.formatPkr(uiState.summary.totalApprovedPkr),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "${uiState.summary.approvedCount} approved",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "${uiState.summary.pendingCount} pending • ${uiState.summary.rejectedCount} rejected",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(ResidentPaymentsUiState.FILTER_ALL)
                    .plus(PaymentFormatters.PAYMENT_STATUSES)
                    .forEach { status ->
                        val count = if (status == ResidentPaymentsUiState.FILTER_ALL) {
                            uiState.allPayments.size
                        } else {
                            uiState.allPayments.count { it.status.equals(status, ignoreCase = true) }
                        }
                        FilterChip(
                            selected = uiState.historyStatusFilter == status,
                            onClick = { residentPaymentsViewModel.onHistoryStatusFilterSelected(status) },
                            label = {
                                Text(
                                    if (status == ResidentPaymentsUiState.FILTER_ALL) {
                                        "All ($count)"
                                    } else {
                                        "$status ($count)"
                                    }
                                )
                            }
                        )
                    }
            }

            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = residentPaymentsViewModel::refresh,
                modifier = Modifier.weight(1f)
            ) {
                KbSkeletonHandoff(
                    isLoading = uiState.isLoading,
                    skeleton = { ShimmerListPlaceholder(itemCount = 4, cardHeight = 136.dp) }
                ) {
                    when {
                        uiState.errorMessage != null -> {
                            KbErrorState(
                                message = uiState.errorMessage.orEmpty(),
                                onRetry = residentPaymentsViewModel::refresh
                            )
                        }
                        uiState.filteredPayments.isEmpty() -> {
                            KbEmptyState(
                                icon = Icons.Default.History,
                                title = "Payment History",
                                message = if (uiState.historyStatusFilter == ResidentPaymentsUiState.FILTER_ALL) {
                                    "No payment submissions yet. Tap \"Pay Now\" on an unpaid bill to submit one."
                                } else {
                                    "No ${uiState.historyStatusFilter} payments."
                                }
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
                                        showResidentAndPlot = false,
                                        modifier = Modifier.kbVelocityTilt(scrollTilt),
                                        onPreviewReceiptImage = { url -> previewReceiptUrl = url },
                                        onDownloadPdf = if (isSettled) {
                                            { residentPaymentsViewModel.downloadPdfReceipt(payment) }
                                        } else null,
                                        onSharePdf = if (isSettled) {
                                            { residentPaymentsViewModel.sharePdfReceipt(payment) }
                                        } else null,
                                        actions = if (isSettled) {
                                            {
                                                TextButton(
                                                    onClick = { residentPaymentsViewModel.openPdfReceipt(payment) }
                                                ) {
                                                    Text("Open PDF")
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
