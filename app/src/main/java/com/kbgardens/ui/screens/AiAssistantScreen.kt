package com.kbgardens.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.kbgardens.R
import com.kbgardens.ui.ai.AiAssistantViewModel
import com.kbgardens.ui.ai.AiChatMessage
import com.kbgardens.ui.ai.AiGuidanceAction
import com.kbgardens.ui.ai.AiGuidanceDestination
import com.kbgardens.ui.ai.ProactiveGuidanceTip
import com.kbgardens.ui.common.rememberLivePhotoCaptureLauncher
import com.kbgardens.ui.settings.AppLanguage
import com.kbgardens.ui.settings.kbString

/**
 * Gemini-powered AI chat assistant & resident guide grounded on the signed-in resident's own
 * bills, payments, society payment accounts, complaints, announcements, amenities, and FAQs,
 * with proactive guided priorities and tappable in-app navigation actions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantScreen(
    aiAssistantViewModel: AiAssistantViewModel,
    onNavigateBack: () -> Unit,
    onOpenBills: () -> Unit = {},
    onPayBill: (String) -> Unit = {},
    onOpenPaymentHistory: () -> Unit = {},
    onOpenComplaints: () -> Unit = {},
    onOpenSocietyMap: () -> Unit = {},
    onOpenInvest: () -> Unit = {}
) {
    val uiState by aiAssistantViewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val showScrollToBottom by remember {
        derivedStateOf { listState.canScrollForward }
    }
    val isUrdu = uiState.languageCode == AppLanguage.URDU.code
    val launchLivePhotoCamera = rememberLivePhotoCaptureLauncher(
        onPhotoCaptured = { uri -> aiAssistantViewModel.onLivePhotoCaptured(uri.toString()) },
        onError = { message -> aiAssistantViewModel.onCameraError(message) }
    )

    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    val dispatchGuidanceAction: (AiGuidanceAction) -> Unit = { action ->
        when (action.destination) {
            AiGuidanceDestination.OPEN_BILLS -> onOpenBills()
            AiGuidanceDestination.PAY_BILL -> {
                val billId = action.billId
                if (!billId.isNullOrBlank()) onPayBill(billId) else onOpenBills()
            }
            AiGuidanceDestination.OPEN_PAYMENT_HISTORY -> onOpenPaymentHistory()
            AiGuidanceDestination.OPEN_COMPLAINTS -> onOpenComplaints()
            AiGuidanceDestination.OPEN_SOCIETY_MAP -> onOpenSocietyMap()
            AiGuidanceDestination.OPEN_INVEST -> onOpenInvest()
        }
    }

    val quickPrompts = uiState.quickPrompts.ifEmpty {
        if (isUrdu) {
            listOf(
                "میرے واجب الادا بل کتنے ہیں؟",
                "میری شکایات کا اسٹیٹس کیا ہے؟",
                "سوسائٹی کی سہولیات اور اوقات کیا ہیں؟",
                "بل آن لائن یا رسید سے کیسے جمع کرائیں؟"
            )
        } else {
            listOf(
                "What are my unpaid bills?",
                "Walk me through paying my bill",
                "Status of my complaints?",
                "Amenities & society timings?"
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(kbString(R.string.ai_assistant_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = kbString(R.string.cd_back)
                        )
                    }
                },
                actions = {
                    IconButton(onClick = aiAssistantViewModel::clearConversation) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = kbString(R.string.ai_clear_chat)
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
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${kbString(R.string.ai_privacy_notice)} (${uiState.groundedBillsCount} bills, ${uiState.groundedPaymentsCount} payments, ${uiState.groundedComplaintsCount} complaints, ${uiState.faqCount} FAQs)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            if (uiState.proactiveGuidance.isNotEmpty()) {
                ProactiveGuidanceSection(
                    tips = uiState.proactiveGuidance,
                    expanded = uiState.isGuidanceExpanded,
                    isUrdu = isUrdu,
                    isSending = uiState.isSending,
                    onToggleExpanded = aiAssistantViewModel::toggleGuidanceExpanded,
                    onActionClick = dispatchGuidanceAction,
                    onAskPrompt = { prompt -> aiAssistantViewModel.sendMessage(prompt) }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickPrompts.forEach { suggestion ->
                    AssistChip(
                        onClick = { aiAssistantViewModel.sendMessage(suggestion) },
                        enabled = !uiState.isSending,
                        label = { Text(suggestion, maxLines = 1) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(
                        items = uiState.messages,
                        key = { _, msg -> msg.id }
                    ) { index, message ->
                        val isLatestAssistantMessage = !message.isUser && index == uiState.messages.lastIndex
                        ChatMessageBubble(
                            message = message,
                            showFollowUps = isLatestAssistantMessage && !uiState.isSending,
                            onActionClick = dispatchGuidanceAction,
                            onFollowUpClick = { prompt -> aiAssistantViewModel.sendMessage(prompt) },
                            modifier = Modifier.animateItem()
                        )
                    }

                    if (uiState.isSending) {
                        item(key = "typing_indicator") {
                            AiTypingIndicatorBubble(
                                label = if (isUrdu) "رہنمائی تیار ہو رہی ہے..." else "Preparing guidance..."
                            )
                        }
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = showScrollToBottom && uiState.messages.isNotEmpty(),
                    enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.85f),
                    exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.85f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(14.dp)
                ) {
                    SmallFloatingActionButton(
                        onClick = {
                            coroutineScope.launch {
                                listState.animateScrollToItem(uiState.messages.lastIndex)
                            }
                        },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.kbMagnetic(maxPullDp = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Scroll to bottom"
                        )
                    }
                }
            }

            Surface(
                tonalElevation = 3.dp,
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val cameraError = uiState.cameraError
                    if (!cameraError.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = cameraError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = aiAssistantViewModel::clearCameraError,
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    val pendingPhoto = uiState.pendingPhotoUri
                    if (!pendingPhoto.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, top = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AsyncImage(
                                    model = Uri.parse(pendingPhoto),
                                    contentDescription = kbString(R.string.ai_live_photo_ready),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Text(
                                    text = kbString(R.string.ai_live_photo_ready),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = aiAssistantViewModel::clearPendingPhoto,
                                    enabled = !uiState.isSending,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = kbString(R.string.ai_remove_live_photo),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val cameraCd = kbString(R.string.ai_take_live_photo)
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(48.dp)
                        ) {
                            IconButton(
                                onClick = launchLivePhotoCamera,
                                enabled = !uiState.isSending,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .semantics { contentDescription = cameraCd }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PhotoCamera,
                                    contentDescription = cameraCd,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                        OutlinedTextField(
                            value = uiState.inputText,
                            onValueChange = aiAssistantViewModel::onInputChanged,
                            placeholder = { Text(kbString(R.string.ai_input_hint)) },
                            shape = RoundedCornerShape(24.dp),
                            maxLines = 4,
                            enabled = !uiState.isSending,
                            modifier = Modifier.weight(1f)
                        )
                        val sendCd = kbString(R.string.ai_send)
                        val canSend = !uiState.isSending &&
                            (uiState.inputText.isNotBlank() || !uiState.pendingPhotoUri.isNullOrBlank())
                        val sendScale by animateFloatAsState(
                            targetValue = if (canSend) 1.05f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            ),
                            label = "aiSendScale"
                        )
                        val sendContainer by animateColorAsState(
                            targetValue = when {
                                uiState.isSending -> MaterialTheme.colorScheme.primary
                                canSend -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            animationSpec = tween(180),
                            label = "aiSendBg"
                        )
                        Surface(
                            shape = CircleShape,
                            color = sendContainer,
                            modifier = Modifier
                                .size(48.dp)
                                .graphicsLayer {
                                    scaleX = sendScale
                                    scaleY = sendScale
                                }
                                .kbMagnetic(enabled = canSend, maxPullDp = 4.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    aiAssistantViewModel.sendMessage()
                                },
                                enabled = canSend,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .semantics { contentDescription = sendCd }
                            ) {
                                if (uiState.isSending) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        trackColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.25f),
                                        strokeWidth = 2.2.dp,
                                        strokeCap = StrokeCap.Round
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = sendCd,
                                        tint = if (canSend) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(20.dp)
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

@Composable
private fun ProactiveGuidanceSection(
    tips: List<ProactiveGuidanceTip>,
    expanded: Boolean,
    isUrdu: Boolean,
    isSending: Boolean,
    onToggleExpanded: () -> Unit,
    onActionClick: (AiGuidanceAction) -> Unit,
    onAskPrompt: (String) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lightbulb,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${kbString(R.string.ai_guided_priorities)} (${tips.size})",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                KbIconSwap(
                    icon = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse guidance" else "Expand guidance",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    tips.forEach { tip ->
                        val container = if (tip.isUrgent) {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                        }
                        val contentColor = if (tip.isUrgent) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        Card(
                            colors = CardDefaults.cardColors(containerColor = container),
                            modifier = Modifier.widthIn(min = 235.dp, max = 275.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = tip.title,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = contentColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = tip.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = contentColor.copy(alpha = 0.92f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (tip.action != null) {
                                        FilledTonalButton(
                                            onClick = { onActionClick(tip.action) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.defaultMinSize(minHeight = 32.dp)
                                        ) {
                                            Text(
                                                text = tip.action.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                    if (!tip.suggestedPrompt.isNullOrBlank()) {
                                        TextButton(
                                            onClick = { onAskPrompt(tip.suggestedPrompt) },
                                            enabled = !isSending,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            modifier = Modifier.defaultMinSize(minHeight = 32.dp)
                                        ) {
                                            Text(
                                                text = if (isUrdu) "گائیڈ سے پوچھیں" else kbString(R.string.ai_ask_guide),
                                                style = MaterialTheme.typography.labelSmall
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatMessageBubble(
    message: AiChatMessage,
    showFollowUps: Boolean,
    onActionClick: (AiGuidanceAction) -> Unit,
    onFollowUpClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var copied by remember(message.id) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }
    val alignment = if (message.isUser) Alignment.CenterEnd else Alignment.CenterStart
    val bubbleShape = if (message.isUser) {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 4.dp)
    } else {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp)
    }
    val containerColor = when {
        message.isUser -> MaterialTheme.colorScheme.primaryContainer
        message.isPrivacyRefusal -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.surface
    }
    val textColor = when {
        message.isUser -> MaterialTheme.colorScheme.onPrimaryContainer
        message.isPrivacyRefusal -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val bubbleBorder = when {
        message.isUser -> null
        message.isPrivacyRefusal -> BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f))
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = alignment
    ) {
        Column(
            horizontalAlignment = if (message.isUser) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                color = containerColor,
                shape = bubbleShape,
                border = bubbleBorder,
                shadowElevation = if (message.isUser) 0.dp else 1.dp,
                modifier = Modifier.widthIn(max = 320.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!message.isUser) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (message.isPrivacyRefusal) "Privacy Guardrail" else "KB Gardens AI Guide",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = textColor.copy(alpha = 0.85f)
                            )
                            IconButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("AI Guide", message.text))
                                    copied = true
                                },
                                modifier = Modifier.size(26.dp)
                            ) {
                                KbIconSwap(
                                    icon = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                                    contentDescription = if (copied) "Copied" else "Copy reply",
                                    tint = if (copied) MaterialTheme.colorScheme.primary else textColor.copy(alpha = 0.6f),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                    if (!message.photoUri.isNullOrBlank()) {
                        AsyncImage(
                            model = Uri.parse(message.photoUri),
                            contentDescription = kbString(R.string.ai_live_photo_ready),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = textColor
                    )
                    if (!message.isUser && message.actions.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            message.actions.forEach { action ->
                                FilledTonalButton(
                                    onClick = { onActionClick(action) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 34.dp)
                                        .kbMagnetic(maxPullDp = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = actionIconFor(action.destination),
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = action.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    if (message.usedFallback) {
                        Text(
                            text = "Grounded local guide (Gemini offline/unconfigured)",
                            style = MaterialTheme.typography.labelSmall,
                            color = textColor.copy(alpha = 0.7f)
                        )
                    }
                }
            }

            if (showFollowUps && message.followUpPrompts.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.widthIn(max = 320.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    message.followUpPrompts.forEach { followUp ->
                        SuggestionChip(
                            onClick = { onFollowUpClick(followUp) },
                            label = {
                                Text(
                                    text = followUp,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AiTypingIndicatorBubble(label: String) {
    val transition = rememberInfiniteTransition(label = "ai_typing")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ai_dots"
    )
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(3) { idx ->
                    val distance = kotlin.math.abs(phase - idx)
                    val dotAlpha = (1f - (distance.coerceAtMost(1f) * 0.65f))
                    val dotScale = 0.75f + (0.35f * (1f - distance.coerceAtMost(1f)))
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .graphicsLayer {
                                alpha = dotAlpha
                                scaleX = dotScale
                                scaleY = dotScale
                            }
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
            KbShimmerText(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                baseColor = MaterialTheme.colorScheme.onSurfaceVariant,
                highlightColor = MaterialTheme.colorScheme.primary
            )
        }
    }
}

private fun actionIconFor(destination: AiGuidanceDestination): ImageVector = when (destination) {
    AiGuidanceDestination.OPEN_BILLS -> Icons.AutoMirrored.Filled.ReceiptLong
    AiGuidanceDestination.PAY_BILL -> Icons.Default.Payments
    AiGuidanceDestination.OPEN_PAYMENT_HISTORY -> Icons.Default.History
    AiGuidanceDestination.OPEN_COMPLAINTS -> Icons.Default.ReportProblem
    AiGuidanceDestination.OPEN_SOCIETY_MAP -> Icons.Default.Map
    AiGuidanceDestination.OPEN_INVEST -> Icons.AutoMirrored.Filled.TrendingUp
}
