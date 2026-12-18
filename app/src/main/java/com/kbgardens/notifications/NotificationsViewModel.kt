package com.kbgardens.notifications

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.ListenerRegistration
import com.kbgardens.data.model.Announcement
import com.kbgardens.data.model.Bill
import com.kbgardens.data.model.Complaint
import com.kbgardens.data.model.ListingInquiry
import com.kbgardens.data.model.Payment
import com.kbgardens.data.model.User
import com.kbgardens.data.repo.ComplaintRepository
import com.kbgardens.data.repo.ListingRepository
import com.kbgardens.data.repo.PaymentRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class KbNotificationFilter {
    ALL,
    BILL,
    PAYMENT,
    COMPLAINT,
    ANNOUNCEMENT,
    ADMIN_ALERT
}

data class NotificationsUiState(
    val items: List<KbNotificationItem> = emptyList(),
    val filteredItems: List<KbNotificationItem> = emptyList(),
    val unreadCount: Int = 0,
    val selectedFilter: KbNotificationFilter = KbNotificationFilter.ALL,
    val prefs: KbNotificationPrefs = KbNotificationPrefs(),
    val hasNotificationPermission: Boolean = true,
    val isAdmin: Boolean = false,
    val showSettingsDialog: Boolean = false
)

/**
 * ViewModel managing the in-app Notification Center inbox, notification preferences,
 * role-aware live Firestore event detection (supporting both Spark & Blaze plans),
 * and daily bill due-date reminder scheduling.
 */
class NotificationsViewModel @JvmOverloads constructor(
    application: Application,
    private val paymentRepository: PaymentRepository = PaymentRepository(),
    private val complaintRepository: ComplaintRepository = ComplaintRepository(),
    private val listingRepository: ListingRepository = ListingRepository()
) : AndroidViewModel(application) {

    private val appContext = application.applicationContext

    private val _uiState = MutableStateFlow(
        NotificationsUiState(
            prefs = KbNotificationPrefsStore.load(appContext),
            hasNotificationPermission = KbNotificationHelper.hasPostNotificationsPermission(appContext)
        )
    )
    val uiState: StateFlow<NotificationsUiState> = _uiState.asStateFlow()

    private var boundUid: String? = null
    private var boundIsAdmin: Boolean = false
    private var adminPaymentsReg: ListenerRegistration? = null
    private var adminComplaintsReg: ListenerRegistration? = null
    private var adminInquiriesReg: ListenerRegistration? = null

    init {
        viewModelScope.launch {
            KbNotificationEvents.updates.collect {
                reloadInboxFromStore()
            }
        }
    }

    fun bindUserSession(user: User?) {
        val uid = user?.uid?.trim()?.takeIf { it.isNotEmpty() }
        val isAdmin = user?.role == User.ROLE_ADMIN

        if (uid == null) {
            clearAdminListeners()
            boundUid = null
            boundIsAdmin = false
            KbNotificationStore.setActiveSession(appContext, null, false)
            KbBillReminderScheduler.cancelReminders(appContext)
            _uiState.update {
                NotificationsUiState(
                    prefs = KbNotificationPrefsStore.load(appContext),
                    hasNotificationPermission = KbNotificationHelper.hasPostNotificationsPermission(appContext),
                    isAdmin = false
                )
            }
            return
        }

        if (uid == boundUid && isAdmin == boundIsAdmin) {
            refreshPermissionState()
            return
        }

        clearAdminListeners()
        boundUid = uid
        boundIsAdmin = isAdmin
        KbNotificationStore.setActiveSession(appContext, uid, isAdmin)

        if (isAdmin) {
            KbBillReminderScheduler.cancelReminders(appContext)
            attachAdminMonitors(uid)
        } else {
            KbBillReminderScheduler.schedulePeriodicReminders(appContext)
        }

        reloadInboxFromStore()
        refreshPermissionState()
    }

    fun refreshPermissionState() {
        val granted = KbNotificationHelper.hasPostNotificationsPermission(appContext)
        val prefs = KbNotificationPrefsStore.load(appContext)
        _uiState.update { it.copy(hasNotificationPermission = granted, prefs = prefs) }
    }

    fun onResidentBillsUpdated(user: User?, bills: List<Bill>) {
        val uid = user?.uid?.trim()?.takeIf { it.isNotEmpty() } ?: return
        if (user.role != User.ROLE_RESIDENT) return

        val cached = bills.mapNotNull { CachedBillReminderInfo.fromBill(it) }
        KbNotificationStore.saveCachedBillsForReminders(appContext, uid, cached)

        val prefs = KbNotificationPrefsStore.load(appContext)
        val now = System.currentTimeMillis()
        val baselineReady = KbNotificationStore.isFeedBaselineInitialized(appContext, uid, FEED_BILLS)
        val seenIds = KbNotificationStore.getSeenIds(appContext, uid, FEED_BILLS)
        val notifiedKeys = KbNotificationStore.getNotifiedKeys(appContext, uid)

        val newBillAlerts = if (prefs.isCategoryEnabled(KbNotificationCategory.BILL)) {
            KbNotificationEvaluator.evaluateNewBills(
                bills = bills,
                baselineInitialized = baselineReady,
                seenBillIds = seenIds,
                notifiedKeys = notifiedKeys,
                nowMillis = now
            )
        } else {
            emptyList()
        }

        val currentBillIds = bills.mapNotNull { it.id?.trim()?.takeIf { id -> id.isNotEmpty() } }.toSet()
        KbNotificationStore.saveSeenIds(appContext, uid, FEED_BILLS, seenIds + currentBillIds)
        if (!baselineReady) {
            KbNotificationStore.setFeedBaselineInitialized(appContext, uid, FEED_BILLS)
        }

        val dueAlerts = if (prefs.isCategoryEnabled(KbNotificationCategory.BILL)) {
            val updatedNotified = notifiedKeys + newBillAlerts.map { it.eventKey }
            KbNotificationEvaluator.evaluateBillDueReminders(
                bills = cached,
                nowMillis = now,
                leadDays = prefs.billReminderDaysBefore,
                notifiedKeys = updatedNotified
            )
        } else {
            emptyList()
        }

        dispatchEvaluated(uid, newBillAlerts + dueAlerts, prefs)
    }

    fun onResidentPaymentsUpdated(user: User?, payments: List<Payment>) {
        val uid = user?.uid?.trim()?.takeIf { it.isNotEmpty() } ?: return
        if (user.role != User.ROLE_RESIDENT) return

        val prefs = KbNotificationPrefsStore.load(appContext)
        val baselineReady = KbNotificationStore.isFeedBaselineInitialized(appContext, uid, FEED_PAYMENTS)
        val prevStatuses = KbNotificationStore.getStatusMap(appContext, uid, FEED_PAYMENTS)
        val notifiedKeys = KbNotificationStore.getNotifiedKeys(appContext, uid)

        val evaluated = if (prefs.isCategoryEnabled(KbNotificationCategory.PAYMENT)) {
            KbNotificationEvaluator.evaluateResidentPaymentUpdates(
                payments = payments,
                baselineInitialized = baselineReady,
                previousStatuses = prevStatuses,
                notifiedKeys = notifiedKeys,
                nowMillis = System.currentTimeMillis()
            )
        } else {
            emptyList()
        }

        val latestStatuses = payments.mapNotNull { payment ->
            val id = payment.id?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val status = payment.status?.trim()?.uppercase().orEmpty()
            id to status
        }.toMap()
        KbNotificationStore.saveStatusMap(appContext, uid, FEED_PAYMENTS, prevStatuses + latestStatuses)
        if (!baselineReady) {
            KbNotificationStore.setFeedBaselineInitialized(appContext, uid, FEED_PAYMENTS)
        }

        dispatchEvaluated(uid, evaluated, prefs)
    }

    fun onResidentComplaintsUpdated(user: User?, complaints: List<Complaint>) {
        val uid = user?.uid?.trim()?.takeIf { it.isNotEmpty() } ?: return
        if (user.role != User.ROLE_RESIDENT) return

        val prefs = KbNotificationPrefsStore.load(appContext)
        val baselineReady = KbNotificationStore.isFeedBaselineInitialized(appContext, uid, FEED_COMPLAINTS)
        val prevStatuses = KbNotificationStore.getStatusMap(appContext, uid, FEED_COMPLAINTS)
        val notifiedKeys = KbNotificationStore.getNotifiedKeys(appContext, uid)

        val evaluated = if (prefs.isCategoryEnabled(KbNotificationCategory.COMPLAINT)) {
            KbNotificationEvaluator.evaluateResidentComplaintUpdates(
                complaints = complaints,
                baselineInitialized = baselineReady,
                previousStatuses = prevStatuses,
                notifiedKeys = notifiedKeys,
                nowMillis = System.currentTimeMillis()
            )
        } else {
            emptyList()
        }

        val latestStatuses = complaints.mapNotNull { complaint ->
            val id = complaint.id?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val status = complaint.status?.trim()?.uppercase().orEmpty()
            id to status
        }.toMap()
        KbNotificationStore.saveStatusMap(appContext, uid, FEED_COMPLAINTS, prevStatuses + latestStatuses)
        if (!baselineReady) {
            KbNotificationStore.setFeedBaselineInitialized(appContext, uid, FEED_COMPLAINTS)
        }

        dispatchEvaluated(uid, evaluated, prefs)
    }

    fun onAnnouncementsUpdated(user: User?, announcements: List<Announcement>) {
        val uid = user?.uid?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val isAdmin = user.role == User.ROLE_ADMIN

        val prefs = KbNotificationPrefsStore.load(appContext)
        val baselineReady = KbNotificationStore.isFeedBaselineInitialized(appContext, uid, FEED_ANNOUNCEMENTS)
        val seenIds = KbNotificationStore.getSeenIds(appContext, uid, FEED_ANNOUNCEMENTS)
        val notifiedKeys = KbNotificationStore.getNotifiedKeys(appContext, uid)

        val evaluated = if (prefs.isCategoryEnabled(KbNotificationCategory.ANNOUNCEMENT)) {
            KbNotificationEvaluator.evaluateAnnouncements(
                announcements = announcements,
                baselineInitialized = baselineReady,
                seenIds = seenIds,
                notifiedKeys = notifiedKeys,
                isAdmin = isAdmin,
                nowMillis = System.currentTimeMillis()
            )
        } else {
            emptyList()
        }

        val currentIds = announcements.mapNotNull { it.id?.trim()?.takeIf { id -> id.isNotEmpty() } }.toSet()
        KbNotificationStore.saveSeenIds(appContext, uid, FEED_ANNOUNCEMENTS, seenIds + currentIds)
        if (!baselineReady) {
            KbNotificationStore.setFeedBaselineInitialized(appContext, uid, FEED_ANNOUNCEMENTS)
        }

        dispatchEvaluated(uid, evaluated, prefs)
    }

    private fun attachAdminMonitors(uid: String) {
        adminPaymentsReg = paymentRepository.listenToAllPayments(object : PaymentRepository.PaymentsListener {
            override fun onPaymentsUpdated(payments: MutableList<Payment>) {
                handleAdminPayments(uid, payments)
            }

            override fun onError(exception: Exception) {
                // Handled silently; primary payment screen reports fetch errors.
            }
        })

        adminComplaintsReg = complaintRepository.listenToAllComplaints(object : ComplaintRepository.ComplaintsListener {
            override fun onComplaintsUpdated(complaints: MutableList<Complaint>) {
                handleAdminComplaints(uid, complaints)
            }

            override fun onError(exception: Exception) {
                // Handled silently; primary complaints screen reports fetch errors.
            }
        })

        adminInquiriesReg = listingRepository.listenToAllInquiries(object : ListingRepository.InquiriesListener {
            override fun onInquiriesUpdated(inquiries: MutableList<ListingInquiry>) {
                handleAdminInquiries(uid, inquiries)
            }

            override fun onError(exception: Exception) {
                // Handled silently; primary invest screen reports fetch errors.
            }
        })
    }

    private fun handleAdminPayments(uid: String, payments: List<Payment>) {
        val prefs = KbNotificationPrefsStore.load(appContext)
        val baselineReady = KbNotificationStore.isFeedBaselineInitialized(appContext, uid, FEED_ADMIN_PAYMENTS)
        val seenIds = KbNotificationStore.getSeenIds(appContext, uid, FEED_ADMIN_PAYMENTS)
        val notifiedKeys = KbNotificationStore.getNotifiedKeys(appContext, uid)

        val evaluated = if (prefs.isCategoryEnabled(KbNotificationCategory.ADMIN_ALERT)) {
            KbNotificationEvaluator.evaluateAdminPendingPayments(
                payments = payments,
                baselineInitialized = baselineReady,
                seenPaymentIds = seenIds,
                notifiedKeys = notifiedKeys,
                nowMillis = System.currentTimeMillis()
            )
        } else {
            emptyList()
        }

        val currentIds = payments.mapNotNull { it.id?.trim()?.takeIf { id -> id.isNotEmpty() } }.toSet()
        KbNotificationStore.saveSeenIds(appContext, uid, FEED_ADMIN_PAYMENTS, seenIds + currentIds)
        if (!baselineReady) {
            KbNotificationStore.setFeedBaselineInitialized(appContext, uid, FEED_ADMIN_PAYMENTS)
        }

        dispatchEvaluated(uid, evaluated, prefs)
    }

    private fun handleAdminComplaints(uid: String, complaints: List<Complaint>) {
        val prefs = KbNotificationPrefsStore.load(appContext)
        val baselineReady = KbNotificationStore.isFeedBaselineInitialized(appContext, uid, FEED_ADMIN_COMPLAINTS)
        val seenIds = KbNotificationStore.getSeenIds(appContext, uid, FEED_ADMIN_COMPLAINTS)
        val notifiedKeys = KbNotificationStore.getNotifiedKeys(appContext, uid)

        val evaluated = if (prefs.isCategoryEnabled(KbNotificationCategory.ADMIN_ALERT)) {
            KbNotificationEvaluator.evaluateAdminNewComplaints(
                complaints = complaints,
                baselineInitialized = baselineReady,
                seenComplaintIds = seenIds,
                notifiedKeys = notifiedKeys,
                nowMillis = System.currentTimeMillis()
            )
        } else {
            emptyList()
        }

        val currentIds = complaints.mapNotNull { it.id?.trim()?.takeIf { id -> id.isNotEmpty() } }.toSet()
        KbNotificationStore.saveSeenIds(appContext, uid, FEED_ADMIN_COMPLAINTS, seenIds + currentIds)
        if (!baselineReady) {
            KbNotificationStore.setFeedBaselineInitialized(appContext, uid, FEED_ADMIN_COMPLAINTS)
        }

        dispatchEvaluated(uid, evaluated, prefs)
    }

    private fun handleAdminInquiries(uid: String, inquiries: List<ListingInquiry>) {
        val prefs = KbNotificationPrefsStore.load(appContext)
        val baselineReady = KbNotificationStore.isFeedBaselineInitialized(appContext, uid, FEED_ADMIN_INQUIRIES)
        val seenIds = KbNotificationStore.getSeenIds(appContext, uid, FEED_ADMIN_INQUIRIES)
        val notifiedKeys = KbNotificationStore.getNotifiedKeys(appContext, uid)

        val evaluated = if (prefs.isCategoryEnabled(KbNotificationCategory.ADMIN_ALERT)) {
            KbNotificationEvaluator.evaluateAdminNewInquiries(
                inquiries = inquiries,
                baselineInitialized = baselineReady,
                seenInquiryIds = seenIds,
                notifiedKeys = notifiedKeys,
                nowMillis = System.currentTimeMillis()
            )
        } else {
            emptyList()
        }

        val currentIds = inquiries.mapNotNull { it.id?.trim()?.takeIf { id -> id.isNotEmpty() } }.toSet()
        KbNotificationStore.saveSeenIds(appContext, uid, FEED_ADMIN_INQUIRIES, seenIds + currentIds)
        if (!baselineReady) {
            KbNotificationStore.setFeedBaselineInitialized(appContext, uid, FEED_ADMIN_INQUIRIES)
        }

        dispatchEvaluated(uid, evaluated, prefs)
    }

    private fun dispatchEvaluated(
        uid: String,
        evaluated: List<EvaluatedNotification>,
        prefs: KbNotificationPrefs
    ) {
        if (evaluated.isEmpty()) return
        KbNotificationStore.addOrUpdateInboxItems(appContext, uid, evaluated.map { it.item })
        KbNotificationStore.addNotifiedKeys(appContext, uid, evaluated.map { it.eventKey })

        if (!prefs.enabled) return
        evaluated.filter { it.showSystemNotification }.forEach { entry ->
            if (prefs.isCategoryEnabled(entry.item.category)) {
                KbNotificationHelper.showNotification(
                    context = appContext,
                    title = entry.item.title,
                    body = entry.item.body,
                    category = entry.item.category,
                    targetType = entry.item.targetType,
                    targetId = entry.item.targetId,
                    notificationId = entry.item.id
                )
            }
        }
    }

    fun markAsRead(notificationId: String) {
        val uid = boundUid ?: return
        KbNotificationStore.markAsRead(appContext, uid, notificationId)
    }

    fun markAllRead() {
        val uid = boundUid ?: return
        KbNotificationStore.markAllRead(appContext, uid)
    }

    fun deleteNotification(notificationId: String) {
        val uid = boundUid ?: return
        KbNotificationStore.deleteNotification(appContext, uid, notificationId)
    }

    fun clearAll() {
        val uid = boundUid ?: return
        KbNotificationStore.clearInbox(appContext, uid)
    }

    fun selectFilter(filter: KbNotificationFilter) {
        _uiState.update { state ->
            state.copy(
                selectedFilter = filter,
                filteredItems = applyFilter(state.items, filter)
            )
        }
    }

    fun openSettingsDialog() {
        refreshPermissionState()
        _uiState.update { it.copy(showSettingsDialog = true) }
    }

    fun dismissSettingsDialog() {
        _uiState.update { it.copy(showSettingsDialog = false) }
    }

    fun updatePrefs(transform: (KbNotificationPrefs) -> KbNotificationPrefs) {
        val updated = transform(_uiState.value.prefs)
        KbNotificationPrefsStore.save(appContext, updated)
        _uiState.update { it.copy(prefs = updated) }
        val uid = boundUid
        if (!uid.isNullOrBlank() && !boundIsAdmin) {
            if (updated.enabled && updated.billsAndDueReminders) {
                KbBillReminderScheduler.schedulePeriodicReminders(appContext)
            } else {
                KbBillReminderScheduler.cancelReminders(appContext)
            }
        }
    }

    private fun reloadInboxFromStore() {
        val uid = boundUid
        val items = if (uid.isNullOrBlank()) {
            emptyList()
        } else {
            KbNotificationStore.getInboxItems(appContext, uid)
        }
        val prefs = KbNotificationPrefsStore.load(appContext)
        _uiState.update { state ->
            state.copy(
                items = items,
                filteredItems = applyFilter(items, state.selectedFilter),
                unreadCount = items.count { !it.isRead },
                prefs = prefs,
                isAdmin = boundIsAdmin
            )
        }
    }

    private fun clearAdminListeners() {
        adminPaymentsReg?.remove()
        adminPaymentsReg = null
        adminComplaintsReg?.remove()
        adminComplaintsReg = null
        adminInquiriesReg?.remove()
        adminInquiriesReg = null
    }

    override fun onCleared() {
        super.onCleared()
        clearAdminListeners()
    }

    companion object {
        private const val FEED_BILLS = "bills"
        private const val FEED_PAYMENTS = "payments"
        private const val FEED_COMPLAINTS = "complaints"
        private const val FEED_ANNOUNCEMENTS = "announcements"
        private const val FEED_ADMIN_PAYMENTS = "admin_payments"
        private const val FEED_ADMIN_COMPLAINTS = "admin_complaints"
        private const val FEED_ADMIN_INQUIRIES = "admin_inquiries"

        internal fun applyFilter(
            items: List<KbNotificationItem>,
            filter: KbNotificationFilter
        ): List<KbNotificationItem> {
            return when (filter) {
                KbNotificationFilter.ALL -> items
                KbNotificationFilter.BILL -> items.filter { it.category == KbNotificationCategory.BILL }
                KbNotificationFilter.PAYMENT -> items.filter { it.category == KbNotificationCategory.PAYMENT }
                KbNotificationFilter.COMPLAINT -> items.filter { it.category == KbNotificationCategory.COMPLAINT }
                KbNotificationFilter.ANNOUNCEMENT -> items.filter { it.category == KbNotificationCategory.ANNOUNCEMENT }
                KbNotificationFilter.ADMIN_ALERT -> items.filter { it.category == KbNotificationCategory.ADMIN_ALERT }
            }
        }
    }
}
