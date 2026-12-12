package com.kbgardens.ui.complaints

import com.kbgardens.data.model.Complaint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shared constants and formatting helpers for KB Gardens complaints.
 */
object ComplaintFormatters {

    val CATEGORIES = listOf(
        Complaint.CATEGORY_WATER,
        Complaint.CATEGORY_ELECTRICITY,
        Complaint.CATEGORY_GAS,
        Complaint.CATEGORY_SEWERAGE,
        Complaint.CATEGORY_SECURITY,
        Complaint.CATEGORY_ROAD,
        Complaint.CATEGORY_OTHER
    )

    val STATUSES = listOf(
        Complaint.STATUS_OPEN,
        Complaint.STATUS_IN_PROGRESS,
        Complaint.STATUS_RESOLVED
    )

    val URGENCIES = listOf(
        Complaint.URGENCY_LOW,
        Complaint.URGENCY_MEDIUM,
        Complaint.URGENCY_HIGH,
        Complaint.URGENCY_URGENT
    )

    fun urgencyDisplayName(urgency: String?): String = when (urgency) {
        Complaint.URGENCY_LOW -> "Low"
        Complaint.URGENCY_MEDIUM -> "Medium"
        Complaint.URGENCY_HIGH -> "High"
        Complaint.URGENCY_URGENT -> "Urgent"
        else -> "Medium"
    }

    fun categoryDisplayName(category: String?): String = when (category) {
        Complaint.CATEGORY_WATER -> "Water"
        Complaint.CATEGORY_ELECTRICITY -> "Electricity"
        Complaint.CATEGORY_GAS -> "Gas"
        Complaint.CATEGORY_SEWERAGE -> "Sewerage"
        Complaint.CATEGORY_SECURITY -> "Security"
        Complaint.CATEGORY_ROAD -> "Road"
        Complaint.CATEGORY_OTHER -> "Other"
        else -> category ?: "Other"
    }

    fun formatTimestamp(millis: Long): String {
        if (millis <= 0L) return "—"
        val formatter = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)
        return formatter.format(Date(millis))
    }
}
