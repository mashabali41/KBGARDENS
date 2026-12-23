package com.kbgardens.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.kbgardens.R
import com.kbgardens.data.model.Bill
import com.kbgardens.ui.bills.BillFormatters
import com.kbgardens.ui.bills.ResidentBillsViewModel
import com.kbgardens.ui.payments.PaymentFormatters
import com.kbgardens.ui.payments.ResidentPaymentsViewModel
import com.kbgardens.ui.settings.kbString

/**
 * Resident Bills screen with live Unpaid / Pending / Paid tabs, shimmer loading,
 * pull-to-refresh, swipe actions on bill cards, and PDF receipt / payment history access.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResidentBillsScreen(
    residentBillsViewModel: ResidentBillsViewModel,
    residentPaymentsViewModel: ResidentPaymentsViewModel,
    onOpenBillDetail: (String) -> Unit,
    onPayNow: (String) -> Unit,
    onOpenPaymentHistory: () -> Unit,
    onNavigateBack: (() -> Unit)? = null
) {
    val uiState by residentBillsViewModel.uiState.collectAsStateWithLifecycle()
    val paymentsUiState by residentPaymentsViewModel.uiState.collectAsStateWithLifecycle()
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    var lastSnackbarError by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        residentPaymentsViewModel.snackbarEvents.collect { event ->
            lastSnackbarError = event.isError
            snackbarHostState.showSnackbar(
                message = event.message,
                duration = SnackbarDuration.Short
            )
        }
    }

    val tabTitles = listOf(
        "Unpaid (${uiState.unpaidBills.size})",
        "Pending (${uiState.pendingBills.size})",
        "Paid (${uiState.paidBills.size})"
    )

    val displayedBills = when (selectedTabIndex) {
        0 -> uiState.unpaidBills
        1 -> uiState.pendingBills
        else -> uiState.paidBills
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(kbString(R.string.my_utility_bills)) },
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
                    IconButton(onClick = onOpenPaymentHistory) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = kbString(R.string.payment_history_title)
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
            KbSegmentedTabRow(
                tabs = tabTitles,
                selectedIndex = selectedTabIndex,
                onSelectTab = { selectedTabIndex = it }
            )

            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = {
                    residentBillsViewModel.refresh()
                    residentPaymentsViewModel.refresh()
                },
                modifier = Modifier.weight(1f)
            ) {
                KbSkeletonHandoff(
                    isLoading = uiState.isLoading,
                    skeleton = { ShimmerListPlaceholder(itemCount = 4, cardHeight = 132.dp) }
                ) {
                    when {
                        uiState.plotId.isNullOrBlank() -> {
                            KbEmptyState(
                                icon = Icons.AutoMirrored.Filled.ReceiptLong,
                                title = kbString(R.string.my_utility_bills),
                                message = kbString(R.string.no_plot_assigned)
                            )
                        }
                        uiState.errorMessage != null -> {
                            KbErrorState(
                                message = uiState.errorMessage.orEmpty(),
                                onRetry = {
                                    residentBillsViewModel.refresh()
                                    residentPaymentsViewModel.refresh()
                                }
                            )
                        }
                        displayedBills.isEmpty() -> {
                            val emptyLabel = when (selectedTabIndex) {
                                0 -> kbString(R.string.empty_unpaid_bills)
                                1 -> kbString(R.string.empty_pending_bills)
                                else -> kbString(R.string.empty_paid_bills)
                            }
                            KbEmptyState(
                                icon = Icons.AutoMirrored.Filled.ReceiptLong,
                                title = tabTitles[selectedTabIndex],
                                message = emptyLabel
                            )
                        }
                        else -> {
                            val (tiltState, scrollTilt) = rememberKbScrollTiltState()
                            Column(modifier = Modifier.fillMaxSize()) {
                                if (selectedTabIndex == 0 && uiState.summary.totalDuePkr > 0.0) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                        shape = MaterialTheme.shapes.medium,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${kbString(R.string.total_due)}: ${BillFormatters.formatPkr(uiState.summary.totalDuePkr)}",
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                            if (uiState.summary.overdueCount > 0) {
                                                val (warnContainer, onWarnContainer, _) = warningColors()
                                                Surface(
                                                    color = warnContainer,
                                                    shape = MaterialTheme.shapes.small
                                                ) {
                                                    Text(
                                                        text = "${uiState.summary.overdueCount} ${kbString(R.string.overdue)}",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = onWarnContainer,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = kbString(R.string.swipe_hint_resident),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .nestedScroll(tiltState.connection),
                                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(
                                        items = displayedBills,
                                        key = { it.id ?: "${it.utilityType}_${it.dueDate}_${it.createdAt}" }
                                    ) { bill ->
                                        val approvedPayment = if (bill.status == Bill.STATUS_PAID) {
                                            PaymentFormatters.approvedPaymentForBill(paymentsUiState.allPayments, bill.id)
                                        } else null
                                        val rejectedPayment = PaymentFormatters.latestRejectedPaymentForBill(
                                            paymentsUiState.allPayments,
                                            bill
                                        )

                                        val startLabel = when {
                                            bill.status == Bill.STATUS_UNPAID -> kbString(R.string.pay_now)
                                            approvedPayment != null -> kbString(R.string.pdf_receipt)
                                            else -> "Details"
                                        }
                                        val startIcon = when {
                                            bill.status == Bill.STATUS_UNPAID -> Icons.Default.Payment
                                            approvedPayment != null -> Icons.Default.Download
                                            else -> Icons.Default.Info
                                        }

                                        SwipeableBillCard(
                                            startToEndLabel = startLabel,
                                            startToEndIcon = startIcon,
                                            onSwipeStartToEnd = {
                                                when {
                                                    bill.status == Bill.STATUS_UNPAID -> bill.id?.let(onPayNow)
                                                    approvedPayment != null -> residentPaymentsViewModel.downloadPdfReceipt(approvedPayment)
                                                    else -> bill.id?.let(onOpenBillDetail)
                                                }
                                            },
                                            endToStartLabel = "Details",
                                            endToStartIcon = Icons.Default.Info,
                                            onSwipeEndToStart = { bill.id?.let(onOpenBillDetail) }
                                        ) {
                                            BillSummaryCard(
                                                bill = bill,
                                                showPlotLocation = false,
                                                anomalyAlert = bill.id?.let(uiState.anomalyAlerts::get),
                                                modifier = Modifier.kbVelocityTilt(scrollTilt),
                                                onClick = { bill.id?.let(onOpenBillDetail) },
                                                actions = when {
                                                    bill.status == Bill.STATUS_UNPAID -> {
                                                        {
                                                            Button(
                                                                onClick = { bill.id?.let(onPayNow) },
                                                                modifier = Modifier
                                                                    .defaultMinSize(minHeight = 48.dp)
                                                                    .kbMagnetic()
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Default.Payment,
                                                                    contentDescription = null,
                                                                    modifier = Modifier.size(16.dp)
                                                                )
                                                                Spacer(modifier = Modifier.width(6.dp))
                                                                Text(
                                                                    if (rejectedPayment != null) {
                                                                        kbString(R.string.resubmit)
                                                                    } else {
                                                                        kbString(R.string.pay_now)
                                                                    }
                                                                )
                                                            }
                                                        }
                                                    }
                                                    approvedPayment != null -> {
                                                        {
                                                            OutlinedButton(
                                                                onClick = {
                                                                    residentPaymentsViewModel.downloadPdfReceipt(approvedPayment)
                                                                },
                                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Default.Download,
                                                                    contentDescription = null,
                                                                    modifier = Modifier.size(16.dp)
                                                                )
                                                                Spacer(modifier = Modifier.width(6.dp))
                                                                Text(kbString(R.string.pdf_receipt))
                                                            }
                                                        }
                                                    }
                                                    else -> null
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
}
