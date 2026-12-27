package com.kbgardens.ui.screens

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.rememberLottieComposition
import com.kbgardens.R
import com.kbgardens.data.model.Bill
import com.kbgardens.data.model.Payment
import com.kbgardens.ui.bills.BillFormatters
import com.kbgardens.ui.bills.ResidentBillsViewModel
import com.kbgardens.ui.payments.PaymentFormatters
import com.kbgardens.ui.payments.ResidentPaymentsViewModel
import com.kbgardens.ui.settings.kbString
import com.kbgardens.ui.theme.KbDeepGreen

/**
 * Resident bill payment screen supporting both:
 * 1. Online Gateway checkout via Cloud Functions (`createPayment` + Chrome Custom Tab + live Firestore listener)
 * 2. Manual transfer (Bank / Raast / Mobile Wallet) with Transaction ID and receipt image upload.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PayBillScreen(
    billId: String,
    residentBillsViewModel: ResidentBillsViewModel,
    residentPaymentsViewModel: ResidentPaymentsViewModel,
    onNavigateBack: () -> Unit
) {
    val billsUiState by residentBillsViewModel.uiState.collectAsStateWithLifecycle()
    val paymentsUiState by residentPaymentsViewModel.uiState.collectAsStateWithLifecycle()
    val bill = billsUiState.allBills.firstOrNull { it.id == billId }
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var lastSnackbarError by remember { mutableStateOf(false) }
    var selectedPayMode by rememberSaveable { mutableIntStateOf(0) }
    var showManualSuccessAnimation by remember { mutableStateOf(false) }
    var submittedTidSnapshot by remember { mutableStateOf("") }
    var previewLocalReceiptUrl by remember { mutableStateOf<String?>(null) }

    previewLocalReceiptUrl?.let { url ->
        ReceiptImagePreviewDialog(
            imageUrl = url,
            title = "Selected Payment Receipt",
            onDismiss = { previewLocalReceiptUrl = null }
        )
    }

    val receiptPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            residentPaymentsViewModel.onReceiptImageSelected(uri)
        }
    }

    LaunchedEffect(billId) {
        residentPaymentsViewModel.preparePayForm()
    }

    DisposableEffect(Unit) {
        onDispose {
            residentPaymentsViewModel.clearActiveGatewaySession()
        }
    }

    LaunchedEffect(Unit) {
        residentPaymentsViewModel.snackbarEvents.collect { event ->
            lastSnackbarError = event.isError
            snackbarHostState.showSnackbar(
                message = event.message,
                duration = SnackbarDuration.Short
            )
        }
    }

    LaunchedEffect(Unit) {
        residentPaymentsViewModel.gatewayCheckoutEvents.collect { event ->
            launchCheckoutInCustomTab(context, event.checkoutUrl)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                residentPaymentsViewModel.onResumedFromGatewayCheckout()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val activeGatewayPayment = paymentsUiState.activeGatewayPayment

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Pay Utility Bill") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = kbString(R.string.cd_back)
                        )
                    }
                },
                colors = kbTopBarColors()
            )
        },
        snackbarHost = {
            KbToastSnackbarHost(hostState = snackbarHostState, isError = lastSnackbarError)
        }
    ) { innerPadding ->
        if (showManualSuccessAnimation) {
            PaymentSuccessLottieView(
                title = kbString(R.string.payment_submitted_title),
                subtitle = kbString(R.string.payment_submitted_subtitle),
                bill = bill,
                transactionId = submittedTidSnapshot,
                receiptNumber = null,
                onDownloadPdf = null,
                onSharePdf = null,
                onDone = onNavigateBack,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
            return@Scaffold
        }

        if (activeGatewayPayment != null && PaymentFormatters.isSettled(activeGatewayPayment)) {
            val receiptNo = PaymentFormatters.resolveReceiptNumber(activeGatewayPayment)
            PaymentSuccessLottieView(
                title = "Payment Confirmed!",
                subtitle = "Verified by payment gateway. Your bill is now PAID.",
                bill = bill,
                transactionId = activeGatewayPayment.gatewayTransactionId
                    ?: activeGatewayPayment.referenceNumber.orEmpty(),
                receiptNumber = receiptNo,
                onDownloadPdf = { residentPaymentsViewModel.downloadPdfReceipt(activeGatewayPayment) },
                onSharePdf = { residentPaymentsViewModel.sharePdfReceipt(activeGatewayPayment) },
                onDone = onNavigateBack,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
            return@Scaffold
        }

        if (bill == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Bill not found.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Scaffold
        }

        val form = paymentsUiState.form
        val isPayable = bill.status == Bill.STATUS_UNPAID

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Bill summary card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${BillFormatters.utilityDisplayName(bill.utilityType)} • ${bill.billingMonth ?: "—"}",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        BillStatusBadge(
                            status = bill.status,
                            isOverdue = BillFormatters.isBillOverdue(bill)
                        )
                    }
                    Text(
                        text = BillFormatters.formatPkr(bill.amountPkr),
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Due Date: ${BillFormatters.formatDateUtc(bill.dueDate)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            if (!isPayable) {
                Text(
                    text = "This bill is currently ${bill.status}. Payment submission is only available for UNPAID bills.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Scaffold
            }

            KbSegmentedTabRow(
                tabs = listOf("Pay Online", "Manual Receipt"),
                selectedIndex = selectedPayMode,
                onSelectTab = { selectedPayMode = it },
                outerPadding = PaddingValues(vertical = 2.dp)
            )

            KbStateSwap(
                targetState = selectedPayMode,
                horizontalSlide = true,
                label = "payBillModeSwap"
            ) { payMode ->
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (payMode == 0) {
                        OnlineGatewayTabContent(
                            bill = bill,
                            isCreatingSession = paymentsUiState.isCreatingGatewaySession,
                            isCheckingStatus = paymentsUiState.isCheckingGatewayStatus,
                            activePaymentId = paymentsUiState.activeGatewayPaymentId,
                            activePayment = activeGatewayPayment,
                            onStartCheckout = {
                                bill.id?.let(residentPaymentsViewModel::startOnlineGatewayPayment)
                            },
                            onCheckStatus = residentPaymentsViewModel::verifyActiveGatewayStatus,
                            onReopenCheckout = { url ->
                                residentPaymentsViewModel.markCheckoutTabOpened()
                                launchCheckoutInCustomTab(context, url)
                            },
                            onResetSession = residentPaymentsViewModel::clearActiveGatewaySession
                        )
                    } else {
                ManualStepHeader(stepNumber = "1", title = "Transfer Amount to Any Society Account")

                PaymentAccountDetailsCard(
                    settings = paymentsUiState.paymentSettings,
                    onCopy = { label, value ->
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
                        residentPaymentsViewModel.showCopiedMessage(label)
                    }
                )

                HorizontalDivider()

                ManualStepHeader(stepNumber = "2", title = "Submit Payment Confirmation")

                Text(
                    text = "Payment Method Used",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PaymentFormatters.MANUAL_METHODS.forEach { method ->
                        FilterChip(
                            selected = form.selectedMethod == method,
                            onClick = {
                                if (!paymentsUiState.isSubmitting) {
                                    residentPaymentsViewModel.onMethodSelected(method)
                                }
                            },
                            label = { Text(PaymentFormatters.methodDisplayName(method)) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = form.transactionId,
                    onValueChange = residentPaymentsViewModel::onTransactionIdChanged,
                    label = { Text("Transaction ID / Reference Number") },
                    placeholder = { Text("e.g. TID-1234567890") },
                    trailingIcon = {
                        KbDissolveClearButton(
                            visible = form.transactionId.isNotEmpty() && !paymentsUiState.isSubmitting,
                            onClear = { residentPaymentsViewModel.onTransactionIdChanged("") }
                        )
                    },
                    isError = form.transactionIdError != null,
                    supportingText = form.transactionIdError?.let { { Text(it) } },
                    singleLine = true,
                    enabled = !paymentsUiState.isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .kbErrorShake(form.transactionIdError)
                )

                val parsedFormAmount = form.amountText.trim().toDoubleOrNull()
                val amountMismatchHint = if (
                    parsedFormAmount != null &&
                    kotlin.math.abs(parsedFormAmount - bill.amountPkr) > 1.0
                ) {
                    "Scanned/entered amount differs from bill total (${BillFormatters.formatPkr(bill.amountPkr)})."
                } else {
                    "Pre-filled from receipt scan when available (bill due: ${BillFormatters.formatPkr(bill.amountPkr)})."
                }

                OutlinedTextField(
                    value = form.amountText,
                    onValueChange = residentPaymentsViewModel::onAmountChanged,
                    label = { Text("Paid Amount (PKR)") },
                    placeholder = { Text("Auto-filled by receipt OCR or enter amount") },
                    supportingText = { Text(amountMismatchHint) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = !paymentsUiState.isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                )

                if (form.isScanningReceipt) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            KbShimmerText(
                                text = "Scanning receipt with ML Kit OCR to extract amount & transaction ID...",
                                style = MaterialTheme.typography.bodySmall,
                                baseColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                highlightColor = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                } else if (!form.ocrDetectedSummary.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DocumentScanner,
                                contentDescription = "Receipt scan result",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = form.ocrDetectedSummary.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                if (form.receiptUri == null) {
                    Surface(
                        onClick = {
                            if (!paymentsUiState.isSubmitting) {
                                receiptPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(
                            width = 1.5.dp,
                            color = if (form.receiptError != null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.AddPhotoAlternate,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Upload Receipt Image",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Tap to pick a screenshot — auto-scans TID & amount with OCR",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    if (form.receiptError != null) {
                        Text(
                            text = form.receiptError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(190.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .clickable { previewLocalReceiptUrl = form.receiptUri.toString() }
                        ) {
                            AsyncImage(
                                model = form.receiptUri,
                                contentDescription = "Selected receipt image",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Surface(
                                color = Color.Black.copy(alpha = 0.62f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ZoomIn,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Tap to zoom",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Receipt attached (compressed for Cloud Firestore)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row {
                                TextButton(
                                    onClick = {
                                        receiptPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    enabled = !paymentsUiState.isSubmitting
                                ) {
                                    Text("Change")
                                }
                                TextButton(
                                    onClick = { residentPaymentsViewModel.onReceiptImageSelected(null) },
                                    enabled = !paymentsUiState.isSubmitting
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Remove")
                                }
                            }
                        }
                    }
                }

                KbMorphingProgressButton(
                    text = "Submit Payment for Verification",
                    isLoading = paymentsUiState.isSubmitting,
                    icon = Icons.AutoMirrored.Filled.Send,
                    onClick = {
                        val tidSnapshot = form.transactionId.trim()
                        residentPaymentsViewModel.submitPayment(bill) {
                            submittedTidSnapshot = tidSnapshot
                            showManualSuccessAnimation = true
                        }
                    }
                )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineGatewayTabContent(
    bill: Bill,
    isCreatingSession: Boolean,
    isCheckingStatus: Boolean,
    activePaymentId: String?,
    activePayment: Payment?,
    onStartCheckout: () -> Unit,
    onCheckStatus: () -> Unit,
    onReopenCheckout: (String) -> Unit,
    onResetSession: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.CreditCard,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Text(
                        text = "Instant Online Card Checkout (Stripe)",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
                Text(
                    text = "Pay ${BillFormatters.formatPkr(bill.amountPkr)} securely by Debit/Credit Card via Stripe Checkout in an in-app browser tab. Your bill marks PAID automatically once confirmed.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "After completing Stripe Checkout, return to this screen—your payment status checks automatically and updates your receipt to PAID, or tap Check Payment Status below. Manual bank/Raast/wallet uploads are available in the Manual Receipt tab.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        if (activePaymentId == null) {
            KbMorphingProgressButton(
                text = "Proceed to Online Checkout",
                isLoading = isCreatingSession,
                icon = Icons.AutoMirrored.Filled.OpenInNew,
                onClick = onStartCheckout
            )
        } else {
            val status = activePayment?.status ?: Payment.STATUS_PENDING
            if (status == Payment.STATUS_FAILED) {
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
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Gateway Payment Not Completed",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = activePayment?.rejectionReason?.takeIf { it.isNotBlank() }
                                    ?: "The payment was cancelled or declined by the gateway.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
                Button(
                    onClick = onStartCheckout,
                    enabled = !isCreatingSession,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Retry Online Checkout")
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.HourglassTop,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            KbShimmerText(
                                text = if (isCheckingStatus) {
                                    "Verifying Payment Automatically..."
                                } else {
                                    "Listening for Gateway Confirmation..."
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                baseColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                highlightColor = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = buildString {
                                append("Payment ID: $activePaymentId • Status: $status")
                                activePayment?.gatewayProvider?.takeIf { it.isNotBlank() }?.let {
                                    append(" ($it)")
                                }
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = "Complete payment in the checkout tab. As soon as you return to the app, status is checked automatically and your bill marks PAID.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }

                KbMorphingProgressButton(
                    text = "Check Payment Status",
                    loadingText = "Checking Gateway Status...",
                    isLoading = isCheckingStatus,
                    onClick = onCheckStatus,
                    enabled = !isCheckingStatus,
                    icon = Icons.Default.Refresh,
                    outlined = true,
                    buttonHeight = 48.dp
                )

                val checkoutUrl = activePayment?.checkoutUrl
                if (!checkoutUrl.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = { onReopenCheckout(checkoutUrl) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reopen Checkout Tab")
                    }
                }

                TextButton(
                    onClick = onResetSession,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Cancel & Start New Session")
                }
            }
        }
    }
}

private fun launchCheckoutInCustomTab(context: Context, url: String) {
    val uri = url.toUri()
    val colorScheme = CustomTabColorSchemeParams.Builder()
        .setToolbarColor(KbDeepGreen.toArgb())
        .build()
    val customTabsIntent = CustomTabsIntent.Builder()
        .setDefaultColorSchemeParams(colorScheme)
        .setShowTitle(true)
        .build()

    try {
        customTabsIntent.launchUrl(context, uri)
    } catch (_: ActivityNotFoundException) {
        val fallbackIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(fallbackIntent)
    }
}

@Composable
private fun PaymentSuccessLottieView(
    title: String,
    subtitle: String,
    bill: Bill?,
    transactionId: String,
    receiptNumber: String?,
    onDownloadPdf: (() -> Unit)?,
    onSharePdf: (() -> Unit)?,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(R.raw.payment_success))

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            LottieAnimation(
                composition = composition,
                iterations = 1,
                modifier = Modifier.size(180.dp)
            )
            KbSuccessCheck(
                visible = true,
                size = 52.dp,
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 3.5.dp,
                modifier = Modifier.padding(6.dp)
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        if (bill != null || !receiptNumber.isNullOrBlank()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (bill != null) {
                        Text(
                            text = "${BillFormatters.utilityDisplayName(bill.utilityType)} • ${bill.billingMonth ?: ""}",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = BillFormatters.formatPkr(bill.amountPkr),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (!receiptNumber.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Receipt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Receipt: $receiptNumber",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (transactionId.isNotBlank()) {
                        Text(
                            text = "Transaction ID: $transactionId",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
        if (onDownloadPdf != null || onSharePdf != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onDownloadPdf != null) {
                    OutlinedButton(
                        onClick = onDownloadPdf,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Download PDF")
                    }
                }
                if (onSharePdf != null) {
                    OutlinedButton(
                        onClick = onSharePdf,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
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
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        Button(
            onClick = onDone,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 50.dp)
                .kbMagnetic()
        ) {
            Text(kbString(R.string.done))
        }
    }
}

@Composable
private fun ManualStepHeader(
    stepNumber: String,
    title: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(26.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = stepNumber,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onPrimary
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
