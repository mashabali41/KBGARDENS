package com.kbgardens.ui.complaints

import android.content.Context
import android.net.Uri
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.kbgardens.data.model.Complaint
import com.kbgardens.ui.common.LivePhotoCapture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class ComplaintTriageSuggestion(
    val suggestedCategory: String,
    val suggestedUrgency: String,
    val reason: String,
    val source: String,
    val guidanceTip: String = ""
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
                        maxOutputTokens = 220
                    }
                )
                val prompt = buildString {
                    appendLine("You triage housing society maintenance complaints (English or Urdu).")
                    appendLine("Return ONLY valid JSON with keys: category, urgency, reason, guidanceTip.")
                    appendLine("Allowed category: WATER, ELECTRICITY, GAS, SEWERAGE, SECURITY, ROAD, OTHER")
                    appendLine("Allowed urgency: LOW, MEDIUM, HIGH, URGENT")
                    appendLine("guidanceTip: 1 concise practical safety or photo/next-step tip for the resident.")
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

    /**
     * Analyzes a complaint photo directly with Gemini 2.5 Flash Vision via Firebase AI Logic.
     * Used automatically when the external YOLO11 FastAPI server is unreachable.
     */
    suspend fun analyzePhotoWithGemini(
        context: Context,
        photoUri: Uri
    ): ComplaintVisionAnalysis = withContext(Dispatchers.IO) {
        val startedNs = System.nanoTime()
        val bitmap = LivePhotoCapture.decodeBitmapForAi(context, photoUri)
            ?: throw IllegalStateException("Unable to read selected photo for AI analysis.")

        val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                temperature = 0.15f
                maxOutputTokens = 280
            }
        )
        val prompt = buildString {
            appendLine("Inspect this housing society complaint photo for KB Gardens.")
            appendLine("Identify the infrastructure, utility, sanitation, road, or safety issue shown.")
            appendLine("Return ONLY valid JSON with keys: category, urgency, issueLabel, summary, guidanceTip.")
            appendLine("Allowed category: WATER, ELECTRICITY, GAS, SEWERAGE, SECURITY, ROAD, OTHER")
            appendLine("Allowed urgency: LOW, MEDIUM, HIGH, URGENT")
            appendLine("issueLabel: short 2-3 word label (e.g. Water Leak, Pothole, Streetlight Damage, Garbage Overflow, Electrical Hazard, Sewerage Overflow).")
            appendLine("summary: 1 concise sentence describing what is visible in the photo.")
            appendLine("guidanceTip: 1 concise practical safety or submission tip.")
        }
        val imageContent = content("user") {
            image(bitmap)
            text(prompt)
        }
        val response = withTimeoutOrNull(18_000L) {
            model.generateContent(imageContent)
        } ?: throw IllegalStateException("Gemini Vision request timed out.")

        val rawText = response.text?.trim().orEmpty()
        if (rawText.isEmpty()) {
            throw IllegalStateException("Gemini Vision returned an empty response.")
        }
        val elapsedMs = ((System.nanoTime() - startedNs) / 1_000_000.0).coerceAtLeast(1.0)
        parsePhotoVisionResponse(rawText, elapsedMs)
    }

    internal fun parsePhotoVisionResponse(
        rawText: String,
        inferenceMs: Double = 0.0
    ): ComplaintVisionAnalysis {
        val summary = extractJsonField(rawText, "summary")
            ?.takeIf { it.isNotBlank() }
            ?: "Analyzed complaint photo with Gemini AI Vision."
        val issueLabel = extractJsonField(rawText, "issueLabel")
            ?.takeIf { it.isNotBlank() }
            ?: "Detected Issue"
        val fallback = fallbackTriage("$issueLabel $summary")
        val category = extractJsonField(rawText, "category")
            ?.uppercase()
            ?.takeIf { it in ComplaintFormatters.CATEGORIES }
            ?: ComplaintFormatters.CATEGORIES.firstOrNull { rawText.uppercase().contains(it) }
            ?: fallback.suggestedCategory
        val urgency = extractJsonField(rawText, "urgency")
            ?.uppercase()
            ?.takeIf { it in ComplaintFormatters.URGENCIES }
            ?: ComplaintFormatters.URGENCIES.firstOrNull { rawText.uppercase().contains(it) }
            ?: fallback.suggestedUrgency
        val guidanceTip = extractJsonField(rawText, "guidanceTip")
            ?.takeIf { it.isNotBlank() }
            ?: defaultGuidanceTip(category, urgency)

        val detection = ComplaintVisionDetection(
            classId = -1,
            className = issueLabel.lowercase().replace(Regex("\\s+"), "_"),
            displayLabel = issueLabel,
            confidence = 0.85,
            category = category,
            urgency = urgency,
            guidanceTip = guidanceTip,
            normalizedBbox = emptyList()
        )
        return ComplaintVisionAnalysis(
            modelName = ComplaintVisionAnalysis.MODEL_GEMINI_VISION,
            imageWidth = 0,
            imageHeight = 0,
            inferenceMs = inferenceMs,
            detections = listOf(detection),
            suggestedCategory = category,
            suggestedUrgency = urgency,
            summary = summary,
            guidanceTip = guidanceTip,
            isGeminiFallback = true
        )
    }

    /**
     * Third-tier completely on-device ML Kit OCR fallback used only when both YOLO11 and
     * cloud Gemini Vision are unavailable. Returns null if no readable text is present.
     */
    suspend fun analyzePhotoWithOnDeviceOcr(
        context: Context,
        photoUri: Uri
    ): ComplaintVisionAnalysis? = withContext(Dispatchers.IO) {
        val startedNs = System.nanoTime()
        val image = InputImage.fromFilePath(context, photoUri)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val visionText = recognizer.process(image).await()
        val elapsedMs = ((System.nanoTime() - startedNs) / 1_000_000.0).coerceAtLeast(1.0)
        parseOcrPhotoAnalysis(visionText.text, elapsedMs)
    }

    internal fun parseOcrPhotoAnalysis(
        rawText: String,
        inferenceMs: Double = 0.0
    ): ComplaintVisionAnalysis? {
        val cleaned = rawText
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.length < 8) return null

        val triage = fallbackTriage(cleaned)
        val excerpt = if (cleaned.length > 120) "${cleaned.take(117)}..." else cleaned
        val label = "${ComplaintFormatters.categoryDisplayName(triage.suggestedCategory)} Document"
        val detection = ComplaintVisionDetection(
            classId = -1,
            className = "ocr_text",
            displayLabel = label,
            confidence = 0.7,
            category = triage.suggestedCategory,
            urgency = triage.suggestedUrgency,
            guidanceTip = triage.guidanceTip,
            normalizedBbox = emptyList()
        )
        return ComplaintVisionAnalysis(
            modelName = ComplaintVisionAnalysis.MODEL_ON_DEVICE_OCR,
            imageWidth = 0,
            imageHeight = 0,
            inferenceMs = inferenceMs,
            detections = listOf(detection),
            suggestedCategory = triage.suggestedCategory,
            suggestedUrgency = triage.suggestedUrgency,
            summary = "On-device OCR read: \"$excerpt\"",
            guidanceTip = triage.guidanceTip,
            isGeminiFallback = false
        )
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

        val extractedTip = extractJsonField(rawText, "guidanceTip")
            ?.takeIf { it.isNotBlank() }
            ?: defaultGuidanceTip(extractedCategory, extractedUrgency)

        return ComplaintTriageSuggestion(
            suggestedCategory = extractedCategory,
            suggestedUrgency = extractedUrgency,
            reason = extractedReason,
            source = source,
            guidanceTip = extractedTip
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
            source = ComplaintTriageSuggestion.SOURCE_ON_DEVICE,
            guidanceTip = defaultGuidanceTip(category, urgency)
        )
    }

    internal fun defaultGuidanceTip(category: String, urgency: String): String {
        if (category == Complaint.CATEGORY_GAS && urgency == Complaint.URGENCY_URGENT) {
            return "Shut off the main gas valve, avoid sparks or switches, and alert 24/7 Main Gate security immediately."
        }
        if (category == Complaint.CATEGORY_ELECTRICITY && urgency == Complaint.URGENCY_URGENT) {
            return "Keep clear of exposed wires, switch off the main breaker if safe, and alert Main Gate security immediately."
        }
        if (category == Complaint.CATEGORY_SECURITY && urgency == Complaint.URGENCY_URGENT) {
            return "Notify 24/7 Main Gate security immediately and note the exact street, time, and any CCTV landmarks."
        }
        return when (category) {
            Complaint.CATEGORY_WATER ->
                "Attach a clear photo of the leak, meter, or valve and mention best access hours for maintenance."
            Complaint.CATEGORY_ELECTRICITY ->
                "Mention whether the outage affects only your plot or the street pole, and attach a photo if safe."
            Complaint.CATEGORY_GAS ->
                "Mention your meter location and whether nearby plots are affected so the Sui Gas team can inspect quickly."
            Complaint.CATEGORY_SEWERAGE ->
                "Attach a clear photo of the drain or manhole and note the nearest plot/street junction."
            Complaint.CATEGORY_SECURITY ->
                "Include exact street/plot details and time of incident so Main Gate security can verify patrol & gate logs."
            Complaint.CATEGORY_ROAD ->
                "Attach a wide photo showing the street marker and damage so repair crew can locate and patch it."
            else ->
                "Attach a clear photo and include your availability so society staff can follow up smoothly."
        }
    }

    private fun extractJsonField(json: String, key: String): String? {
        val regex = Regex(""""$key"\s*:\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
        return regex.find(json)?.groupValues?.getOrNull(1)?.trim()
    }

    private fun containsAny(text: String, vararg needles: String): Boolean =
        needles.any { text.contains(it) }
}
