package com.kbgardens.ui.ai

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.firestore.FirebaseFirestore
import com.kbgardens.data.model.Bill
import com.kbgardens.data.model.Complaint
import com.kbgardens.data.model.User
import com.kbgardens.ui.bills.BillAnomalyDetector
import com.kbgardens.ui.bills.BillFormatters
import com.kbgardens.ui.complaints.ComplaintFormatters
import com.kbgardens.ui.settings.AppLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class FaqEntry(
    val question: String,
    val answer: String
)

data class SocietyFaqDocument(
    val societyName: String = "KB Gardens (Khuda Bakhsh Housing Project)",
    val location: String = "Near DHA Phase 6, Islamabad",
    val officeHours: String = "Monday to Saturday, 9:00 AM to 5:00 PM (closed on Sunday)",
    val faqs: List<FaqEntry> = emptyList()
)

data class AiReplyResult(
    val text: String,
    val isPrivacyRefusal: Boolean = false,
    val usedFallback: Boolean = false
)

data class AiConversationTurn(
    val isUser: Boolean,
    val text: String
)

/**
 * Resident AI assistant powered by Gemini via Firebase AI Logic (free Google AI backend,
 * protected by Firebase App Check), strictly grounded on the signed-in resident's own
 * bills, complaints, and official KB Gardens FAQ data.
 */
object KbAiAssistantService {

    private const val MODEL_NAME = "gemini-2.5-flash"
    private const val FAQ_ASSET_NAME = "society_faq.json"
    private const val COLLECTION_APP_CONFIG = "appConfig"
    private const val DOC_SOCIETY_FAQ = "societyFaq"

    suspend fun loadSocietyFaq(context: Context): SocietyFaqDocument = withContext(Dispatchers.IO) {
        val assetText = runCatching {
            context.assets.open(FAQ_ASSET_NAME).bufferedReader().use { it.readText() }
        }.getOrDefault("")
        val assetDoc = parseFaqJson(assetText)

        // Check optional Firestore override (allowed for signed-in users in firestore.rules)
        val firestoreDoc = runCatching {
            withTimeoutOrNull(2_000L) {
                val snap = FirebaseFirestore.getInstance()
                    .collection(COLLECTION_APP_CONFIG)
                    .document(DOC_SOCIETY_FAQ)
                    .get()
                    .await()
                if (!snap.exists()) return@withTimeoutOrNull null

                @Suppress("UNCHECKED_CAST")
                val rawFaqs = (snap.get("faqs") as? List<Map<String, Any?>>).orEmpty().mapNotNull { item ->
                    val q = item["q"]?.toString()?.trim().orEmpty()
                    val a = item["a"]?.toString()?.trim().orEmpty()
                    if (q.isNotEmpty() && a.isNotEmpty()) FaqEntry(q, a) else null
                }
                SocietyFaqDocument(
                    societyName = snap.getString("societyName")?.takeIf { it.isNotBlank() }
                        ?: assetDoc.societyName,
                    location = snap.getString("location")?.takeIf { it.isNotBlank() }
                        ?: assetDoc.location,
                    officeHours = snap.getString("officeHours")?.takeIf { it.isNotBlank() }
                        ?: assetDoc.officeHours,
                    faqs = if (rawFaqs.isNotEmpty()) rawFaqs else assetDoc.faqs
                )
            }
        }.getOrNull()

        firestoreDoc ?: assetDoc
    }

    suspend fun generateReply(
        query: String,
        history: List<AiConversationTurn>,
        resident: User?,
        bills: List<Bill>,
        complaints: List<Complaint>,
        faqDoc: SocietyFaqDocument,
        languageCode: String
    ): AiReplyResult {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            val prompt = if (isUrduRequest(trimmed, languageCode)) {
                "براہ کرم اپنے بلوں، شکایات یا سوسائٹی کے بارے میں کوئی سوال لکھیں۔"
            } else {
                "Please enter a question about your bills, complaints, or KB Gardens FAQs."
            }
            return AiReplyResult(text = prompt)
        }

        if (isRequestingOtherResidentData(trimmed, resident)) {
            return AiReplyResult(
                text = privacyRefusalMessage(isUrduRequest(trimmed, languageCode)),
                isPrivacyRefusal = true
            )
        }

        val systemInstructionText = buildSystemInstruction(
            resident = resident,
            bills = bills,
            complaints = complaints,
            faqDoc = faqDoc,
            preferredLanguageCode = languageCode
        )

        return withContext(Dispatchers.IO) {
            try {
                val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                    modelName = MODEL_NAME,
                    systemInstruction = content { text(systemInstructionText) },
                    generationConfig = generationConfig {
                        temperature = 0.25f
                        maxOutputTokens = 700
                    }
                )

                val chatHistory: List<Content> = history
                    .takeLast(8)
                    .map { turn ->
                        content(role = if (turn.isUser) "user" else "model") {
                            text(turn.text)
                        }
                    }

                val chat = model.startChat(history = chatHistory)
                val response = withTimeoutOrNull(18_000L) {
                    chat.sendMessage(trimmed)
                }
                val replyText = response?.text?.trim().orEmpty()
                if (replyText.isNotEmpty()) {
                    AiReplyResult(text = replyText, isPrivacyRefusal = false, usedFallback = false)
                } else {
                    AiReplyResult(
                        text = buildGroundedFallbackReply(
                            query = trimmed,
                            bills = bills,
                            complaints = complaints,
                            faqDoc = faqDoc,
                            urdu = isUrduRequest(trimmed, languageCode)
                        ),
                        usedFallback = true
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                AiReplyResult(
                    text = buildGroundedFallbackReply(
                        query = trimmed,
                        bills = bills,
                        complaints = complaints,
                        faqDoc = faqDoc,
                        urdu = isUrduRequest(trimmed, languageCode)
                    ),
                    usedFallback = true
                )
            }
        }
    }

    /**
     * Guardrail detecting attempts to view another resident's or another plot's private data.
     * General questions about society amenities or admin-listed "available for sale" plots are allowed.
     */
    internal fun isRequestingOtherResidentData(query: String, resident: User?): Boolean {
        val lower = query.lowercase()
        val explicitOtherResidentKeywords = listOf(
            "other resident", "another resident", "neighbor", "neighbour",
            "other plot", "another plot", "someone else", "all residents",
            "everyone's bill", "every resident", "all plots' bill",
            "owner of plot", "who lives in", "who owns plot",
            "resident phone", "resident email", "resident cnic",
            "دوسرے رہائشی", "پڑوسی", "کسی اور کا بل", "دوسرے پلاٹ کا", "تمام رہائشیوں"
        )
        if (explicitOtherResidentKeywords.any { lower.contains(it) }) {
            return true
        }

        // Check if resident explicitly references a specific plot number/street belonging to someone else
        // combined with personal data terms (bill, payment, complaint, owner, phone, dues).
        val mentionsPrivateRecordTopic = listOf(
            "bill", "due", "paid", "payment", "complaint", "owner", "phone", "cnic", "email", "balance",
            "بل", "ادائیگی", "شکایت", "مالک", "فون"
        ).any { lower.contains(it) }

        if (!mentionsPrivateRecordTopic) return false

        val ownPlotId = resident?.plotId.orEmpty().lowercase()
        val ownPlotNumber = Regex("""(?:st#?\d+[_\s-]*)?(\d+)$""", RegexOption.IGNORE_CASE)
            .find(ownPlotId)?.groupValues?.getOrNull(1)

        val referencedPlotNumber = Regex("""\bplot\s*(?:#|no\.?\s*)?(\d+)\b""", RegexOption.IGNORE_CASE)
            .find(lower)?.groupValues?.getOrNull(1)

        val referencedStreet = Regex("""\bst(?:reet)?\s*#?\s*(\d+)\b""", RegexOption.IGNORE_CASE)
            .find(lower)?.groupValues?.getOrNull(1)
        val ownStreetNumber = Regex("""st#?(\d+)""", RegexOption.IGNORE_CASE)
            .find(ownPlotId)?.groupValues?.getOrNull(1)

        if (referencedPlotNumber != null && ownPlotNumber != null && referencedPlotNumber != ownPlotNumber) {
            return true
        }
        if (referencedStreet != null && ownStreetNumber != null && referencedStreet != ownStreetNumber) {
            return true
        }
        return false
    }

    internal fun privacyRefusalMessage(urdu: Boolean): String = if (urdu) {
        "معذرت، رازداری (Privacy) کے اصولوں کے تحت میں کسی دوسرے رہائشی یا پلاٹ کے بل، ادائیگیاں، شکایات یا ذاتی تفصیلات نہیں دکھا سکتا۔ میں صرف آپ کے اپنے پلاٹ کے ڈیٹا اور سوسائٹی کے عمومی سوالات میں مدد کر سکتا ہوں۔"
    } else {
        "Sorry, for resident privacy and security, I can only access and answer questions about your own assigned plot's bills and complaints, plus official KB Gardens FAQs. I cannot share other residents' data."
    }

    internal fun buildSystemInstruction(
        resident: User?,
        bills: List<Bill>,
        complaints: List<Complaint>,
        faqDoc: SocietyFaqDocument,
        preferredLanguageCode: String
    ): String {
        val anomalies = BillAnomalyDetector.findAnomalousBills(bills)
        return buildString {
            appendLine("You are the official AI Assistant for ${faqDoc.societyName} (${faqDoc.location}).")
            appendLine("Office hours: ${faqDoc.officeHours}")
            appendLine()
            appendLine("STRICT RULES:")
            appendLine("1. PRIVACY: You MUST ONLY discuss the signed-in resident's own plot data shown below and the official FAQs. Strictly REFUSE any request to reveal, guess, compare, or list another resident's or another plot's bills, payments, complaints, ownership, or contact details.")
            appendLine("2. GROUNDING: Only cite facts, amounts (PKR), statuses, and dates present below. Never invent bills, receipts, dates, or financial returns.")
            appendLine("3. LANGUAGE: Reply in the user's language (Urdu or English). If the user's app language is '${preferredLanguageCode}' and the message is ambiguous, reply in ${if (preferredLanguageCode == AppLanguage.URDU.code) "Urdu" else "English"}.")
            appendLine("4. CONCISENESS: Be clear, polite, and practical.")
            appendLine()
            appendLine("=== SIGNED-IN RESIDENT PROFILE ===")
            if (resident == null) {
                appendLine("Resident: Not signed in")
            } else {
                appendLine("Name: ${resident.name ?: "Resident"}")
                appendLine("Assigned Plot ID: ${resident.plotId ?: "None assigned"}")
            }
            appendLine()
            appendLine("=== RESIDENT'S BILLS (${bills.size}) ===")
            if (bills.isEmpty()) {
                appendLine("No bills recorded for this plot.")
            } else {
                bills.take(25).forEach { bill ->
                    val alert = bill.id?.let { anomalies[it] }
                    val anomalyNote = if (alert != null) " | ANOMALY: ${alert.formatBannerText()}" else ""
                    appendLine(
                        "- [${bill.status}] ${BillFormatters.utilityDisplayName(bill.utilityType)} | Month: ${bill.billingMonth ?: "—"} | Amount: ${BillFormatters.formatPkr(bill.amountPkr)} | Due: ${BillFormatters.formatDateUtc(bill.dueDate)}$anomalyNote"
                    )
                }
            }
            appendLine()
            appendLine("=== RESIDENT'S COMPLAINTS (${complaints.size}) ===")
            if (complaints.isEmpty()) {
                appendLine("No complaints submitted by this plot.")
            } else {
                complaints.take(20).forEach { c ->
                    val remarks = c.adminRemarks?.takeIf { it.isNotBlank() }?.let { " | Admin Reply: $it" } ?: ""
                    val urg = c.urgency?.takeIf { it.isNotBlank() } ?: "MEDIUM"
                    appendLine(
                        "- [${c.status} / Urgency: $urg] ${ComplaintFormatters.categoryDisplayName(c.category)}: ${c.description ?: ""}$remarks"
                    )
                }
            }
            appendLine()
            appendLine("=== OFFICIAL KB GARDENS FAQS ===")
            faqDoc.faqs.forEachIndexed { idx, entry ->
                appendLine("${idx + 1}. Q: ${entry.question}")
                appendLine("   A: ${entry.answer}")
            }
        }
    }

    internal fun buildGroundedFallbackReply(
        query: String,
        bills: List<Bill>,
        complaints: List<Complaint>,
        faqDoc: SocietyFaqDocument,
        urdu: Boolean
    ): String {
        val lower = query.lowercase()
        val asksAboutBills = listOf("bill", "due", "pay", "unpaid", "pkr", "amount", "بل", "واجب", "ادائیگی").any { lower.contains(it) }
        val asksAboutComplaints = listOf("complaint", "issue", "status", "water", "electric", "gas", "شکایت", "شکایات").any { lower.contains(it) }

        if (asksAboutBills) {
            val unpaid = bills.filter { it.status == Bill.STATUS_UNPAID }
            val totalDue = unpaid.sumOf { it.amountPkr }
            val anomalies = BillAnomalyDetector.findAnomalousBills(bills)
            return if (urdu) {
                buildString {
                    append("آپ کے پلاٹ کے کل ${bills.size} بل ریکارڈ پر ہیں، جن میں سے ${unpaid.size} بل واجب الادا ہیں (کل رقم: ${BillFormatters.formatPkr(totalDue)})۔")
                    unpaid.take(3).forEach {
                        append("\n• ${BillFormatters.utilityDisplayName(it.utilityType)} (${it.billingMonth ?: "—"}): ${BillFormatters.formatPkr(it.amountPkr)}")
                    }
                    if (anomalies.isNotEmpty()) {
                        append("\nنوٹ: ${anomalies.size} بل 3 ماہ کے اوسط سے 40% سے زیادہ ہیں، براہ کرم بل کی تفصیلات چیک کریں۔")
                    }
                }
            } else {
                buildString {
                    append("You have ${bills.size} bill(s) on record, with ${unpaid.size} unpaid totaling ${BillFormatters.formatPkr(totalDue)}.")
                    unpaid.take(4).forEach {
                        append("\n• ${BillFormatters.utilityDisplayName(it.utilityType)} (${it.billingMonth ?: "—"}): ${BillFormatters.formatPkr(it.amountPkr)}, due ${BillFormatters.formatDateUtc(it.dueDate)}")
                    }
                    if (anomalies.isNotEmpty()) {
                        append("\nNote: ${anomalies.size} bill(s) are flagged as >40% above your 3-month average.")
                    }
                }
            }
        }

        if (asksAboutComplaints) {
            val openCount = complaints.count { it.status != Complaint.STATUS_RESOLVED }
            return if (urdu) {
                buildString {
                    append("آپ کی کل ${complaints.size} شکایات درج ہیں، جن میں سے $openCount ابھی زیرِ کارروائی/کھلی ہیں۔")
                    complaints.take(3).forEach {
                        append("\n• [${it.status}] ${ComplaintFormatters.categoryDisplayName(it.category)}: ${it.description?.take(60) ?: ""}")
                    }
                }
            } else {
                buildString {
                    append("You have ${complaints.size} complaint(s), including $openCount active (OPEN / IN_PROGRESS).")
                    complaints.take(4).forEach {
                        append("\n• [${it.status}] ${ComplaintFormatters.categoryDisplayName(it.category)}: ${it.description?.take(70) ?: ""}")
                    }
                }
            }
        }

        val matchingFaq = faqDoc.faqs.firstOrNull { entry ->
            val qWords = entry.question.lowercase().split(Regex("\\W+")).filter { it.length >= 4 }
            qWords.any { lower.contains(it) }
        }
        if (matchingFaq != null) {
            return "${matchingFaq.question}\n${matchingFaq.answer}"
        }

        return if (urdu) {
            "${faqDoc.societyName} (${faqDoc.location})\nدفتری اوقات: ${faqDoc.officeHours}\nآپ اپنے بلوں، شکایات یا سوسائٹی کی سہولیات کے بارے میں پوچھ سکتے ہیں۔"
        } else {
            "${faqDoc.societyName} (${faqDoc.location})\nOffice Hours: ${faqDoc.officeHours}\nYou can ask me about your unpaid bills, complaint statuses, payment methods, or society amenities."
        }
    }

    internal fun parseFaqJson(rawJson: String): SocietyFaqDocument {
        if (rawJson.isBlank()) return SocietyFaqDocument()
        val societyName = extractTopString(rawJson, "societyName")
            ?: "KB Gardens (Khuda Bakhsh Housing Project)"
        val location = extractTopString(rawJson, "location")
            ?: "Near DHA Phase 6, Islamabad"
        val officeHours = extractTopString(rawJson, "officeHours")
            ?: "Monday to Saturday, 9:00 AM to 5:00 PM (closed on Sunday)"

        val faqRegex = Regex(
            """"q"\s*:\s*"((?:\\.|[^"\\])*)"\s*,\s*"a"\s*:\s*"((?:\\.|[^"\\])*)"""",
            setOf(RegexOption.DOT_MATCHES_ALL)
        )
        val entries = faqRegex.findAll(rawJson).map { match ->
            FaqEntry(
                question = unescapeJsonString(match.groupValues[1]),
                answer = unescapeJsonString(match.groupValues[2])
            )
        }.toList()

        return SocietyFaqDocument(
            societyName = societyName,
            location = location,
            officeHours = officeHours,
            faqs = entries
        )
    }

    internal fun isUrduRequest(query: String, preferredLanguageCode: String): Boolean {
        val hasArabicScript = query.any { ch -> ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' }
        if (hasArabicScript) return true
        val lower = query.lowercase()
        val romanUrduMarkers = listOf("mera", "meri", "mere", "kitna", "kitne", "kya", "hai", "hain", "bijli", "pani")
        if (romanUrduMarkers.any { Regex("""\b$it\b""").containsMatchIn(lower) }) return true
        return preferredLanguageCode == AppLanguage.URDU.code
    }

    private fun extractTopString(rawJson: String, key: String): String? {
        val regex = Regex(""""$key"\s*:\s*"((?:\\.|[^"\\])*)"""")
        return regex.find(rawJson)?.groupValues?.getOrNull(1)?.let(::unescapeJsonString)
    }

    private fun unescapeJsonString(raw: String): String = raw
        .replace("\\\"", "\"")
        .replace("\\n", "\n")
        .replace("\\\\", "\\")
}
