package com.kbgardens.ui.complaints

import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.generationConfig
import com.kbgardens.data.model.Complaint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class ComplaintTriageSuggestion(
    val suggestedCategory: String,
    val suggestedUrgency: String,
    val reason: String,
    val source: String
) {
    companion object {
        const val SOURCE_GEMINI = "GEMINI"
        const val SOURCE_ON_DEVICE = "ON_DEVICE_RULES"
    }
}

/**
 * Classifies a resident complaint's category and urgency on creation using
 * Gemini via Firebase AI Logic (free Google AI backend) with a fast,
 * deterministic on-device fallback when offline or unconfigured.
 */
object ComplaintTriageHelper {

    private const val MODEL_NAME = "gemini-2.5-flash"

    suspend fun suggestTriage(description: String): ComplaintTriageSuggestion {
        val trimmed = description.trim()
        if (trimmed.length < 8) {
            return fallbackTriage(trimmed)
        }

        return withContext(Dispatchers.IO) {
            try {
                val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                    modelName = MODEL_NAME,
                    generationConfig = generationConfig {
                        temperature = 0.1f
                        maxOutputTokens = 160
                    }
                )
                val prompt = buildString {
                    appendLine("You triage housing society maintenance complaints (English or Urdu).")
                    appendLine("Return ONLY valid JSON with keys: category, urgency, reason.")
                    appendLine("Allowed category: WATER, ELECTRICITY, GAS, SEWERAGE, SECURITY, ROAD, OTHER")
                    appendLine("Allowed urgency: LOW, MEDIUM, HIGH, URGENT")
                    appendLine("Complaint: $trimmed")
                }

                val response = withTimeoutOrNull(8_000L) {
                    model.generateContent(prompt)
                }
                val rawText = response?.text?.trim().orEmpty()
                if (rawText.isNotEmpty()) {
                    parseTriageResponse(rawText, trimmed, ComplaintTriageSuggestion.SOURCE_GEMINI)
                } else {
                    fallbackTriage(trimmed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fallbackTriage(trimmed)
            }
        }
    }

    internal fun parseTriageResponse(
        rawText: String,
        fallbackDescription: String,
        source: String = ComplaintTriageSuggestion.SOURCE_GEMINI
    ): ComplaintTriageSuggestion {
        val fallback = fallbackTriage(fallbackDescription)
        val extractedCategory = extractJsonField(rawText, "category")
            ?.uppercase()
            ?.takeIf { it in ComplaintFormatters.CATEGORIES }
            ?: ComplaintFormatters.CATEGORIES.firstOrNull { rawText.uppercase().contains(it) }
            ?: fallback.suggestedCategory

        val extractedUrgency = extractJsonField(rawText, "urgency")
            ?.uppercase()
            ?.takeIf { it in ComplaintFormatters.URGENCIES }
            ?: ComplaintFormatters.URGENCIES.firstOrNull { rawText.uppercase().contains(it) }
            ?: fallback.suggestedUrgency

        val extractedReason = extractJsonField(rawText, "reason")
            ?.takeIf { it.isNotBlank() }
            ?: fallback.reason

        return ComplaintTriageSuggestion(
            suggestedCategory = extractedCategory,
            suggestedUrgency = extractedUrgency,
            reason = extractedReason,
            source = source
        )
    }

    internal fun fallbackTriage(description: String): ComplaintTriageSuggestion {
        val lower = description.lowercase()

        val category = when {
            containsAny(lower, "gas", "sui gas", "suigas", "meter", "smell", "گیس") ->
                Complaint.CATEGORY_GAS
            containsAny(lower, "spark", "wire", "transformer", "electric", "electricity", "power", "pole", "bijli", "outage", "بجلی", "بجل") ->
                Complaint.CATEGORY_ELECTRICITY
            containsAny(lower, "sewer", "sewerage", "gutter", "drain", "manhole", "overflow", "naala", "سیوریج", "گٹر") ->
                Complaint.CATEGORY_SEWERAGE
            containsAny(lower, "water", "pipe", "tank", "pump", "supply", "leak", "pani", "پانی") ->
                Complaint.CATEGORY_WATER
            containsAny(lower, "security", "guard", "gate", "theft", "stolen", "cctv", "intruder", "chori", "سکیورٹی", "چوری") ->
                Complaint.CATEGORY_SECURITY
            containsAny(lower, "road", "pothole", "street", "pavement", "speed breaker", "sadak", "سڑک", "گلی") ->
                Complaint.CATEGORY_ROAD
            else -> Complaint.CATEGORY_OTHER
        }

        val urgency = when {
            containsAny(
                lower,
                "fire", "aag", "spark", "short circuit", "live wire", "electrocute",
                "gas leak", "gas smell", "theft", "stolen", "robbery", "emergency",
                "urgent", "flood", "burst", "آگ", "فوری", "ایمرجنسی"
            ) -> Complaint.URGENCY_URGENT
            containsAny(
                lower,
                "no water", "no power", "no electricity", "outage", "blackout",
                "overflowing", "sewage", "broken pipe", "major", "since yesterday",
                "2 days", "hours", "dark", "band", "خراب", "بند"
            ) -> Complaint.URGENCY_HIGH
            containsAny(
                lower,
                "low pressure", "dim", "slow", "pothole", "damaged", "repair",
                "clean", "flicker", "leaking", "کم", "مرمت"
            ) -> Complaint.URGENCY_MEDIUM
            else -> Complaint.URGENCY_LOW
        }

        val reason = when (urgency) {
            Complaint.URGENCY_URGENT ->
                "Detected safety or emergency keywords for ${ComplaintFormatters.categoryDisplayName(category)}."
            Complaint.URGENCY_HIGH ->
                "Detected major service disruption for ${ComplaintFormatters.categoryDisplayName(category)}."
            Complaint.URGENCY_MEDIUM ->
                "Matched standard ${ComplaintFormatters.categoryDisplayName(category).lowercase()} maintenance keywords."
            else ->
                "Routine ${ComplaintFormatters.categoryDisplayName(category).lowercase()} request."
        }

        return ComplaintTriageSuggestion(
            suggestedCategory = category,
            suggestedUrgency = urgency,
            reason = reason,
            source = ComplaintTriageSuggestion.SOURCE_ON_DEVICE
        )
    }

    private fun extractJsonField(json: String, key: String): String? {
        val regex = Regex(""""$key"\s*:\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
        return regex.find(json)?.groupValues?.getOrNull(1)?.trim()
    }

    private fun containsAny(text: String, vararg needles: String): Boolean =
        needles.any { text.contains(it) }
}
