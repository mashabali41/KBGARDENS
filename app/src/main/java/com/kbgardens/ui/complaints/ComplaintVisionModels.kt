package com.kbgardens.ui.complaints

import com.kbgardens.data.model.Complaint

data class ComplaintVisionDetection(
    val classId: Int,
    val className: String,
    val displayLabel: String,
    val confidence: Double,
    val category: String,
    val urgency: String,
    val guidanceTip: String = "",
    val normalizedBbox: List<Float> = emptyList()
) {
    val confidencePercent: Int
        get() = (confidence * 100.0).toInt().coerceIn(0, 100)
}

data class ComplaintVisionAnalysis(
    val modelName: String,
    val imageWidth: Int,
    val imageHeight: Int,
    val inferenceMs: Double,
    val detections: List<ComplaintVisionDetection>,
    val suggestedCategory: String?,
    val suggestedUrgency: String?,
    val summary: String,
    val guidanceTip: String = "",
    val isGeminiFallback: Boolean = false
) {
    fun toTriageSuggestion(): ComplaintTriageSuggestion? {
        val category = suggestedCategory?.takeIf { it in ComplaintFormatters.CATEGORIES } ?: return null
        val urgency = suggestedUrgency?.takeIf { it in ComplaintFormatters.URGENCIES }
            ?: Complaint.URGENCY_MEDIUM
        val resolvedSource = if (isGeminiFallback) {
            ComplaintTriageSuggestion.SOURCE_GEMINI
        } else {
            SOURCE_YOLO
        }
        val defaultSummary = if (isGeminiFallback) {
            "Detected via Gemini AI Vision."
        } else {
            "Detected via YOLO11 image analysis."
        }
        return ComplaintTriageSuggestion(
            suggestedCategory = category,
            suggestedUrgency = urgency,
            reason = summary.ifBlank { defaultSummary },
            source = resolvedSource,
            guidanceTip = guidanceTip.ifBlank {
                ComplaintTriageHelper.defaultGuidanceTip(category, urgency)
            }
        )
    }

    companion object {
        const val SOURCE_YOLO = "YOLO11_VISION"
        const val MODEL_GEMINI_VISION = "gemini-2.5-flash"
    }
}
