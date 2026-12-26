package com.kbgardens.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddRoad
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Plumbing
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kbgardens.data.model.Complaint
import com.kbgardens.ui.complaints.ComplaintFormatters

internal fun complaintCategoryIcon(category: String?): ImageVector = when (category) {
    Complaint.CATEGORY_WATER -> Icons.Default.WaterDrop
    Complaint.CATEGORY_ELECTRICITY -> Icons.Default.Bolt
    Complaint.CATEGORY_GAS -> Icons.Default.LocalFireDepartment
    Complaint.CATEGORY_SEWERAGE -> Icons.Default.Plumbing
    Complaint.CATEGORY_SECURITY -> Icons.Default.Security
    Complaint.CATEGORY_ROAD -> Icons.Default.AddRoad
    else -> Icons.Default.ReportProblem
}

@Composable
internal fun ComplaintStatusChip(status: String?) {
    val (warnContainer, onWarnContainer, _) = warningColors()
    val (bgColor, textColor, label) = when (status) {
        Complaint.STATUS_RESOLVED -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            Complaint.STATUS_RESOLVED
        )
        Complaint.STATUS_IN_PROGRESS -> Triple(
            warnContainer,
            onWarnContainer,
            Complaint.STATUS_IN_PROGRESS
        )
        else -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            Complaint.STATUS_OPEN
        )
    }

    KbStateSwap(
        targetState = label,
        label = "complaintStatusChipSwap"
    ) { displayLabel ->
        Surface(
            color = bgColor,
            shape = MaterialTheme.shapes.small
        ) {
            Text(
                text = displayLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = textColor,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
internal fun ComplaintUrgencyChip(urgency: String?) {
    if (urgency.isNullOrBlank()) return
    val (warnContainer, onWarnContainer, _) = warningColors()
    val (bgColor, textColor, label) = when (urgency.uppercase()) {
        Complaint.URGENCY_URGENT -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            "URGENT"
        )
        Complaint.URGENCY_HIGH -> Triple(warnContainer, onWarnContainer, "HIGH")
        Complaint.URGENCY_MEDIUM -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            "MEDIUM"
        )
        else -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "LOW"
        )
    }

    KbStateSwap(
        targetState = label,
        label = "complaintStatusChipSwap"
    ) { displayLabel ->
        Surface(
            color = bgColor,
            shape = MaterialTheme.shapes.small
        ) {
            Text(
                text = displayLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = textColor,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
internal fun ComplaintCard(
    complaint: Complaint,
    showResidentAndPlot: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .kbCardHover(hoverElevation = 7.dp, restElevation = 2.dp)
            .kbDragLift(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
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
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = complaintCategoryIcon(complaint.category),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = ComplaintFormatters.categoryDisplayName(complaint.category),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = ComplaintFormatters.formatTimestamp(complaint.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ComplaintUrgencyChip(urgency = complaint.urgency)
                    ComplaintStatusChip(status = complaint.status)
                }
            }

            if (showResidentAndPlot &&
                (!complaint.aiSuggestedCategory.isNullOrBlank() || !complaint.aiSuggestedUrgency.isNullOrBlank())
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val cat = complaint.aiSuggestedCategory?.let { ComplaintFormatters.categoryDisplayName(it) } ?: "—"
                    val urg = complaint.aiSuggestedUrgency?.let { ComplaintFormatters.urgencyDisplayName(it) } ?: "—"
                    val reasonSuffix = complaint.aiTriageReason?.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""
                    Text(
                        text = "AI Triage: $cat ($urg)$reasonSuffix",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (showResidentAndPlot) {
                val location = if (!complaint.street.isNullOrBlank() && !complaint.plotNumber.isNullOrBlank()) {
                    "${complaint.street} • Plot ${complaint.plotNumber}"
                } else {
                    "Plot: ${complaint.plotId ?: "—"}"
                }
                val residentLabel = complaint.residentName?.takeIf { it.isNotBlank() } ?: "Resident"
                Text(
                    text = "$residentLabel • $location",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            Text(
                text = complaint.description.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            if (!complaint.photoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = complaint.photoUrl,
                    contentDescription = "Complaint attachment",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(MaterialTheme.shapes.medium)
                )
            }

            if (!complaint.adminRemarks.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Admin Reply: ${complaint.adminRemarks}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "${complaint.statusHistory?.size ?: 0} status update(s) • Tap to view",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun ComplaintStatusHistoryTimeline(
    history: List<Complaint.StatusHistoryEntry>?
) {
    val entries = history.orEmpty().sortedByDescending { it.timestamp }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Status History",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary
        )

        if (entries.isEmpty()) {
            Text(
                text = "No history entries recorded.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            val (_, onWarnContainer, _) = warningColors()
            entries.forEachIndexed { index, entry ->
                val dotColor = when (entry.status) {
                    Complaint.STATUS_RESOLVED -> MaterialTheme.colorScheme.primary
                    Complaint.STATUS_IN_PROGRESS -> onWarnContainer
                    else -> MaterialTheme.colorScheme.error
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        if (index < entries.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .weight(1f)
                                    .padding(vertical = 4.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(bottom = if (index < entries.lastIndex) 12.dp else 0.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ComplaintStatusChip(status = entry.status)
                            Text(
                                text = ComplaintFormatters.formatTimestamp(entry.timestamp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!entry.note.isNullOrBlank()) {
                            Text(
                                text = entry.note.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (!entry.updatedByName.isNullOrBlank()) {
                            Text(
                                text = "By ${entry.updatedByName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
