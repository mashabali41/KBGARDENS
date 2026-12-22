package com.kbgardens.ui.ai

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kbgardens.data.model.Announcement
import com.kbgardens.data.model.Bill
import com.kbgardens.data.model.Complaint
import com.kbgardens.data.model.Payment
import com.kbgardens.data.model.PaymentAccountSettings
import com.kbgardens.data.model.User
import com.kbgardens.ui.bills.BillFormatters
import com.kbgardens.ui.common.LivePhotoCapture
import com.kbgardens.ui.map.AmenityMarker
import com.kbgardens.ui.payments.PaymentFormatters
import com.kbgardens.ui.settings.AppLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class AiChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isUser: Boolean,
    val timestampMillis: Long = System.currentTimeMillis(),
    val isPrivacyRefusal: Boolean = false,
    val usedFallback: Boolean = false,
    val photoUri: String? = null,
    val actions: List<AiGuidanceAction> = emptyList(),
    val followUpPrompts: List<String> = emptyList()
)

data class AiAssistantUiState(
    val messages: List<AiChatMessage> = emptyList(),
    val inputText: String = "",
    val pendingPhotoUri: String? = null,
    val cameraError: String? = null,
    val isSending: Boolean = false,
    val faqCount: Int = 0,
    val amenitiesCount: Int = 0,
    val groundedBillsCount: Int = 0,
    val groundedComplaintsCount: Int = 0,
    val groundedPaymentsCount: Int = 0,
    val groundedAnnouncementsCount: Int = 0,
    val proactiveGuidance: List<ProactiveGuidanceTip> = emptyList(),
    val quickPrompts: List<String> = emptyList(),
    val isGuidanceExpanded: Boolean = true,
    val languageCode: String = AppLanguage.ENGLISH.code
)

/**
 * ViewModel for the Resident Gemini AI Chat Assistant & Guide, grounding replies on the
 * currently signed-in resident's live bills, payments, society payment accounts, complaints,
 * announcements, society amenities, and official KB Gardens FAQs.
 */
class AiAssistantViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(AiAssistantUiState())
    val uiState: StateFlow<AiAssistantUiState> = _uiState.asStateFlow()

    private var cachedFaqDoc: SocietyFaqDocument = SocietyFaqDocument()
    private var cachedAmenities: List<AmenityMarker> = emptyList()
    private var currentResident: User? = null
    private var currentBills: List<Bill> = emptyList()
    private var currentPayments: List<Payment> = emptyList()
    private var currentPaymentSettings: PaymentAccountSettings? = null
    private var currentComplaints: List<Complaint> = emptyList()
    private var currentAnnouncements: List<Announcement> = emptyList()
    private var lastObservedUid: String? = null
    private var lastObservedLang: String? = null

    init {
        viewModelScope.launch {
            cachedFaqDoc = KbAiAssistantService.loadSocietyFaq(getApplication())
            cachedAmenities = KbAiAssistantService.loadSocietyAmenities(getApplication())
            _uiState.update {
                it.copy(
                    faqCount = cachedFaqDoc.faqs.size,
                    amenitiesCount = cachedAmenities.size
                )
            }
        }
    }

    fun updateGroundedContext(
        resident: User?,
        bills: List<Bill>,
        complaints: List<Complaint>,
        languageCode: String,
        payments: List<Payment> = emptyList(),
        paymentSettings: PaymentAccountSettings? = null,
        announcements: List<Announcement> = emptyList()
    ) {
        currentResident = resident
        currentBills = bills
        currentPayments = payments
        currentPaymentSettings = paymentSettings
        currentComplaints = complaints
        currentAnnouncements = announcements

        val uidChanged = resident?.uid != lastObservedUid
        val langChanged = languageCode != lastObservedLang
        lastObservedUid = resident?.uid
        lastObservedLang = languageCode

        val isUrdu = languageCode == AppLanguage.URDU.code
        val proactiveTips = KbAiAssistantService.buildProactiveGuidance(
            resident = resident,
            bills = bills,
            payments = payments,
            complaints = complaints,
            announcements = announcements,
            urdu = isUrdu
        )
        val quickPrompts = KbAiAssistantService.buildContextualQuickPrompts(
            bills = bills,
            payments = payments,
            complaints = complaints,
            announcements = announcements,
            urdu = isUrdu
        )

        _uiState.update { state ->
            val onlyWelcomePresent = state.messages.size <= 1 && state.messages.none { it.isUser }
            val nextMessages = when {
                uidChanged || state.messages.isEmpty() ->
                    listOf(welcomeMessage(languageCode, resident, bills, payments, complaints))
                langChanged && onlyWelcomePresent ->
                    listOf(welcomeMessage(languageCode, resident, bills, payments, complaints))
                else -> state.messages
            }
            state.copy(
                messages = nextMessages,
                groundedBillsCount = bills.size,
                groundedComplaintsCount = complaints.size,
                groundedPaymentsCount = payments.size,
                groundedAnnouncementsCount = announcements.size,
                proactiveGuidance = proactiveTips,
                quickPrompts = quickPrompts,
                languageCode = languageCode
            )
        }
    }

    fun toggleGuidanceExpanded() {
        _uiState.update { it.copy(isGuidanceExpanded = !it.isGuidanceExpanded) }
    }

    fun onInputChanged(value: String) {
        _uiState.update { it.copy(inputText = value) }
    }

    fun onLivePhotoCaptured(uriString: String) {
        _uiState.update { it.copy(pendingPhotoUri = uriString, cameraError = null) }
    }

    fun clearPendingPhoto() {
        _uiState.update { it.copy(pendingPhotoUri = null) }
    }

    fun onCameraError(message: String?) {
        _uiState.update { it.copy(cameraError = message) }
    }

    fun clearCameraError() {
        _uiState.update { it.copy(cameraError = null) }
    }

    fun clearConversation() {
        val lang = _uiState.value.languageCode
        _uiState.update {
            it.copy(
                messages = listOf(
                    welcomeMessage(
                        languageCode = lang,
                        resident = currentResident,
                        bills = currentBills,
                        payments = currentPayments,
                        complaints = currentComplaints
                    )
                ),
                inputText = "",
                pendingPhotoUri = null,
                cameraError = null
            )
        }
    }

    fun sendMessage(promptOverride: String? = null) {
        val state = _uiState.value
        if (state.isSending) return
        val typedText = (promptOverride ?: state.inputText).trim()
        val attachedPhotoUri = if (promptOverride == null) state.pendingPhotoUri else null
        if (typedText.isEmpty() && attachedPhotoUri == null) return

        val isUrdu = state.languageCode == AppLanguage.URDU.code
        val displayText = if (typedText.isNotEmpty()) {
            typedText
        } else if (isUrdu) {
            "براہ کرم اس لائیو تصویر کا معائنہ کریں اور اگلے مرحلے کی رہنمائی کریں۔"
        } else {
            "Please inspect this live photo and guide me on what to do next."
        }

        val userTurn = AiChatMessage(
            text = displayText,
            isUser = true,
            photoUri = attachedPhotoUri
        )
        val priorHistory = state.messages
            .drop(1) // Exclude synthetic welcome banner from model chat history
            .map { AiConversationTurn(isUser = it.isUser, text = it.text) }

        _uiState.update {
            it.copy(
                messages = it.messages + userTurn,
                inputText = if (promptOverride == null) "" else it.inputText,
                pendingPhotoUri = if (promptOverride == null) null else it.pendingPhotoUri,
                cameraError = null,
                isSending = true
            )
        }

        viewModelScope.launch {
            if (cachedFaqDoc.faqs.isEmpty()) {
                cachedFaqDoc = KbAiAssistantService.loadSocietyFaq(getApplication())
            }
            if (cachedAmenities.isEmpty()) {
                cachedAmenities = KbAiAssistantService.loadSocietyAmenities(getApplication())
            }
            val decodedBitmap = attachedPhotoUri?.let { uriStr ->
                withContext(Dispatchers.IO) {
                    LivePhotoCapture.decodeBitmapForAi(getApplication(), Uri.parse(uriStr))
                }
            }
            val result = KbAiAssistantService.generateReply(
                query = displayText,
                history = priorHistory,
                resident = currentResident,
                bills = currentBills,
                complaints = currentComplaints,
                faqDoc = cachedFaqDoc,
                languageCode = _uiState.value.languageCode,
                payments = currentPayments,
                paymentSettings = currentPaymentSettings,
                announcements = currentAnnouncements,
                amenities = cachedAmenities,
                photoBitmap = decodedBitmap,
                hasPhotoAttachment = attachedPhotoUri != null
            )
            val botMessage = AiChatMessage(
                text = result.text,
                isUser = false,
                isPrivacyRefusal = result.isPrivacyRefusal,
                usedFallback = result.usedFallback,
                actions = result.actions,
                followUpPrompts = result.followUpPrompts
            )
            _uiState.update { current ->
                current.copy(
                    messages = current.messages + botMessage,
                    faqCount = cachedFaqDoc.faqs.size,
                    amenitiesCount = cachedAmenities.size,
                    isSending = false
                )
            }
        }
    }

    private fun welcomeMessage(
        languageCode: String,
        resident: User?,
        bills: List<Bill>,
        payments: List<Payment>,
        complaints: List<Complaint>
    ): AiChatMessage {
        val name = resident?.name?.takeIf { it.isNotBlank() } ?: "Resident"
        val plotLabel = resident?.plotId?.takeIf { it.isNotBlank() } ?: "your plot"
        val unpaidBills = bills.filter { it.status == Bill.STATUS_UNPAID }
        val rejectedCount = unpaidBills.count {
            PaymentFormatters.latestRejectedPaymentForBill(payments, it) != null
        }
        val activeComplaints = complaints.count { it.status != Complaint.STATUS_RESOLVED }

        val urdu = languageCode == AppLanguage.URDU.code
        val statusHint = if (urdu) {
            buildString {
                if (rejectedCount > 0) append("\n• فوری توجہ: $rejectedCount مسترد شدہ ادائیگی دوبارہ جمع کرانے کے لیے تیار ہے۔")
                if (unpaidBills.isNotEmpty()) {
                    val total = unpaidBills.sumOf { it.amountPkr }
                    append("\n• واجب الادا بل: ${unpaidBills.size} (${BillFormatters.formatPkr(total)})۔")
                }
                if (activeComplaints > 0) append("\n• فعال شکایات: $activeComplaints زیرِ کارروائی ہیں۔")
            }
        } else {
            buildString {
                if (rejectedCount > 0) append("\n• Priority: $rejectedCount rejected payment needs resubmission.")
                if (unpaidBills.isNotEmpty()) {
                    val total = unpaidBills.sumOf { it.amountPkr }
                    append("\n• Unpaid bills: ${unpaidBills.size} (${BillFormatters.formatPkr(total)}).")
                }
                if (activeComplaints > 0) append("\n• Active complaints: $activeComplaints in progress.")
            }
        }

        val text = if (urdu) {
            "السلام علیکم $name! میں کے بی گارڈنز کا اے آئی گائیڈ ہوں۔ میں آپ کے پلاٹ ($plotLabel) کے بلوں، ادائیگی کے طریقوں، شکایات، اعلانات اور سہولیات کے لیے مرحلہ وار رہنمائی کر سکتا ہوں۔$statusHint"
        } else {
            "Assalam-o-Alaikum $name! I am your KB Gardens AI Guide. Ask me in English or Urdu for step-by-step help with $plotLabel bills, payment accounts & receipts, complaints, announcements, or society amenities.$statusHint"
        }

        val initialActions = buildList {
            if (unpaidBills.isNotEmpty()) {
                val topBill = unpaidBills.first()
                topBill.id?.let { id ->
                    add(
                        AiGuidanceAction(
                            destination = AiGuidanceDestination.PAY_BILL,
                            label = if (urdu) "ابھی بل ادا کریں" else "Pay ${BillFormatters.utilityDisplayName(topBill.utilityType)}",
                            billId = id
                        )
                    )
                }
            }
            if (activeComplaints > 0) {
                add(
                    AiGuidanceAction(
                        destination = AiGuidanceDestination.OPEN_COMPLAINTS,
                        label = if (urdu) "شکایات دیکھیں" else "Track Complaints"
                    )
                )
            }
        }

        return AiChatMessage(
            text = text,
            isUser = false,
            actions = initialActions
        )
    }
}
