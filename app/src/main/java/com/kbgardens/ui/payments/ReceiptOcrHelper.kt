package com.kbgardens.ui.payments

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

data class ReceiptOcrResult(
    val amountPkr: Double?,
    val transactionId: String?,
    val rawText: String
)

/**
 * On-device ML Kit OCR helper for extracting payment amount and transaction ID
 * from uploaded bank / Raast / EasyPaisa / JazzCash receipt screenshots.
 */
object ReceiptOcrHelper {

    private val LABELED_TID_REGEX = Regex(
        pattern = """(?im)(?:trx\.?\s*id|txn\.?\s*id|transaction\s*(?:id|no|ref|#)?|tid|ref(?:erence)?\s*(?:id|no|#)?|rrn|stan|receipt\s*(?:id|no|#))\s*[:#\-\s]*([A-Z0-9][A-Z0-9\-_]{5,29})""",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
    )

    private val STANDALONE_TID_REGEX = Regex("""\b\d{10,20}\b""")

    private val CURRENCY_PREFIX_AMOUNT_REGEX = Regex(
        pattern = """(?i)(?:pkr|rs\.?)\s*[:.]?\s*([0-9]{1,3}(?:,[0-9]{3})+(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)"""
    )

    private val CURRENCY_SUFFIX_AMOUNT_REGEX = Regex(
        pattern = """(?i)([0-9]{1,3}(?:,[0-9]{3})+|[0-9]+(?:\.[0-9]{1,2})?)\s*(?:pkr|rs\.?)\b"""
    )

    private val LABELED_AMOUNT_REGEX = Regex(
        pattern = """(?im)(?:total\s*amount|amount\s*paid|transfer\s*amount|bill\s*amount|amount|total)\s*[:\-]?\s*(?:pkr|rs\.?)?\s*([0-9]{1,3}(?:,[0-9]{3})+|[0-9]+(?:\.[0-9]{1,2})?)"""
    )

    suspend fun recognizeFromUri(context: Context, uri: Uri): ReceiptOcrResult {
        val image = InputImage.fromFilePath(context, uri)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val visionText = recognizer.process(image).await()
        return parseReceiptText(visionText.text)
    }

    /**
     * Parses raw OCR text to extract the most likely Transaction ID and PKR amount.
     */
    fun parseReceiptText(rawText: String): ReceiptOcrResult {
        if (rawText.isBlank()) {
            return ReceiptOcrResult(amountPkr = null, transactionId = null, rawText = rawText)
        }

        val tid = extractTransactionId(rawText)
        val amount = extractAmountPkr(rawText, excludeTid = tid)
        return ReceiptOcrResult(
            amountPkr = amount,
            transactionId = tid,
            rawText = rawText
        )
    }

    private fun extractTransactionId(rawText: String): String? {
        val labeledMatch = LABELED_TID_REGEX.findAll(rawText)
            .map { it.groupValues[1].trim() }
            .firstOrNull { candidate ->
                candidate.length >= 6 &&
                    candidate.any { ch -> ch.isDigit() } &&
                    !candidate.equals("PKR", ignoreCase = true)
            }
        if (labeledMatch != null) return labeledMatch

        val standalone = STANDALONE_TID_REGEX.findAll(rawText)
            .map { it.value }
            .firstOrNull { digits ->
                // Avoid matching Pakistani mobile numbers like 03001234567 (11 digits starting with 03)
                !(digits.length == 11 && digits.startsWith("03"))
            }
        return standalone
    }

    private fun extractAmountPkr(rawText: String, excludeTid: String?): Double? {
        val candidates = mutableListOf<Double>()

        listOf(CURRENCY_PREFIX_AMOUNT_REGEX, CURRENCY_SUFFIX_AMOUNT_REGEX, LABELED_AMOUNT_REGEX)
            .forEach { regex ->
                regex.findAll(rawText).forEach { match ->
                    val rawNumber = extractMatchedNumber(match.value) ?: return@forEach
                    if (excludeTid != null && rawNumber.replace(",", "") == excludeTid) {
                        return@forEach
                    }
                    val parsed = rawNumber.replace(",", "").toDoubleOrNull()
                    if (parsed != null && parsed > 0.0 && parsed < 50_000_000.0) {
                        candidates.add(parsed)
                    }
                }
            }

        return candidates.firstOrNull()
    }

    private fun extractMatchedNumber(snippet: String): String? {
        return Regex("""([0-9]{1,3}(?:,[0-9]{3})+(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)""")
            .find(snippet)
            ?.value
    }
}
