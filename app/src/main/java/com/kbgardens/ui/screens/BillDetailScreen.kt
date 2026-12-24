package com.kbgardens.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kbgardens.data.model.Bill
import com.kbgardens.data.model.Payment
import com.kbgardens.ui.bills.BillFormatters
import com.kbgardens.ui.bills.ResidentBillsViewModel
import com.kbgardens.ui.payments.PaymentFormatters
import com.kbgardens.ui.payments.ResidentPaymentsViewModel
import kotlinx.coroutines.launch

/**
 * Detailed view of a single utility bill for a KB Gardens resident, including
 * "Pay Now", pending payment verification status, rejection feedback, and PDF receipt export.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillDetailScreen(
    billId: String,
    residentBillsViewModel: ResidentBillsViewModel,
    residentPaymentsViewModel: ResidentPaymentsViewModel,
    onPayNow: (String) -> Unit,
    onNavigateBack: () -> Unit
) {
    val uiState by residentBillsViewModel.uiState.collectAsStateWithLifecycle()
    val paymentsUiState by residentPaymentsViewModel.uiState.collectAsStateWithLifecycle()
    val bill = uiState.allBills.firstOrNull { it.id == billId }
    val snackbarHostState = remember { SnackbarHostState() }
    var lastSnackbarError by remember { mutableStateOf(false) }
    var previewReceiptUrl by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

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
                title = { Text("Bill Details") },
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
        bottomBar = {
            if (bill != null && bill.status == Bill.STATUS_UNPAID) {
                val isOverdue = BillFormatters.isBillOverdue(bill)
                val rejectedPayment = PaymentFormatters.latestRejectedPaymentForBill(paymentsUiState.allPayments, bill)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 4.dp,
                    shadowElevation = 8.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isOverdue) "Overdue Amount" else "Amount Due",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = BillFormatters.formatPkr(bill.amountPkr),
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            }
                            Box(modifier = Modifier.weight(1.25f)) {
                                KbMorphingProgressButton(
                                    text = if (rejectedPayment != null) "Resubmit Payment" else "Pay Now",
                                    isLoading = false,
                                    onClick = { bill.id?.let(onPayNow) },
                                    icon = Icons.Default.Payment,
                                    buttonHeight = 48.dp
                                )
                            }
                        }
                    }
                }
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
        if (bill == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Bill not found or no longer available.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Scaffold
        }

        val isOverdue = BillFormatters.isBillOverdue(bill)
        val anomalyAlert = bill.id?.let { uiState.anomalyAlerts[it] }
        val (warnContainer, onWarnContainer, _) = warningColors()
        val latestPayment = PaymentFormatters.latestPaymentForBill(paymentsUiState.allPayments, bill.id)
        val approvedPayment = PaymentFormatters.approvedPaymentForBill(paymentsUiState.allPayments, bill.id)
        val rejectedPayment = PaymentFormatters.latestRejectedPaymentForBill(paymentsUiState.allPayments, bill)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (isOverdue) {
                Surface(
                    color = warnContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = onWarnContainer
                        )
                        Text(
                            text = "This bill is past its due date (${BillFormatters.formatDateUtc(bill.dueDate)}). Please settle it promptly.",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = onWarnContainer
                        )
                    }
                }
            }

            if (anomalyAlert != null) {
                BillAnomalyBanner(alert = anomalyAlert)
            }

            if (rejectedPayment != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Previous Payment Rejected",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = rejectedPayment.rejectionReason?.takeIf { it.isNotBlank() }
                                    ?: "Please check your receipt and resubmit payment.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = utilityIcon(bill.utilityType),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Text(
                                text = "${BillFormatters.utilityDisplayName(bill.utilityType)} Bill",
                                style = MaterialTheme.typography.headlineSmall
                            )
                        }

                        BillStatusBadge(status = bill.status, isOverdue = isOverdue)
                    }

                    Text(
                        text = BillFormatters.formatPkr(bill.amountPkr),
                        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                        color = if (isOverdue) onWarnContainer else MaterialTheme.colorScheme.primary
                    )

                    HorizontalDivider()

                    val plotDisplay = if (!bill.street.isNullOrBlank() && !bill.plotNumber.isNullOrBlank()) {
                        "${bill.street} • Plot ${bill.plotNumber}"
                    } else {
                        bill.plotId ?: "—"
                    }

                    BillDetailRow(label = "Plot", value = plotDisplay)
                    BillDetailRow(label = "Billing Month", value = bill.billingMonth ?: "—")
                    BillDetailRow(label = "Due Date", value = BillFormatters.formatDateUtc(bill.dueDate))
                    BillDetailRow(label = "Issued Date", value = BillFormatters.formatDateLocal(bill.createdAt))
                    if (bill.status == Bill.STATUS_PAID && bill.paidAt > 0L) {
                        BillDetailRow(label = "Paid Date", value = BillFormatters.formatDateLocal(bill.paidAt))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Bill Reference",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = bill.id ?: "—",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val refId = bill.id
                            if (!refId.isNullOrBlank()) {
                                IconButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        clipboard?.setPrimaryClip(ClipData.newPlainText("Bill Reference", refId))
                                        lastSnackbarError = false
                                        coroutineScope.launch {
                                            snackbarHostState.showSnackbar(
                                                message = "Bill reference copied",
                                                duration = SnackbarDuration.Short
                                            )
                                        }
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy bill reference",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (!bill.notes.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Administration Note",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = bill.notes.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            if (bill.status == Bill.STATUS_PENDING && latestPayment != null && latestPayment.status == Payment.STATUS_PENDING) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.HourglassTop,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = "Payment Pending Verification",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        Text(
                            text = "Method: ${PaymentFormatters.methodDisplayName(latestPayment.method)}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Transaction ID: ${latestPayment.referenceNumber ?: "—"}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Submitted: ${PaymentFormatters.formatDateTimeLocal(latestPayment.submittedAt)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!latestPayment.receiptUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = latestPayment.receiptUrl,
                                contentDescription = "Submitted receipt",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(160.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .clickable { previewReceiptUrl = latestPayment.receiptUrl }
                            )
                        }
                    }
                }
            }

            if (bill.status == Bill.STATUS_PAID && approvedPayment != null) {
                val receiptNo = PaymentFormatters.resolveReceiptNumber(approvedPayment)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Receipt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = "Official Receipt Ready",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "Receipt #: $receiptNo",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Text(
                            text = "${PaymentFormatters.methodDisplayName(approvedPayment.method)} • TID: ${approvedPayment.referenceNumber ?: "—"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                KbInlineLoadingButton(
                                    text = "Download PDF",
                                    loadingText = "Exporting...",
                                    isLoading = paymentsUiState.isExportingPdf,
                                    onClick = { residentPaymentsViewModel.downloadPdfReceipt(approvedPayment) },
                                    enabled = !paymentsUiState.isExportingPdf,
                                    icon = Icons.Default.Download,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            OutlinedButton(
                                onClick = { residentPaymentsViewModel.sharePdfReceipt(approvedPayment) },
                                enabled = !paymentsUiState.isExportingPdf,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share PDF")
                            }
                        }

                        TextButton(
                            onClick = { residentPaymentsViewModel.openPdfReceipt(approvedPayment) },
                            enabled = !paymentsUiState.isExportingPdf,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Open PDF Receipt")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BillDetailRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
