package com.kbgardens.ui.ai

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kbgardens.data.model.Bill
import com.kbgardens.data.model.Complaint
import com.kbgardens.data.model.User
import com.kbgardens.ui.settings.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class AiChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isUser: Boolean,
    val timestampMillis: Long = System.currentTimeMillis(),
    val isPrivacyRefusal: Boolean = false,
    val usedFallback: Boolean = false
)

data class AiAssistantUiState(
    val messages: List<AiChatMessage> = emptyList(),
    val inputText: String = "",
    val isSending: Boolean = false,
    val faqCount: Int = 0,
    val groundedBillsCount: Int = 0,
    val groundedComplaintsCount: Int = 0,
    val languageCode: String = AppLanguage.ENGLISH.code
)

/**
 * ViewModel for the Resident Gemini AI Chat Assistant, grounding replies on the
 * currently signed-in resident's live bills and complaints plus KB Gardens FAQs.
 */
class AiAssistantViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(AiAssistantUiState())
    val uiState: StateFlow<AiAssistantUiState> = _uiState.asStateFlow()

    private var cachedFaqDoc: SocietyFaqDocument = SocietyFaqDocument()
    private var currentResident: User? = null
    private var currentBills: List<Bill> = emptyList()
    private var currentComplaints: List<Complaint> = emptyList()
    private var lastObservedUid: String? = null

    init {
        viewModelScope.launch {
            cachedFaqDoc = KbAiAssistantService.loadSocietyFaq(getApplication())
            _uiState.update { it.copy(faqCount = cachedFaqDoc.faqs.size) }
        }
    }

    fun updateGroundedContext(
        resident: User?,
        bills: List<Bill>,
        complaints: List<Complaint>,
        languageCode: String
    ) {
        currentResident = resident
        currentBills = bills
        currentComplaints = complaints

        val uidChanged = resident?.uid != lastObservedUid
        lastObservedUid = resident?.uid

        _uiState.update { state ->
            val nextMessages = if (uidChanged) {
                listOf(welcomeMessage(languageCode, resident))
            } else if (state.messages.isEmpty()) {
                listOf(welcomeMessage(languageCode, resident))
            } else {
                state.messages
            }
            state.copy(
                messages = nextMessages,
                groundedBillsCount = bills.size,
                groundedComplaintsCount = complaints.size,
                languageCode = languageCode
            )
        }
    }

    fun onInputChanged(value: String) {
        _uiState.update { it.copy(inputText = value) }
    }

    fun clearConversation() {
        val lang = _uiState.value.languageCode
        _uiState.update {
            it.copy(
                messages = listOf(welcomeMessage(lang, currentResident)),
                inputText = ""
            )
        }
    }

    fun sendMessage(promptOverride: String? = null) {
        val state = _uiState.value
        if (state.isSending) return
        val textToSend = (promptOverride ?: state.inputText).trim()
        if (textToSend.isEmpty()) return

        val userTurn = AiChatMessage(text = textToSend, isUser = true)
        val priorHistory = state.messages
            .drop(1) // Exclude synthetic welcome banner from model chat history
            .map { AiConversationTurn(isUser = it.isUser, text = it.text) }

        _uiState.update {
            it.copy(
                messages = it.messages + userTurn,
                inputText = if (promptOverride == null) "" else it.inputText,
                isSending = true
            )
        }

        viewModelScope.launch {
            if (cachedFaqDoc.faqs.isEmpty()) {
                cachedFaqDoc = KbAiAssistantService.loadSocietyFaq(getApplication())
            }
            val result = KbAiAssistantService.generateReply(
                query = textToSend,
                history = priorHistory,
                resident = currentResident,
                bills = currentBills,
                complaints = currentComplaints,
                faqDoc = cachedFaqDoc,
                languageCode = _uiState.value.languageCode
            )
            val botMessage = AiChatMessage(
                text = result.text,
                isUser = false,
                isPrivacyRefusal = result.isPrivacyRefusal,
                usedFallback = result.usedFallback
            )
            _uiState.update { current ->
                current.copy(
                    messages = current.messages + botMessage,
                    faqCount = cachedFaqDoc.faqs.size,
                    isSending = false
                )
            }
        }
    }

    private fun welcomeMessage(languageCode: String, resident: User?): AiChatMessage {
        val name = resident?.name?.takeIf { it.isNotBlank() } ?: "Resident"
        val plotLabel = resident?.plotId?.takeIf { it.isNotBlank() } ?: "your plot"
        val text = if (languageCode == AppLanguage.URDU.code) {
            "السلام علیکم! میں کے بی گارڈنز کا اے آئی اسسٹنٹ ہوں۔ میں آپ کے پلاٹ ($plotLabel) کے بلوں، شکایات اور سوسائٹی کے قوانین کے بارے میں اردو یا انگریزی میں مدد کر سکتا ہوں۔ رازداری کے تحت کسی دوسرے رہائشی کا ڈیٹا شیئر نہیں کیا جاتا۔"
        } else {
            "Assalam-o-Alaikum $name! I am the KB Gardens AI Assistant. Ask me in English or Urdu about your bills or complaints for $plotLabel, payment steps, or society FAQs. Other residents' data is strictly private."
        }
        return AiChatMessage(text = text, isUser = false)
    }
}
