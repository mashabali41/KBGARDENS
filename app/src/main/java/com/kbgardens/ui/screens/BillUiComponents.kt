package com.kbgardens.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kbgardens.data.model.Bill
import com.kbgardens.ui.bills.BillAnomalyAlert
import com.kbgardens.ui.bills.BillFormatters
import com.kbgardens.ui.settings.LocalIsDarkTheme
import com.kbgardens.ui.theme.OnWarningContainerDark
import com.kbgardens.ui.theme.OnWarningContainerLight
import com.kbgardens.ui.theme.WarningAccentDark
import com.kbgardens.ui.theme.WarningAccentLight
import com.kbgardens.ui.theme.WarningContainerDark
import com.kbgardens.ui.theme.WarningContainerLight

@Composable
internal fun warningColors(): Triple<Color, Color, Color> {
    val isDark = LocalIsDarkTheme.current
    return if (isDark) {
        Triple(WarningContainerDark, OnWarningContainerDark, WarningAccentDark)
    } else {
        Triple(WarningContainerLight, OnWarningContainerLight, WarningAccentLight)
    }
}

internal fun utilityIcon(utilityType: String?): ImageVector = when (utilityType) {
    Bill.TYPE_WATER -> Icons.Default.WaterDrop
    Bill.TYPE_ELECTRICITY -> Icons.Default.Bolt
    Bill.TYPE_GAS -> Icons.Default.LocalFireDepartment
    else -> Icons.Default.Build
}

@Composable
internal fun BillStatusBadge(
    status: String?,
    isOverdue: Boolean
) {
    val (warnContainer, onWarnContainer, _) = warningColors()
    val (bgColor, textColor, label) = when {
        isOverdue -> Triple(warnContainer, onWarnContainer, "OVERDUE")
        status == Bill.STATUS_PAID -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            "PAID"
        )
        status == Bill.STATUS_PENDING -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            "PENDING"
        )
        else -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            "UNPAID"
        )
    }

    KbStateSwap(
        targetState = Triple(bgColor, textColor, label),
        label = "billStatusBadgeSwap"
    ) { (chipBg, chipFg, chipLabel) ->
        Surface(
            color = chipBg,
            shape = MaterialTheme.shapes.small
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isOverdue) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = chipFg,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Text(
                    text = chipLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = chipFg
                )
            }
        }
    }
}

/**
 * Inline alert banner shown on a bill card when the amount exceeds the plot's
 * 3-month average for the same utility type by more than 40%.
 */
@Composable
internal fun BillAnomalyBanner(
    alert: BillAnomalyAlert,
    modifier: Modifier = Modifier
) {
    val (warnContainer, onWarnContainer, warnAccent) = warningColors()
    Surface(
        color = warnContainer.copy(alpha = 0.85f),
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, warnAccent),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = "High bill anomaly",
                tint = onWarnContainer,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = alert.formatBannerText(),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = onWarnContainer
            )
        }
    }
}

/**
 * Shared Material 3 bill card highlighting overdue bills in the society's warning palette.
 */
@Composable
internal fun BillSummaryCard(
    bill: Bill,
    showPlotLocation: Boolean,
    anomalyAlert: BillAnomalyAlert? = null,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null
) {
    val isOverdue = BillFormatters.isBillOverdue(bill)
    val (warnContainer, onWarnContainer, warnAccent) = warningColors()

    val containerColor = if (isOverdue) {
        warnContainer.copy(alpha = 0.42f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    val border = if (isOverdue) {
        BorderStroke(1.5.dp, warnAccent)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    val iconAccent = if (isOverdue) onWarnContainer else MaterialTheme.colorScheme.primary

    val cardContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        color = iconAccent.copy(alpha = 0.14f),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = utilityIcon(bill.utilityType),
                                contentDescription = null,
                                tint = iconAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = BillFormatters.utilityDisplayName(bill.utilityType),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Month: ${bill.billingMonth ?: "—"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                BillStatusBadge(status = bill.status, isOverdue = isOverdue)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = BillFormatters.formatPkr(bill.amountPkr),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (isOverdue) onWarnContainer else MaterialTheme.colorScheme.primary
                )

                Text(
                    text = "Due: ${BillFormatters.formatDateUtc(bill.dueDate)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isOverdue) onWarnContainer else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (showPlotLocation) {
                val plotInfo = if (!bill.street.isNullOrBlank() && !bill.plotNumber.isNullOrBlank()) {
                    "${bill.street} • Plot ${bill.plotNumber}"
                } else {
                    "Plot ID: ${bill.plotId ?: "—"}"
                }
                Text(
                    text = plotInfo,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!bill.notes.isNullOrBlank()) {
                Text(
                    text = bill.notes.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (anomalyAlert != null) {
                BillAnomalyBanner(alert = anomalyAlert)
            }

            if (actions != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    actions()
                }
            }
        }
    }

    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = modifier
                .fillMaxWidth()
                .kbCardHover(hoverElevation = 7.dp, restElevation = 2.dp)
                .kbDragLift(),
            colors = CardDefaults.cardColors(containerColor = containerColor),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            border = border
        ) {
            cardContent()
        }
    } else {
        Card(
            modifier = modifier
                .fillMaxWidth()
                .kbCardHover(hoverElevation = 7.dp, restElevation = 2.dp)
                .kbDragLift(),
            colors = CardDefaults.cardColors(containerColor = containerColor),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            border = border
        ) {
            cardContent()
        }
    }
}

/**
 * Read-only date field paired with a Material 3 DatePickerDialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BillDueDatePickerField(
    dueDateMillis: Long,
    enabled: Boolean,
    onDateSelected: (Long) -> Unit
) {
    var showPicker by remember { mutableStateOf(false) }

    if (showPicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = dueDateMillis)
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let(onDateSelected)
                        showPicker = false
                    }
                ) {
                    Text("Select")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    OutlinedTextField(
        value = BillFormatters.formatDateUtc(dueDateMillis),
        onValueChange = {},
        readOnly = true,
        enabled = enabled,
        label = { Text("Due Date") },
        trailingIcon = {
            IconButton(
                onClick = { if (enabled) showPicker = true },
                enabled = enabled
            ) {
                Icon(imageVector = Icons.Default.DateRange, contentDescription = "Pick due date")
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}

/**
 * Wraps a bill card with non-destructive StartToEnd and EndToStart swipe actions
 * that trigger a callback and immediately snap back cleanly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SwipeableBillCard(
    startToEndLabel: String? = null,
    startToEndIcon: ImageVector? = null,
    startToEndColor: Color = MaterialTheme.colorScheme.primaryContainer,
    startToEndContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    onSwipeStartToEnd: (() -> Unit)? = null,
    endToStartLabel: String? = null,
    endToStartIcon: ImageVector? = null,
    endToStartColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    endToStartContentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    onSwipeEndToStart: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val dismissState = rememberSwipeToDismissBoxState()

    LaunchedEffect(dismissState.currentValue) {
        when (dismissState.currentValue) {
            SwipeToDismissBoxValue.StartToEnd -> {
                onSwipeStartToEnd?.invoke()
                dismissState.reset()
            }
            SwipeToDismissBoxValue.EndToStart -> {
                onSwipeEndToStart?.invoke()
                dismissState.reset()
            }
            SwipeToDismissBoxValue.Settled -> Unit
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = onSwipeStartToEnd != null,
        enableDismissFromEndToStart = onSwipeEndToStart != null,
        backgroundContent = {
            val direction = dismissState.dismissDirection
            val isStart = direction == SwipeToDismissBoxValue.StartToEnd
            val bg = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> startToEndColor
                SwipeToDismissBoxValue.EndToStart -> endToStartColor
                SwipeToDismissBoxValue.Settled -> Color.Transparent
            }
            val fg = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> startToEndContentColor
                SwipeToDismissBoxValue.EndToStart -> endToStartContentColor
                SwipeToDismissBoxValue.Settled -> Color.Transparent
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(MaterialTheme.shapes.medium)
                    .background(bg)
                    .padding(horizontal = 20.dp),
                contentAlignment = if (isStart) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                if (direction == SwipeToDismissBoxValue.StartToEnd && startToEndLabel != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        startToEndIcon?.let {
                            Icon(imageVector = it, contentDescription = null, tint = fg)
                        }
                        Text(
                            text = startToEndLabel,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = fg
                        )
                    }
                } else if (direction == SwipeToDismissBoxValue.EndToStart && endToStartLabel != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = endToStartLabel,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = fg
                        )
                        endToStartIcon?.let {
                            Icon(imageVector = it, contentDescription = null, tint = fg)
                        }
                    }
                }
            }
        },
        content = { content() }
    )
}
