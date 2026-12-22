package com.kbgardens.ui.ai

import android.content.Context
import android.graphics.Bitmap
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.firestore.FirebaseFirestore
import com.kbgardens.data.model.Announcement
import com.kbgardens.data.model.Bill
import com.kbgardens.data.model.Complaint
import com.kbgardens.data.model.Payment
import com.kbgardens.data.model.PaymentAccountSettings
import com.kbgardens.data.model.User
import com.kbgardens.data.repo.SocietyMapRepository
import com.kbgardens.ui.bills.BillAnomalyDetector
import com.kbgardens.ui.bills.BillFormatters
import com.kbgardens.ui.complaints.ComplaintFormatters
import com.kbgardens.ui.map.AmenityMarker
import com.kbgardens.ui.payments.PaymentFormatters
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

enum class AiGuidanceDestination {
    OPEN_BILLS,
    PAY_BILL,
    OPEN_PAYMENT_HISTORY,
    OPEN_COMPLAINTS,
    OPEN_SOCIETY_MAP,
    OPEN_INVEST
}

data class AiGuidanceAction(
    val destination: AiGuidanceDestination,
    val label: String,
    val billId: String? = null
)

data class ProactiveGuidanceTip(
    val id: String,
    val title: String,
    val detail: String,
    val isUrgent: Boolean = false,
    val action: AiGuidanceAction? = null,
    val suggestedPrompt: String? = null
)

data class AiReplyResult(
    val text: String,
    val isPrivacyRefusal: Boolean = false,
    val usedFallback: Boolean = false,
    val actions: List<AiGuidanceAction> = emptyList(),
    val followUpPrompts: List<String> = emptyList()
)

data class AiConversationTurn(
    val isUser: Boolean,
    val text: String
)

/**
 * Resident AI assistant powered by Gemini via Firebase AI Logic (free Google AI backend,
 * protected by Firebase App Check), strictly grounded on the signed-in resident's own
 * bills, payments, complaints, society payment settings, announcements, amenities,
 * and official KB Gardens FAQ data, with proactive step-by-step in-app guidance.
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

    suspend fun loadSocietyAmenities(context: Context): List<AmenityMarker> = withContext(Dispatchers.IO) {
        runCatching {
            SocietyMapRepository().loadMapConfigFromAssets(context).amenities
        }.getOrDefault(emptyList())
    }

    suspend fun generateReply(
        query: String,
        history: List<AiConversationTurn>,
        resident: User?,
        bills: List<Bill>,
        complaints: List<Complaint>,
        faqDoc: SocietyFaqDocument,
        languageCode: String,
        payments: List<Payment> = emptyList(),
        paymentSettings: PaymentAccountSettings? = null,
        announcements: List<Announcement> = emptyList(),
        amenities: List<AmenityMarker> = emptyList(),
        photoBitmap: Bitmap? = null,
        hasPhotoAttachment: Boolean = photoBitmap != null
    ): AiReplyResult {
        val trimmed = query.trim()
        val urdu = isUrduRequest(trimmed, languageCode)
        if (trimmed.isEmpty() && !hasPhotoAttachment) {
            val prompt = if (urdu) {
                "براہ کرم اپنے بلوں، ادائیگیوں، شکایات یا سوسائٹی کی رہنمائی کے بارے میں سوال لکھیں۔"
            } else {
                "Please enter a question about your bills, payments, complaints, or KB Gardens guidance."
            }
            return AiReplyResult(
                text = prompt,
                followUpPrompts = buildContextualQuickPrompts(
                    bills = bills,
                    payments = payments,
                    complaints = complaints,
                    announcements = announcements,
                    urdu = urdu
                ).take(3)
            )
        }

        val effectiveQuery = if (trimmed.isNotEmpty()) {
            trimmed
        } else {
            defaultLivePhotoPrompt(urdu)
        }

        if (isRequestingOtherResidentData(effectiveQuery, resident)) {
            return AiReplyResult(
                text = privacyRefusalMessage(urdu),
                isPrivacyRefusal = true,
                followUpPrompts = defaultSafePrompts(urdu)
            )
        }

        val systemInstructionText = buildSystemInstruction(
            resident = resident,
            bills = bills,
            complaints = complaints,
            faqDoc = faqDoc,
            preferredLanguageCode = languageCode,
            payments = payments,
            paymentSettings = paymentSettings,
            announcements = announcements,
            amenities = amenities
        )

        return withContext(Dispatchers.IO) {
            try {
                val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                    modelName = MODEL_NAME,
                    systemInstruction = content { text(systemInstructionText) },
                    generationConfig = generationConfig {
                        temperature = 0.25f
                        maxOutputTokens = 900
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
                val userContent = content("user") {
                    if (photoBitmap != null) {
                        image(photoBitmap)
                    }
                    text(effectiveQuery)
                }
                val timeoutMs = if (photoBitmap != null) 25_000L else 18_000L
                val response = withTimeoutOrNull(timeoutMs) {
                    chat.sendMessage(userContent)
                }
                val replyText = response?.text?.trim().orEmpty()
                if (replyText.isNotEmpty()) {
                    AiReplyResult(
                        text = replyText,
                        isPrivacyRefusal = false,
                        usedFallback = false,
                        actions = resolveGuidanceActions(
                            query = effectiveQuery,
                            replyText = replyText,
                            bills = bills,
                            payments = payments,
                            complaints = complaints,
                            urdu = urdu,
                            hasPhotoAttachment = hasPhotoAttachment
                        ),
                        followUpPrompts = resolveFollowUpPrompts(
                            query = effectiveQuery,
                            bills = bills,
                            payments = payments,
                            complaints = complaints,
                            announcements = announcements,
                            urdu = urdu,
                            hasPhotoAttachment = hasPhotoAttachment
                        )
                    )
                } else {
                    buildFallbackResult(
                        query = effectiveQuery,
                        bills = bills,
                        complaints = complaints,
                        faqDoc = faqDoc,
                        urdu = urdu,
                        payments = payments,
                        paymentSettings = paymentSettings,
                        announcements = announcements,
                        amenities = amenities,
                        hasPhotoAttachment = hasPhotoAttachment
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                buildFallbackResult(
                    query = effectiveQuery,
                    bills = bills,
                    complaints = complaints,
                    faqDoc = faqDoc,
                    urdu = urdu,
                    payments = payments,
                    paymentSettings = paymentSettings,
                    announcements = announcements,
                    amenities = amenities,
                    hasPhotoAttachment = hasPhotoAttachment
                )
            }
        }
    }

    private fun buildFallbackResult(
        query: String,
        bills: List<Bill>,
        complaints: List<Complaint>,
        faqDoc: SocietyFaqDocument,
        urdu: Boolean,
        payments: List<Payment>,
        paymentSettings: PaymentAccountSettings?,
        announcements: List<Announcement>,
        amenities: List<AmenityMarker>,
        hasPhotoAttachment: Boolean = false
    ): AiReplyResult {
        val text = buildGroundedFallbackReply(
            query = query,
            bills = bills,
            complaints = complaints,
            faqDoc = faqDoc,
            urdu = urdu,
            payments = payments,
            paymentSettings = paymentSettings,
            announcements = announcements,
            amenities = amenities,
            hasPhotoAttachment = hasPhotoAttachment
        )
        return AiReplyResult(
            text = text,
            usedFallback = true,
            actions = resolveGuidanceActions(
                query = query,
                replyText = text,
                bills = bills,
                payments = payments,
                complaints = complaints,
                urdu = urdu,
                hasPhotoAttachment = hasPhotoAttachment
            ),
            followUpPrompts = resolveFollowUpPrompts(
                query = query,
                bills = bills,
                payments = payments,
                complaints = complaints,
                announcements = announcements,
                urdu = urdu,
                hasPhotoAttachment = hasPhotoAttachment
            )
        )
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
        "Sorry, for resident privacy and security, I can only access and answer questions about your own assigned plot's bills, payments, and complaints, plus official KB Gardens FAQs. I cannot share other residents' data."
    }

    internal fun buildSystemInstruction(
        resident: User?,
        bills: List<Bill>,
        complaints: List<Complaint>,
        faqDoc: SocietyFaqDocument,
        preferredLanguageCode: String,
        payments: List<Payment> = emptyList(),
        paymentSettings: PaymentAccountSettings? = null,
        announcements: List<Announcement> = emptyList(),
        amenities: List<AmenityMarker> = emptyList()
    ): String {
        val anomalies = BillAnomalyDetector.findAnomalousBills(bills)
        return buildString {
            appendLine("You are the official AI Assistant & Resident Guide for ${faqDoc.societyName} (${faqDoc.location}).")
            appendLine("Office hours: ${faqDoc.officeHours}")
            appendLine()
            appendLine("STRICT RULES:")
            appendLine("1. PRIVACY: You MUST ONLY discuss the signed-in resident's own plot data shown below and official society info/FAQs. Strictly REFUSE any request to reveal, guess, compare, or list another resident's or another plot's bills, payments, complaints, ownership, or contact details.")
            appendLine("2. GROUNDING: Only cite facts, amounts (PKR), account numbers, statuses, timings, and dates present below. Never invent bills, receipts, dates, account numbers, or projected financial returns.")
            appendLine("3. LANGUAGE: Reply in the user's language (Urdu or English). If the user's app language is '${preferredLanguageCode}' and the message is ambiguous, reply in ${if (preferredLanguageCode == AppLanguage.URDU.code) "Urdu" else "English"}.")
            appendLine("4. ACTIONABLE GUIDANCE: Always give clear, step-by-step guidance on what the resident should do next inside the app (which tab/screen to open, what to verify, or safety precautions). Keep responses structured with concise bullets or numbered steps.")
            appendLine("5. INVEST DISCLAIMER: For property/investment questions, point to the Map and Invest tabs and remind that listings are admin-entered prices only (not financial advice).")
            appendLine("6. LIVE PHOTO INSPECTION: When a resident captures a live photo (utility meter, paper bill, transfer receipt, notice, or maintenance/safety issue), describe clearly what is visible, highlight any legible amounts/dates/safety risks without guessing blurry text, and recommend the next in-app step (Pay Bill, Payment History, or Submit Complaint).")
            appendLine()
            appendLine("=== APP NAVIGATION & WORKFLOW GUIDE ===")
            appendLine("- Home tab: Billing summary, due-date countdown, quick services, and Society Announcements.")
            appendLine("- Bills tab -> tap bill -> Pay Now: Pay via Online Gateway tab or Manual Transfer (Bank / Raast / Mobile Wallet) with receipt image upload (on-device OCR auto-fills TID and amount). Rejected bills show Resubmit with the admin's rejection reason.")
            appendLine("- Payment History & Receipts: Track PENDING / APPROVED / REJECTED payments and download or share official PDF receipts for approved/paid bills.")
            appendLine("- Complaints tab -> + button: Describe issue (AI Suggest auto-triage category, urgency, and safety tips), attach optional photo, and track OPEN -> IN_PROGRESS -> RESOLVED updates & admin remarks.")
            appendLine("- Map tab: Pinch-zoom Master Plan (St#1–St#11), amenity timings/locations, and available-for-sale plots.")
            appendLine("- Invest tab: Filter admin-entered property listings by budget, goal (Live/Rent/Resale), and timeline, and send inquiries to administration.")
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
                    val overdueNote = if (BillFormatters.isBillOverdue(bill)) " | OVERDUE" else ""
                    val alert = bill.id?.let { anomalies[it] }
                    val anomalyNote = if (alert != null) " | ANOMALY: ${alert.formatBannerText()}" else ""
                    appendLine(
                        "- [${bill.status}$overdueNote] ${BillFormatters.utilityDisplayName(bill.utilityType)} | Month: ${bill.billingMonth ?: "—"} | Amount: ${BillFormatters.formatPkr(bill.amountPkr)} | Due: ${BillFormatters.formatDateUtc(bill.dueDate)}$anomalyNote"
                    )
                }
            }
            appendLine()
            appendLine("=== RESIDENT'S PAYMENTS (${payments.size}) ===")
            if (payments.isEmpty()) {
                appendLine("No payment records submitted for this plot yet.")
            } else {
                payments.take(20).forEach { p ->
                    val rej = p.rejectionReason?.takeIf { it.isNotBlank() }?.let { " | Rejection Reason: $it" } ?: ""
                    val rcpt = if (PaymentFormatters.isSettled(p)) {
                        " | Receipt#: ${PaymentFormatters.resolveReceiptNumber(p)}"
                    } else ""
                    val ref = p.referenceNumber?.takeIf { it.isNotBlank() }?.let { " | Ref: $it" } ?: ""
                    appendLine(
                        "- [${p.status}] ${PaymentFormatters.formatBillLabel(p)} | ${PaymentFormatters.methodDisplayName(p.method)} | ${BillFormatters.formatPkr(p.amountPkr)}$ref$rcpt$rej"
                    )
                }
            }
            appendLine()
            appendLine("=== OFFICIAL SOCIETY PAYMENT ACCOUNTS ===")
            if (!PaymentFormatters.hasAnyConfiguredAccount(paymentSettings)) {
                appendLine("Manual transfer account details are viewable on the Pay Bill screen once configured by Admin.")
            } else {
                paymentSettings?.let { s ->
                    if (PaymentFormatters.hasBankDetails(s)) {
                        appendLine("- Bank Transfer: ${s.bankName ?: ""} | Title: ${s.bankAccountTitle ?: ""} | Account: ${s.bankAccountNumber ?: ""} | IBAN: ${s.bankIban ?: ""}")
                    }
                    if (PaymentFormatters.hasRaastDetails(s)) {
                        appendLine("- Raast: ID ${s.raastId ?: ""} | Title: ${s.raastTitle ?: ""}")
                    }
                    if (PaymentFormatters.hasWalletDetails(s)) {
                        appendLine("- Mobile Wallet (${s.walletProvider ?: "Wallet"}): ${s.walletNumber ?: ""} | Title: ${s.walletAccountTitle ?: ""}")
                    }
                    s.paymentInstructions?.takeIf { it.isNotBlank() }?.let {
                        appendLine("- Admin Instructions: $it")
                    }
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
            if (announcements.isNotEmpty()) {
                appendLine()
                appendLine("=== RECENT SOCIETY ANNOUNCEMENTS (${announcements.size}) ===")
                announcements.take(6).forEach { a ->
                    val pinTag = if (a.isPinned) "PINNED " else ""
                    appendLine("- [$pinTag${a.priority ?: Announcement.PRIORITY_NORMAL} / ${a.category ?: Announcement.CATEGORY_NOTICE}] ${a.title ?: ""}: ${a.body ?: ""}")
                }
            }
            if (amenities.isNotEmpty()) {
                appendLine()
                appendLine("=== SOCIETY AMENITIES & TIMINGS ===")
                amenities.forEach { m ->
                    appendLine("- ${m.title}: ${m.timings} | Location: ${m.locationHint} | ${m.description}")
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

    /**
     * Generates prioritized, actionable guidance tips from the resident's live plot context
     * to display as proactive guidance cards in the AI Assistant screen.
     */
    internal fun buildProactiveGuidance(
        resident: User?,
        bills: List<Bill>,
        payments: List<Payment>,
        complaints: List<Complaint>,
        announcements: List<Announcement>,
        urdu: Boolean
    ): List<ProactiveGuidanceTip> {
        if (resident?.plotId.isNullOrBlank()) {
            return listOf(
                ProactiveGuidanceTip(
                    id = "no_plot",
                    title = if (urdu) "پلاٹ تفویض نہیں ہوا" else "Plot Assignment Needed",
                    detail = if (urdu) {
                        "آپ کے اکاؤنٹ سے ابھی کوئی پلاٹ منسلک نہیں۔ بلز اور شکایات کے لیے انتظامیہ سے رابطہ کریں یا نقشہ اور سرمایہ کاری ٹیب دیکھیں۔"
                    } else {
                        "No plot is linked to your profile yet. Contact administration for assignment, or explore the Map & Invest tabs."
                    },
                    action = AiGuidanceAction(
                        destination = AiGuidanceDestination.OPEN_SOCIETY_MAP,
                        label = if (urdu) "نقشہ دیکھیں" else "Open Map"
                    ),
                    suggestedPrompt = if (urdu) "سوسائٹی کے دفتری اوقات کیا ہیں؟" else "How do I use this app?"
                )
            )
        }

        val tips = mutableListOf<ProactiveGuidanceTip>()

        // 1. Rejected manual payment requiring resubmission
        val unpaidBills = bills.filter { it.status == Bill.STATUS_UNPAID }
        val rejectedPair = unpaidBills.firstNotNullOfOrNull { bill ->
            PaymentFormatters.latestRejectedPaymentForBill(payments, bill)?.let { bill to it }
        }
        if (rejectedPair != null) {
            val (bill, payment) = rejectedPair
            val billName = BillFormatters.utilityDisplayName(bill.utilityType)
            val reason = payment.rejectionReason?.takeIf { it.isNotBlank() }
                ?: if (urdu) "رسید یا ٹرانزیکشن آئی ڈی کی تصدیق نہیں ہو سکی" else "Receipt or Transaction ID could not be verified"
            tips += ProactiveGuidanceTip(
                id = "rejected_payment",
                title = if (urdu) "مسترد شدہ ادائیگی دوبارہ جمع کرائیں" else "Resubmit Rejected $billName Payment",
                detail = if (urdu) "وجہ: $reason۔ واضح رسید اور درست TID کے ساتھ دوبارہ جمع کرائیں۔" else "Reason: $reason. Tap to upload a clearer receipt and exact TID.",
                isUrgent = true,
                action = bill.id?.let {
                    AiGuidanceAction(
                        destination = AiGuidanceDestination.PAY_BILL,
                        label = if (urdu) "دوبارہ جمع کریں" else "Resubmit",
                        billId = it
                    )
                },
                suggestedPrompt = if (urdu) "میری مسترد شدہ ادائیگی کیسے ٹھیک کروں؟" else "How do I fix my rejected payment?"
            )
        }

        // 2. Overdue or unpaid bills
        if (unpaidBills.isNotEmpty()) {
            val overdueCount = unpaidBills.count { BillFormatters.isBillOverdue(it) }
            val totalDue = unpaidBills.sumOf { it.amountPkr }
            val priorityBill = unpaidBills
                .sortedWith(compareByDescending<Bill> { BillFormatters.isBillOverdue(it) }.thenBy { it.dueDate })
                .first()
            tips += ProactiveGuidanceTip(
                id = "unpaid_bills",
                title = if (overdueCount > 0) {
                    if (urdu) "$overdueCount تاخیر شدہ بل واجب الادا ہیں" else "$overdueCount Overdue Bill(s) Need Attention"
                } else {
                    if (urdu) "${unpaidBills.size} واجب الادا بل (${BillFormatters.formatPkr(totalDue)})" else "${unpaidBills.size} Unpaid Bill(s) • ${BillFormatters.formatPkr(totalDue)}"
                },
                detail = if (urdu) {
                    "کل واجب الادا رقم ${BillFormatters.formatPkr(totalDue)} ہے۔ آن لائن گیٹ وے یا بینک/راست/والیٹ رسید اپ لوڈ کر کے ادا کریں۔"
                } else {
                    "Total due ${BillFormatters.formatPkr(totalDue)}. Pay via Online Gateway or upload a Bank/Raast/Wallet receipt with OCR."
                },
                isUrgent = overdueCount > 0,
                action = priorityBill.id?.let {
                    AiGuidanceAction(
                        destination = AiGuidanceDestination.PAY_BILL,
                        label = if (urdu) "ابھی ادا کریں" else "Pay ${BillFormatters.utilityDisplayName(priorityBill.utilityType)}",
                        billId = it
                    )
                } ?: AiGuidanceAction(
                    destination = AiGuidanceDestination.OPEN_BILLS,
                    label = if (urdu) "بلز دیکھیں" else "View Bills"
                ),
                suggestedPrompt = if (urdu) "بل جمع کرانے کا مکمل طریقہ بتائیں" else "Walk me through paying my bill"
            )
        }

        // 3. Bill anomaly (>40% spike)
        val anomalies = BillAnomalyDetector.findAnomalousBills(bills)
        if (anomalies.isNotEmpty()) {
            val (billId, alert) = anomalies.entries.first()
            val utilityLabel = BillFormatters.utilityDisplayName(
                bills.firstOrNull { it.id == billId }?.utilityType
            )
            tips += ProactiveGuidanceTip(
                id = "bill_anomaly",
                title = if (urdu) "بل میں غیر معمولی اضافہ" else "Unusual $utilityLabel Bill Spike",
                detail = if (urdu) {
                    "یہ بل 3 ماہ کے اوسط سے ${alert.percentAboveAverage.toInt()}% زیادہ ہے۔ میٹر ریڈنگ یا لیکیج چیک کریں۔"
                } else {
                    "${alert.percentAboveAverage.toInt()}% above your 3-month average (${BillFormatters.formatPkr(alert.baselineAveragePkr)}). Check meter or report if incorrect."
                },
                isUrgent = true,
                action = AiGuidanceAction(
                    destination = AiGuidanceDestination.OPEN_BILLS,
                    label = if (urdu) "بل چیک کریں" else "Review Bill"
                ),
                suggestedPrompt = if (urdu) "میرا بل اوسط سے زیادہ کیوں آیا ہے؟" else "Why is my bill higher than usual?"
            )
        }

        // 4. Pending verification payments
        val pendingCount = payments.count { it.status == Payment.STATUS_PENDING }
        if (pendingCount > 0) {
            tips += ProactiveGuidanceTip(
                id = "pending_verification",
                title = if (urdu) "$pendingCount ادائیگی تصدیق کے لیے زیرِ التواء" else "$pendingCount Payment(s) Pending Verification",
                detail = if (urdu) {
                    "انتظامیہ عام طور پر 1 کاروباری دن میں تصدیق کرتی ہے، جس کے بعد پی ڈی ایف رسید دستیاب ہو گی۔"
                } else {
                    "Admin typically verifies manual receipts within 1 business day, then unlocks your official PDF receipt."
                },
                action = AiGuidanceAction(
                    destination = AiGuidanceDestination.OPEN_PAYMENT_HISTORY,
                    label = if (urdu) "ادائیگی کی تاریخ" else "Track Status"
                ),
                suggestedPrompt = if (urdu) "ادائیگی کی تصدیق میں کتنا وقت لگتا ہے؟" else "How long does payment verification take?"
            )
        }

        // 5. Active complaints or recent admin remark
        val activeComplaints = complaints.filter { it.status != Complaint.STATUS_RESOLVED }
        val complaintWithReply = activeComplaints.firstOrNull { !it.adminRemarks.isNullOrBlank() }
        if (complaintWithReply != null) {
            tips += ProactiveGuidanceTip(
                id = "complaint_reply",
                title = if (urdu) "شکایت پر انتظامیہ کا جواب موصول" else "Admin Replied to Your Complaint",
                detail = if (urdu) {
                    "${ComplaintFormatters.categoryDisplayName(complaintWithReply.category)}: ${complaintWithReply.adminRemarks}"
                } else {
                    "${ComplaintFormatters.categoryDisplayName(complaintWithReply.category)} (${complaintWithReply.status}): ${complaintWithReply.adminRemarks}"
                },
                action = AiGuidanceAction(
                    destination = AiGuidanceDestination.OPEN_COMPLAINTS,
                    label = if (urdu) "شکایت دیکھیں" else "View Update"
                ),
                suggestedPrompt = if (urdu) "میری شکایات کا تازہ ترین اسٹیٹس بتائیں" else "Status of my complaints?"
            )
        } else if (activeComplaints.isNotEmpty()) {
            tips += ProactiveGuidanceTip(
                id = "open_complaints",
                title = if (urdu) "${activeComplaints.size} فعال شکایت زیرِ کارروائی" else "${activeComplaints.size} Active Complaint(s)",
                detail = if (urdu) {
                    "آپ شکایات ٹیب میں لائیو اسٹیٹس اور انتظامیہ کے نوٹس دیکھ سکتے ہیں۔"
                } else {
                    "Track live OPEN -> IN_PROGRESS -> RESOLVED progress and reply notes in Complaints."
                },
                action = AiGuidanceAction(
                    destination = AiGuidanceDestination.OPEN_COMPLAINTS,
                    label = if (urdu) "شکایات کھولیں" else "Open Complaints"
                )
            )
        }

        // 6. Urgent or pinned announcement
        val topAnnouncement = announcements.firstOrNull {
            it.priority == Announcement.PRIORITY_URGENT || it.isPinned
        }
        if (topAnnouncement != null && !topAnnouncement.title.isNullOrBlank()) {
            tips += ProactiveGuidanceTip(
                id = "announcement_${topAnnouncement.id ?: "top"}",
                title = if (urdu) "اہم اعلان: ${topAnnouncement.title}" else "Notice: ${topAnnouncement.title}",
                detail = topAnnouncement.body.orEmpty().take(110),
                isUrgent = topAnnouncement.priority == Announcement.PRIORITY_URGENT,
                suggestedPrompt = if (urdu) "سوسائٹی کے تازہ ترین اعلانات کا خلاصہ بتائیں" else "Summarize the latest society announcements"
            )
        }

        return tips.take(4)
    }

    /**
     * Generates context-aware quick starter prompts based on the resident's live bills,
     * payments, complaints, and announcements.
     */
    internal fun buildContextualQuickPrompts(
        bills: List<Bill>,
        payments: List<Payment> = emptyList(),
        complaints: List<Complaint> = emptyList(),
        announcements: List<Announcement> = emptyList(),
        urdu: Boolean
    ): List<String> {
        val prompts = mutableListOf<String>()
        val hasRejected = bills.any { bill ->
            PaymentFormatters.latestRejectedPaymentForBill(payments, bill) != null
        }
        val hasUnpaid = bills.any { it.status == Bill.STATUS_UNPAID }
        val hasAnomaly = BillAnomalyDetector.findAnomalousBills(bills).isNotEmpty()
        val hasOpenComplaints = complaints.any { it.status != Complaint.STATUS_RESOLVED }

        if (urdu) {
            if (hasRejected) prompts += "میری مسترد شدہ ادائیگی کیسے ٹھیک کروں؟"
            if (hasUnpaid) {
                prompts += "میرے واجب الادا بل کتنے ہیں؟"
                prompts += "بل آن لائن یا رسید سے کیسے جمع کرائیں؟"
            }
            if (hasAnomaly) prompts += "میرا بل اوسط سے زیادہ کیوں آیا ہے؟"
            if (hasOpenComplaints) prompts += "میری شکایات کا اسٹیٹس کیا ہے؟"
            if (announcements.isNotEmpty()) prompts += "تازہ ترین سوسائٹی اعلانات کیا ہیں؟"
            prompts += "سوسائٹی کی سہولیات اور اوقات کیا ہیں؟"
            prompts += "ایپ استعمال کرنے کی رہنمائی دیں"
        } else {
            if (hasRejected) prompts += "How do I fix my rejected payment?"
            if (hasUnpaid) {
                prompts += "What are my unpaid bills?"
                prompts += "Walk me through paying my bill"
            }
            if (hasAnomaly) prompts += "Why is my bill higher than usual?"
            if (hasOpenComplaints) prompts += "Status of my complaints?"
            if (announcements.isNotEmpty()) prompts += "Latest society announcements?"
            prompts += "Amenities & society timings?"
            prompts += "How do I use this app?"
        }

        return prompts.distinct().take(5)
    }

    internal fun buildGroundedFallbackReply(
        query: String,
        bills: List<Bill>,
        complaints: List<Complaint>,
        faqDoc: SocietyFaqDocument,
        urdu: Boolean,
        payments: List<Payment> = emptyList(),
        paymentSettings: PaymentAccountSettings? = null,
        announcements: List<Announcement> = emptyList(),
        amenities: List<AmenityMarker> = emptyList(),
        hasPhotoAttachment: Boolean = false
    ): String {
        val lower = query.lowercase()
        if (hasPhotoAttachment) {
            return buildPhotoFallbackReply(
                lowerQuery = lower,
                bills = bills,
                complaints = complaints,
                urdu = urdu
            )
        }

        val asksAboutRejectedOrPaymentStatus = containsAny(
            lower,
            "reject", "rejected", "resubmit", "pending", "verification", "verify", "receipt", "pdf",
            "مسترد", "تصدیق", "رسید"
        )
        val asksHowToPay = containsAny(
            lower,
            "how to pay", "how do i pay", "pay a bill", "paying my bill", "walk me through",
            "bank", "iban", "raast", "easypaisa", "jazzcash", "wallet", "account", "gateway",
            "کیسے جمع", "کیسے ادا", "بینک", "راست", "اکاؤنٹ", "طریقہ"
        )
        val asksAboutBills = containsAny(
            lower,
            "bill", "due", "pay", "unpaid", "overdue", "pkr", "amount", "anomaly", "spike", "higher", "average",
            "بل", "واجب", "ادائیگی", "تاخیر", "اضافہ", "اوسط"
        )
        val asksAboutComplaints = containsAny(
            lower,
            "complaint", "issue", "status", "triage", "emergency", "leak", "outage",
            "شکایت", "شکایات", "مسئلہ"
        )
        val asksAboutAnnouncements = containsAny(
            lower,
            "announcement", "notice", "news", "alert", "update", "اعلان", "اعلانات", "اطلاع"
        )
        val asksAboutAmenitiesOrTimings = containsAny(
            lower,
            "amenity", "amenities", "timing", "timings", "hours", "office", "masjid", "mosque",
            "dispensary", "clinic", "school", "gym", "fitness", "library", "parking", "gate",
            "سہولیات", "اوقات", "دفتر", "مسجد", "ڈسپنسری", "اسکول", "جم", "لائبریری", "گیٹ"
        )
        val asksAboutInvestOrPlots = containsAny(
            lower,
            "invest", "plot", "sale", "buy", "listing", "map", "price", "marla",
            "پلاٹ", "فروخت", "سرمایہ کاری", "نقشہ", "خرید"
        )
        val asksForAppGuide = containsAny(
            lower,
            "how do i use", "guide", "help", "walkthrough", "features", "navigate",
            "رہنمائی", "مدد", "استعمال"
        )

        if (asksAboutRejectedOrPaymentStatus) {
            return buildPaymentStatusGuidanceReply(bills, payments, urdu)
        }
        if (asksHowToPay) {
            return buildHowToPayGuidanceReply(bills, paymentSettings, urdu)
        }
        if (asksAboutBills) {
            return buildBillsGuidanceReply(bills, payments, urdu)
        }
        if (asksAboutComplaints) {
            return buildComplaintsGuidanceReply(complaints, urdu)
        }
        if (asksAboutAnnouncements) {
            return buildAnnouncementsGuidanceReply(announcements, urdu)
        }
        if (asksAboutAmenitiesOrTimings) {
            return buildAmenitiesGuidanceReply(lower, faqDoc, amenities, urdu)
        }
        if (asksAboutInvestOrPlots) {
            return buildInvestGuidanceReply(urdu)
        }
        if (asksForAppGuide) {
            return buildAppWalkthroughReply(faqDoc, urdu)
        }

        // Token-scored FAQ fallback
        val queryTokens = lower.split(Regex("\\W+")).filter { it.length >= 3 }.toSet()
        val matchingFaq = faqDoc.faqs
            .map { entry ->
                val text = "${entry.question} ${entry.answer}".lowercase()
                val score = queryTokens.count { token -> text.contains(token) }
                entry to score
            }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }
            ?.first

        if (matchingFaq != null) {
            return "${matchingFaq.question}\n${matchingFaq.answer}"
        }

        return buildAppWalkthroughReply(faqDoc, urdu)
    }

    private fun buildPaymentStatusGuidanceReply(
        bills: List<Bill>,
        payments: List<Payment>,
        urdu: Boolean
    ): String {
        val unpaidWithRejected = bills.mapNotNull { bill ->
            PaymentFormatters.latestRejectedPaymentForBill(payments, bill)?.let { bill to it }
        }
        val pending = payments.filter { it.status == Payment.STATUS_PENDING }
        val settled = payments.filter { PaymentFormatters.isSettled(it) }

        return if (urdu) {
            buildString {
                if (unpaidWithRejected.isNotEmpty()) {
                    append("مسترد شدہ ادائیگی دوبارہ جمع کرانے کے مراحل:")
                    unpaidWithRejected.take(3).forEach { (bill, p) ->
                        val reason = p.rejectionReason?.takeIf { it.isNotBlank() } ?: "رسید/TID غیر واضح"
                        append("\n• ${BillFormatters.utilityDisplayName(bill.utilityType)} (${bill.billingMonth ?: "—"}): وجہ — $reason")
                    }
                    append("\n\nاگلا قدم:")
                    append("\n1. بلز ٹیب میں جا کر مسترد شدہ بل پر 'Resubmit' دبائیں۔")
                    append("\n2. درست Transaction ID اور واضح رسید کی تصویر اپ لوڈ کریں (ایپ خودکار طور پر TID اسکین کر لے گی)۔")
                } else {
                    append("آپ کی ادائیگیوں کا ریکارڈ:")
                    append("\n• زیرِ تصدیق (Pending): ${pending.size}")
                    append("\n• تصدیق شدہ (Approved/Paid): ${settled.size}")
                    if (pending.isNotEmpty()) {
                        append("\n\nتصدیق میں عام طور پر 1 کاروباری دن لگتا ہے۔ منظوری کے بعد آپ 'Payment History' سے سرکاری PDF رسید ڈاؤن لوڈ کر سکتے ہیں۔")
                    } else if (settled.isNotEmpty()) {
                        val latest = settled.maxByOrNull { it.reviewedAt.coerceAtLeast(it.submittedAt) }!!
                        append("\nآخری تصدیق شدہ رسید نمبر: ${PaymentFormatters.resolveReceiptNumber(latest)}۔")
                    }
                }
            }
        } else {
            buildString {
                if (unpaidWithRejected.isNotEmpty()) {
                    append("How to fix your rejected payment:")
                    unpaidWithRejected.take(3).forEach { (bill, p) ->
                        val reason = p.rejectionReason?.takeIf { it.isNotBlank() } ?: "Unclear receipt or mismatched TID"
                        append("\n• ${BillFormatters.utilityDisplayName(bill.utilityType)} (${bill.billingMonth ?: "—"}): Rejection reason — $reason")
                    }
                    append("\n\nNext steps:")
                    append("\n1. Open the bill in Bills and tap Resubmit.")
                    append("\n2. Upload a clear receipt screenshot showing the exact Transaction ID and PKR amount (OCR will pre-fill the fields for you to verify).")
                    append("\n3. Submit for admin review (typically verified within 1 business day).")
                } else {
                    append("Your payment status summary:")
                    append("\n• Pending verification: ${pending.size}")
                    append("\n• Approved / Paid: ${settled.size}")
                    if (pending.isNotEmpty()) {
                        append("\n\nManual receipts are reviewed within ~1 business day. Once approved, open Payment History to download or share your official PDF receipt.")
                    } else if (settled.isNotEmpty()) {
                        val latest = settled.maxByOrNull { it.reviewedAt.coerceAtLeast(it.submittedAt) }!!
                        append("\nLatest verified receipt: ${PaymentFormatters.resolveReceiptNumber(latest)}. Open Payment History to download or share its PDF.")
                    } else {
                        append("\nNo payments submitted yet. Open any UNPAID bill in the Bills tab and tap Pay Now.")
                    }
                }
            }
        }
    }

    private fun buildHowToPayGuidanceReply(
        bills: List<Bill>,
        settings: PaymentAccountSettings?,
        urdu: Boolean
    ): String {
        val unpaid = bills.filter { it.status == Bill.STATUS_UNPAID }
        return if (urdu) {
            buildString {
                append("بل ادا کرنے کا مرحلہ وار طریقہ:")
                if (unpaid.isNotEmpty()) {
                    val total = unpaid.sumOf { it.amountPkr }
                    append("\nآپ کے ${unpaid.size} بل واجب الادا ہیں (کل: ${BillFormatters.formatPkr(total)})۔")
                }
                append("\n1. Bills ٹیب کھولیں اور UNPAID بل پر 'Pay Now' دبائیں۔")
                append("\n2. آن لائن گیٹ وے سے فوری ادائیگی کریں، یا نیچے دیے گئے سوسائٹی اکاؤنٹ میں رقم منتقل کر کے رسید اپ لوڈ کریں:")
                appendPaymentAccountLines(settings, urdu = true)
                append("\n3. رسید اپ لوڈ کرنے پر ایپ خودکار طریقے سے TID اور رقم پڑھ لے گی؛ تصدیق کر کے جمع کرائیں۔")
            }
        } else {
            buildString {
                append("Step-by-step guide to pay your KB Gardens bill:")
                if (unpaid.isNotEmpty()) {
                    val total = unpaid.sumOf { it.amountPkr }
                    append("\nYou currently have ${unpaid.size} unpaid bill(s) totaling ${BillFormatters.formatPkr(total)}.")
                }
                append("\n1. Open the Bills tab, select an UNPAID bill, and tap Pay Now.")
                append("\n2. Choose Online Gateway for hosted checkout, OR Manual Transfer using these official society accounts:")
                appendPaymentAccountLines(settings, urdu = false)
                append("\n3. For manual transfer, attach your receipt screenshot — on-device OCR auto-fills the Transaction ID & amount for you to review before submitting.")
                append("\n4. After admin verification (~1 business day), your official PDF receipt appears in Payment History.")
            }
        }
    }

    private fun StringBuilder.appendPaymentAccountLines(
        settings: PaymentAccountSettings?,
        urdu: Boolean
    ) {
        if (!PaymentFormatters.hasAnyConfiguredAccount(settings)) {
            append(
                if (urdu) "\n   • سرکاری اکاؤنٹ تفصیلات Pay Bill اسکرین پر دستیاب ہیں۔"
                else "\n   • Official Bank, Raast, or Mobile Wallet details appear directly on the Pay Bill screen."
            )
            return
        }
        settings?.let { s ->
            if (PaymentFormatters.hasBankDetails(s)) {
                append("\n   • Bank: ${s.bankName ?: "—"} | Title: ${s.bankAccountTitle ?: "—"} | Acc: ${s.bankAccountNumber ?: "—"} | IBAN: ${s.bankIban ?: "—"}")
            }
            if (PaymentFormatters.hasRaastDetails(s)) {
                append("\n   • Raast ID: ${s.raastId ?: "—"} (${s.raastTitle ?: "—"})")
            }
            if (PaymentFormatters.hasWalletDetails(s)) {
                append("\n   • ${s.walletProvider ?: "Wallet"}: ${s.walletNumber ?: "—"} (${s.walletAccountTitle ?: "—"})")
            }
        }
    }

    private fun buildBillsGuidanceReply(
        bills: List<Bill>,
        payments: List<Payment>,
        urdu: Boolean
    ): String {
        val unpaid = bills.filter { it.status == Bill.STATUS_UNPAID }
        val totalDue = unpaid.sumOf { it.amountPkr }
        val overdueCount = unpaid.count { BillFormatters.isBillOverdue(it) }
        val anomalies = BillAnomalyDetector.findAnomalousBills(bills)
        val hasRejected = unpaid.any { PaymentFormatters.latestRejectedPaymentForBill(payments, it) != null }

        return if (urdu) {
            buildString {
                append("آپ کے پلاٹ کے کل ${bills.size} بل ریکارڈ پر ہیں، جن میں سے ${unpaid.size} بل واجب الادا ہیں (کل رقم: ${BillFormatters.formatPkr(totalDue)})۔")
                if (overdueCount > 0) {
                    append("\nتنبیہ: ان میں سے $overdueCount بل کی آخری تاریخ گزر چکی ہے، براہ کرم جلد ادا کریں۔")
                }
                unpaid.take(4).forEach {
                    append("\n• ${BillFormatters.utilityDisplayName(it.utilityType)} (${it.billingMonth ?: "—"}): ${BillFormatters.formatPkr(it.amountPkr)} — آخری تاریخ ${BillFormatters.formatDateUtc(it.dueDate)}")
                }
                if (anomalies.isNotEmpty()) {
                    val (billId, alert) = anomalies.entries.first()
                    val utilityLabel = BillFormatters.utilityDisplayName(
                        bills.firstOrNull { it.id == billId }?.utilityType
                    )
                    append("\n\nبل میں اضافے کا نوٹ: $utilityLabel کا بل 3 ماہ کے اوسط (${BillFormatters.formatPkr(alert.baselineAveragePkr)}) سے ${alert.percentAboveAverage.toInt()}% زیادہ ہے۔ میٹر ریڈنگ یا لیکیج چیک کریں یا تصویر کے ساتھ شکایت درج کرائیں۔")
                }
                if (hasRejected) {
                    append("\nنوٹ: آپ کی ایک ادائیگی مسترد ہوئی تھی — 'Resubmit' دبا کر واضح رسید دوبارہ اپ لوڈ کریں۔")
                } else if (unpaid.isNotEmpty()) {
                    append("\n\nاگلا قدم: ادائیگی کے لیے نیچے 'Pay' بٹن یا Bills ٹیب استعمال کریں۔")
                }
            }
        } else {
            buildString {
                append("You have ${bills.size} bill(s) on record, with ${unpaid.size} unpaid totaling ${BillFormatters.formatPkr(totalDue)}.")
                if (overdueCount > 0) {
                    append("\nAttention: $overdueCount bill(s) are overdue — please settle them first.")
                }
                unpaid.take(4).forEach {
                    val tag = if (BillFormatters.isBillOverdue(it)) " [OVERDUE]" else ""
                    append("\n• ${BillFormatters.utilityDisplayName(it.utilityType)} (${it.billingMonth ?: "—"}): ${BillFormatters.formatPkr(it.amountPkr)}, due ${BillFormatters.formatDateUtc(it.dueDate)}$tag")
                }
                if (anomalies.isNotEmpty()) {
                    val (billId, alert) = anomalies.entries.first()
                    val utilityLabel = BillFormatters.utilityDisplayName(
                        bills.firstOrNull { it.id == billId }?.utilityType
                    )
                    append("\n\nSpike Guidance: $utilityLabel is ${alert.percentAboveAverage.toInt()}% above your 3-month average (${BillFormatters.formatPkr(alert.baselineAveragePkr)}). Check for leaks or meter errors; if something looks wrong, submit a complaint with a meter photo.")
                }
                if (hasRejected) {
                    append("\nNote: A prior manual payment was rejected — tap Resubmit on that bill to upload a clearer receipt and exact Transaction ID.")
                } else if (unpaid.isNotEmpty()) {
                    append("\n\nNext step: Tap the Pay button below to pay online or upload a manual transfer receipt.")
                }
            }
        }
    }

    private fun buildComplaintsGuidanceReply(
        complaints: List<Complaint>,
        urdu: Boolean
    ): String {
        val openCount = complaints.count { it.status != Complaint.STATUS_RESOLVED }
        return if (urdu) {
            buildString {
                append("آپ کی کل ${complaints.size} شکایات درج ہیں، جن میں سے $openCount ابھی زیرِ کارروائی/کھلی ہیں۔")
                complaints.take(4).forEach {
                    val reply = it.adminRemarks?.takeIf { r -> r.isNotBlank() }?.let { r -> " | ایڈمن جواب: $r" } ?: ""
                    append("\n• [${it.status}] ${ComplaintFormatters.categoryDisplayName(it.category)}: ${it.description?.take(60) ?: ""}$reply")
                }
                append("\n\nنئی شکایت درج کرانے کی رہنمائی:")
                append("\n1. Complaints ٹیب میں '+' بٹن دبائیں اور مسئلہ لکھیں (AI Suggest خودکار طور پر زمرہ اور ترجیح تجویز کرے گا)۔")
                append("\n2. واضح تصویر منسلک کریں تاکہ مرمتی ٹیم تیزی سے کام کر سکے۔")
                append("\n3. گیس لیک یا بجلی کی ایمرجنسی میں فوری طور پر مین گیٹ سکیورٹی کو بھی مطلع کریں۔")
            }
        } else {
            buildString {
                append("You have ${complaints.size} complaint(s), including $openCount active (OPEN / IN_PROGRESS).")
                complaints.take(4).forEach {
                    val reply = it.adminRemarks?.takeIf { r -> r.isNotBlank() }?.let { r -> " | Admin reply: $r" } ?: ""
                    append("\n• [${it.status}] ${ComplaintFormatters.categoryDisplayName(it.category)}: ${it.description?.take(70) ?: ""}$reply")
                }
                append("\n\nHow to file & speed up resolution:")
                append("\n1. Open the Complaints tab and tap +.")
                append("\n2. Describe the issue clearly (AI Suggest auto-selects category, urgency, and safety tips).")
                append("\n3. Attach a clear photo so maintenance staff can diagnose faster.")
                append("\n4. For urgent gas leaks, live wires, or security incidents, also notify 24/7 Main Gate security immediately.")
            }
        }
    }

    private fun buildAnnouncementsGuidanceReply(
        announcements: List<Announcement>,
        urdu: Boolean
    ): String {
        if (announcements.isEmpty()) {
            return if (urdu) {
                "اس وقت سوسائٹی کا کوئی نیا اعلان ریکارڈ پر نہیں ہے۔ سرکاری اعلانات ہوم اسکرین پر خودکار طور پر ظاہر ہوتے ہیں۔"
            } else {
                "There are no society announcements posted right now. Official notices from administration appear automatically on your Home dashboard."
            }
        }
        return if (urdu) {
            buildString {
                append("سوسائٹی کے تازہ ترین اعلانات:")
                announcements.take(3).forEach { a ->
                    append("\n• [${a.priority ?: Announcement.PRIORITY_NORMAL}] ${a.title ?: ""}: ${a.body ?: ""}")
                }
            }
        } else {
            buildString {
                append("Latest KB Gardens announcements:")
                announcements.take(3).forEach { a ->
                    append("\n• [${a.priority ?: Announcement.PRIORITY_NORMAL}] ${a.title ?: ""}: ${a.body ?: ""}")
                }
            }
        }
    }

    private fun buildAmenitiesGuidanceReply(
        lowerQuery: String,
        faqDoc: SocietyFaqDocument,
        amenities: List<AmenityMarker>,
        urdu: Boolean
    ): String {
        val matchedAmenity = amenities.firstOrNull { m ->
            val words = "${m.title} ${m.type} ${m.subtitle}".lowercase().split(Regex("\\W+")).filter { it.length >= 3 }
            words.any { lowerQuery.contains(it) }
        }
        return if (urdu) {
            buildString {
                append("${faqDoc.societyName} (${faqDoc.location})\nدفتری اوقات: ${faqDoc.officeHours}")
                if (matchedAmenity != null) {
                    append("\n\n${matchedAmenity.title}: ${matchedAmenity.timings}\nمقام: ${matchedAmenity.locationHint}\n${matchedAmenity.description}")
                } else if (amenities.isNotEmpty()) {
                    append("\n\nسوسائٹی کی سہولیات اور اوقات:")
                    amenities.forEach { m ->
                        append("\n• ${m.title}: ${m.timings} (${m.locationHint})")
                    }
                }
                append("\n\nتفصیلی مقام دیکھنے کے لیے Map ٹیب کھولیں۔")
            }
        } else {
            buildString {
                append("${faqDoc.societyName} (${faqDoc.location})\nOffice Hours: ${faqDoc.officeHours}")
                if (matchedAmenity != null) {
                    append("\n\n${matchedAmenity.title}\n• Timings: ${matchedAmenity.timings}\n• Location: ${matchedAmenity.locationHint}\n• Details: ${matchedAmenity.description}")
                } else if (amenities.isNotEmpty()) {
                    append("\n\nSociety Amenities & Timings:")
                    amenities.forEach { m ->
                        append("\n• ${m.title}: ${m.timings} — ${m.locationHint}")
                    }
                }
                append("\n\nOpen the Map tab to tap any amenity marker on the master plan.")
            }
        }
    }

    private fun buildInvestGuidanceReply(urdu: Boolean): String = if (urdu) {
        buildString {
            append("فروخت کے لیے دستیاب پلاٹس اور سرمایہ کاری کی رہنمائی:")
            append("\n1. Map ٹیب میں St#1 تا St#11 پر فروخت کے لیے دستیاب پلاٹس نمایاں دیکھے جا سکتے ہیں۔")
            append("\n2. Invest ٹیب میں اپنا بجٹ، مقصد (رہائش، کرایہ، یا فروخت) اور مدت درج کر کے ایڈمن کی درج کردہ فہرستیں فلٹر کریں اور استفسار (Inquiry) بھیجیں۔")
            append("\nنوٹ: ایپ میں دکھائی گئی قیمتیں صرف ایڈمن کی درج کردہ تفصیلات ہیں اور یہ مالی مشورہ نہیں ہے۔")
        }
    } else {
        buildString {
            append("How to explore plots & listings in KB Gardens:")
            append("\n1. Open the Map tab to inspect highlighted Available-for-Sale plots across St#1–St#11.")
            append("\n2. Open the Invest tab and use the Questionnaire (budget, goal: Live / Rent / Resale, and timeline) to rank admin-entered listings and send a direct inquiry.")
            append("\nNote: Only admin-entered prices and terms are displayed; the app does not imply projected returns or provide financial advice.")
        }
    }

    private fun buildAppWalkthroughReply(faqDoc: SocietyFaqDocument, urdu: Boolean): String = if (urdu) {
        buildString {
            append("${faqDoc.societyName} ایپ استعمال کرنے کی مکمل رہنمائی:")
            append("\n• Home: واجب الادا بلز کا خلاصہ، اعلانات اور فوری سروسز۔")
            append("\n• Bills: یوٹیلیٹی بلز دیکھیں، آن لائن یا رسید اپ لوڈ (OCR) کے ذریعے ادائیگی کریں، اور Payment History سے PDF رسید ڈاؤن لوڈ کریں۔")
            append("\n• Complaints: تصویر اور AI Triage مدد کے ساتھ شکایت درج کریں اور لائیو اسٹیٹس دیکھیں۔")
            append("\n• Map: زوم کے قابل ماسٹر پلان پر سہولیات کے اوقات اور دستیاب پلاٹس دیکھیں۔")
            append("\n• Invest: بجٹ کے مطابق جائیدادیں تلاش کریں اور انتظامیہ کو پیغام بھیجیں۔")
        }
    } else {
        buildString {
            append("Here is how to navigate ${faqDoc.societyName}:")
            append("\n• Home: View billing totals, due dates, society announcements, and quick services.")
            append("\n• Bills: Pay unpaid bills via Online Gateway or Manual Transfer (OCR scans your receipt TID & amount), and get PDF receipts in Payment History.")
            append("\n• Complaints: Tap + to report issues with AI category/urgency suggestions and optional photo attachment.")
            append("\n• Map: Pinch-zoom the master plan (St#1–St#11) to check amenity timings and for-sale plots.")
            append("\n• Invest: Filter admin-entered property listings by budget, goal, and timeline and send inquiries.")
            append("\n\nOffice Hours: ${faqDoc.officeHours}")
        }
    }

    internal fun resolveGuidanceActions(
        query: String,
        replyText: String,
        bills: List<Bill>,
        payments: List<Payment>,
        complaints: List<Complaint>,
        urdu: Boolean,
        hasPhotoAttachment: Boolean = false
    ): List<AiGuidanceAction> {
        val combined = "$query $replyText".lowercase()
        val actions = mutableListOf<AiGuidanceAction>()

        val unpaidBills = bills.filter { it.status == Bill.STATUS_UNPAID }
        val rejectedBill = unpaidBills.firstOrNull {
            PaymentFormatters.latestRejectedPaymentForBill(payments, it) != null
        }
        val priorityUnpaid = rejectedBill ?: unpaidBills
            .sortedWith(compareByDescending<Bill> { BillFormatters.isBillOverdue(it) }.thenBy { it.dueDate })
            .firstOrNull()

        if (containsAny(combined, "reject", "resubmit", "مسترد", "دوبارہ") && rejectedBill?.id != null) {
            actions += AiGuidanceAction(
                destination = AiGuidanceDestination.PAY_BILL,
                label = if (urdu) "ادائیگی دوبارہ جمع کریں" else "Resubmit ${BillFormatters.utilityDisplayName(rejectedBill.utilityType)}",
                billId = rejectedBill.id
            )
        } else if (containsAny(combined, "bill", "pay", "unpaid", "overdue", "due", "raast", "bank", "wallet", "بل", "ادائیگی", "واجب")) {
            if (priorityUnpaid?.id != null) {
                actions += AiGuidanceAction(
                    destination = AiGuidanceDestination.PAY_BILL,
                    label = if (urdu) "ابھی بل ادا کریں" else "Pay ${BillFormatters.utilityDisplayName(priorityUnpaid.utilityType)}",
                    billId = priorityUnpaid.id
                )
            }
            actions += AiGuidanceAction(
                destination = AiGuidanceDestination.OPEN_BILLS,
                label = if (urdu) "بلز دیکھیں" else "View Bills"
            )
        }

        if (containsAny(combined, "receipt", "pdf", "pending", "verification", "history", "approved", "رسید", "تصدیق", "تاریخ")) {
            actions += AiGuidanceAction(
                destination = AiGuidanceDestination.OPEN_PAYMENT_HISTORY,
                label = if (urdu) "ادائیگی کی تاریخ" else "Payment History"
            )
        }

        if (containsAny(combined, "complaint", "issue", "leak", "outage", "spike", "anomaly", "meter", "damage", "broken", "street", "drain", "شکایت", "مسئلہ") ||
            (hasPhotoAttachment && actions.none { it.destination == AiGuidanceDestination.OPEN_COMPLAINTS })
        ) {
            actions += AiGuidanceAction(
                destination = AiGuidanceDestination.OPEN_COMPLAINTS,
                label = if (urdu) "شکایات کھولیں" else if (complaints.any { it.status != Complaint.STATUS_RESOLVED }) "Track Complaints" else "File Complaint"
            )
        }
        if (hasPhotoAttachment && priorityUnpaid?.id != null && actions.none { it.destination == AiGuidanceDestination.PAY_BILL }) {
            actions += AiGuidanceAction(
                destination = AiGuidanceDestination.PAY_BILL,
                label = if (urdu) "ابھی بل ادا کریں" else "Pay ${BillFormatters.utilityDisplayName(priorityUnpaid.utilityType)}",
                billId = priorityUnpaid.id
            )
        }

        if (containsAny(combined, "map", "amenity", "amenities", "masjid", "dispensary", "school", "gym", "library", "parking", "gate", "نقشہ", "سہولیات", "مسجد", "ڈسپنسری", "اسکول")) {
            actions += AiGuidanceAction(
                destination = AiGuidanceDestination.OPEN_SOCIETY_MAP,
                label = if (urdu) "سوسائٹی نقشہ" else "Open Map"
            )
        }

        if (containsAny(combined, "invest", "listing", "for sale", "for-sale", "budget", "سرمایہ کاری", "فروخت")) {
            actions += AiGuidanceAction(
                destination = AiGuidanceDestination.OPEN_INVEST,
                label = if (urdu) "سرمایہ کاری دیکھیں" else "Explore Invest"
            )
        }

        return actions.distinctBy { it.destination to it.billId }.take(3)
    }

    internal fun resolveFollowUpPrompts(
        query: String,
        bills: List<Bill>,
        payments: List<Payment>,
        complaints: List<Complaint>,
        announcements: List<Announcement>,
        urdu: Boolean,
        hasPhotoAttachment: Boolean = false
    ): List<String> {
        val lower = query.lowercase()
        val suggestions = mutableListOf<String>()
        val hasUnpaid = bills.any { it.status == Bill.STATUS_UNPAID }
        val hasPending = payments.any { it.status == Payment.STATUS_PENDING }

        if (hasPhotoAttachment) {
            if (urdu) {
                suggestions += "اس تصویر کی بنیاد پر شکایت کیسے درج کروں؟"
                if (hasUnpaid) suggestions += "بل آن لائن یا رسید سے کیسے جمع کرائیں؟"
            } else {
                suggestions += "How should I report this issue in Complaints?"
                if (hasUnpaid) suggestions += "Walk me through paying my bill"
            }
        } else if (containsAny(lower, "bill", "pay", "reject", "بل", "ادائیگی")) {
            if (urdu) {
                if (hasUnpaid) suggestions += "بل آن لائن یا رسید سے کیسے جمع کرائیں؟"
                if (hasPending) suggestions += "ادائیگی کی تصدیق میں کتنا وقت لگتا ہے؟"
                suggestions += "میری شکایات کا اسٹیٹس کیا ہے؟"
            } else {
                if (hasUnpaid) suggestions += "Walk me through paying my bill"
                if (hasPending) suggestions += "How long does payment verification take?"
                suggestions += "Status of my complaints?"
            }
        } else if (containsAny(lower, "complaint", "شکایت")) {
            if (urdu) {
                suggestions += "ہنگامی صورتحال میں کس سے رابطہ کریں؟"
                if (hasUnpaid) suggestions += "میرے واجب الادا بل کتنے ہیں؟"
            } else {
                suggestions += "What should I do in an urgent emergency?"
                if (hasUnpaid) suggestions += "What are my unpaid bills?"
            }
        } else {
            return buildContextualQuickPrompts(
                bills = bills,
                payments = payments,
                complaints = complaints,
                announcements = announcements,
                urdu = urdu
            ).filterNot { it.equals(query.trim(), ignoreCase = true) }.take(3)
        }

        return suggestions
            .filterNot { it.equals(query.trim(), ignoreCase = true) }
            .distinct()
            .take(3)
    }

    private fun defaultLivePhotoPrompt(urdu: Boolean): String = if (urdu) {
        "براہ کرم اس لائیو تصویر کا معائنہ کریں، بتائیں کہ اس میں کیا نظر آ رہا ہے، اور کے بی گارڈنز ایپ میں اگلے مرحلے کی رہنمائی کریں۔"
    } else {
        "Please inspect this live photo, explain what you see, and guide me step by step on what to do next in KB Gardens."
    }

    private fun buildPhotoFallbackReply(
        lowerQuery: String,
        bills: List<Bill>,
        complaints: List<Complaint>,
        urdu: Boolean
    ): String {
        val unpaidCount = bills.count { it.status == Bill.STATUS_UNPAID }
        val openComplaints = complaints.count { it.status != Complaint.STATUS_RESOLVED }
        val looksLikeBilling = containsAny(lowerQuery, "bill", "receipt", "tid", "meter", "pay", "بل", "رسید", "ادائیگی")
        return if (urdu) {
            buildString {
                appendLine("آپ کی لائیو تصویر منسلک ہے، لیکن لائیو جیمینی ویژن اس وقت آف لائن ہے:")
                if (looksLikeBilling) {
                    appendLine("• اگر یہ ادائیگی کی رسید ہے تو Bills -> Pay Now -> Manual Receipt میں اپ لوڈ کریں جہاں آن ڈیوائس OCR خودکار TID اور رقم پڑھ لے گا (واجب الادا بل: $unpaidCount)۔")
                } else {
                    appendLine("• اگر یہ مرمت یا سوسائٹی کے کسی مسئلے کی تصویر ہے تو Complaints -> + میں لائیو کیمرہ یا تصویر کے ساتھ جمع کرائیں (فعال شکایات: $openComplaints)۔")
                }
                append("• انٹرنیٹ/جیمینی بحال ہونے پر تصویر دوبارہ بھیج کر تفصیلی اے آئی رہنمائی حاصل کریں۔")
            }
        } else {
            buildString {
                appendLine("Your live photo was captured, but live Gemini Vision inspection is currently offline:")
                if (looksLikeBilling) {
                    appendLine("• If this is a bill or payment receipt, open Bills -> Pay Now -> Manual Receipt so on-device OCR can auto-read the TID and amount ($unpaidCount unpaid bills).")
                } else {
                    appendLine("• If this shows a maintenance, utility, or street issue, open Complaints -> + and attach this photo for YOLO11 auto-triage ($openComplaints active complaints).")
                }
                append("• Retry when Gemini connectivity is available for full visual analysis.")
            }
        }
    }

    private fun defaultSafePrompts(urdu: Boolean): List<String> = if (urdu) {
        listOf(
            "میرے واجب الادا بل کتنے ہیں؟",
            "میری شکایات کا اسٹیٹس کیا ہے؟",
            "سوسائٹی کے دفتری اوقات کیا ہیں؟"
        )
    } else {
        listOf(
            "What are my unpaid bills?",
            "Status of my complaints?",
            "What are society office hours?"
        )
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
        val romanUrduMarkers = listOf("mera", "meri", "mere", "kitna", "kitne", "kya", "hai", "hain", "bijli", "pani", "madad", "kaise")
        if (romanUrduMarkers.any { Regex("""\b$it\b""").containsMatchIn(lower) }) return true
        return preferredLanguageCode == AppLanguage.URDU.code
    }

    private fun containsAny(text: String, vararg needles: String): Boolean =
        needles.any { text.contains(it) }

    private fun extractTopString(rawJson: String, key: String): String? {
        val regex = Regex(""""$key"\s*:\s*"((?:\\.|[^"\\])*)"""")
        return regex.find(rawJson)?.groupValues?.getOrNull(1)?.let(::unescapeJsonString)
    }

    private fun unescapeJsonString(raw: String): String = raw
        .replace("\\\"", "\"")
        .replace("\\n", "\n")
        .replace("\\\\", "\\")
}
