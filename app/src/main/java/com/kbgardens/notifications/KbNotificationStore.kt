package com.kbgardens.notifications

import android.content.Context
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Process-local event signal emitted whenever background services or Firestore monitors
 * update the persisted notification inbox.
 */
object KbNotificationEvents {
    private val _updates = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    val updates: SharedFlow<Unit> = _updates.asSharedFlow()

    fun notifyInboxChanged() {
        _updates.tryEmit(Unit)
    }
}

/**
 * Local persistent store (per user UID) for:
 * - In-app Notification Center items (latest 100 entries)
 * - Deduplication keys for already-dispatched events
 * - Baseline initialization flags and previously seen document IDs/statuses
 * - Cached unpaid bills for daily background due-date reminders
 */
object KbNotificationStore {

    private const val PREFS_NAME = "kb_gardens_notifications_store"
    private const val MAX_INBOX_ITEMS = 100
    private const val MAX_NOTIFIED_KEYS = 400
    private const val KEY_ACTIVE_UID = "active_uid"
    private const val KEY_ACTIVE_IS_ADMIN = "active_is_admin"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun setActiveSession(context: Context, uid: String?, isAdmin: Boolean) {
        val cleanUid = uid?.trim().orEmpty()
        prefs(context).edit()
            .putString(KEY_ACTIVE_UID, cleanUid)
            .putBoolean(KEY_ACTIVE_IS_ADMIN, isAdmin)
            .apply()
    }

    fun getActiveUid(context: Context): String? =
        prefs(context).getString(KEY_ACTIVE_UID, null)?.trim()?.takeIf { it.isNotEmpty() }

    fun isActiveAdmin(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ACTIVE_IS_ADMIN, false)

    fun getInboxItems(context: Context, uid: String): List<KbNotificationItem> {
        val raw = prefs(context).getString(keyFor(uid, "inbox"), null) ?: return emptyList()
        return parseInboxJson(raw).sortedByDescending { it.createdAtMillis }
    }

    fun addOrUpdateInboxItems(context: Context, uid: String, newItems: List<KbNotificationItem>) {
        if (newItems.isEmpty()) return
        synchronized(this) {
            val existing = getInboxItems(context, uid).toMutableList()
            val byId = existing.associateBy { it.id }.toMutableMap()
            for (item in newItems) {
                val prev = byId[item.id]
                byId[item.id] = if (prev != null) {
                    item.copy(isRead = prev.isRead)
                } else {
                    item
                }
            }
            val merged = byId.values
                .sortedByDescending { it.createdAtMillis }
                .take(MAX_INBOX_ITEMS)
            saveInbox(context, uid, merged)
        }
        KbNotificationEvents.notifyInboxChanged()
    }

    fun markAsRead(context: Context, uid: String, notificationId: String) {
        synchronized(this) {
            val updated = getInboxItems(context, uid).map { item ->
                if (item.id == notificationId) item.copy(isRead = true) else item
            }
            saveInbox(context, uid, updated)
        }
        KbNotificationEvents.notifyInboxChanged()
    }

    fun markAllRead(context: Context, uid: String) {
        synchronized(this) {
            val updated = getInboxItems(context, uid).map { it.copy(isRead = true) }
            saveInbox(context, uid, updated)
        }
        KbNotificationEvents.notifyInboxChanged()
    }

    fun deleteNotification(context: Context, uid: String, notificationId: String) {
        synchronized(this) {
            val updated = getInboxItems(context, uid).filterNot { it.id == notificationId }
            saveInbox(context, uid, updated)
        }
        KbNotificationEvents.notifyInboxChanged()
    }

    fun clearInbox(context: Context, uid: String) {
        synchronized(this) {
            prefs(context).edit().remove(keyFor(uid, "inbox")).apply()
        }
        KbNotificationEvents.notifyInboxChanged()
    }

    fun getNotifiedKeys(context: Context, uid: String): Set<String> {
        val raw = prefs(context).getString(keyFor(uid, "notified_keys"), null) ?: return emptySet()
        return try {
            val array = JSONArray(raw)
            buildSet(array.length()) {
                for (i in 0 until array.length()) {
                    val value = array.optString(i).trim()
                    if (value.isNotEmpty()) add(value)
                }
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun addNotifiedKeys(context: Context, uid: String, keys: Collection<String>) {
        if (keys.isEmpty()) return
        synchronized(this) {
            val ordered = getNotifiedKeys(context, uid).toMutableList()
            for (key in keys) {
                if (key.isNotBlank() && !ordered.contains(key)) {
                    ordered.add(key)
                }
            }
            val trimmed = if (ordered.size > MAX_NOTIFIED_KEYS) {
                ordered.takeLast(MAX_NOTIFIED_KEYS)
            } else {
                ordered
            }
            val array = JSONArray()
            trimmed.forEach { array.put(it) }
            prefs(context).edit().putString(keyFor(uid, "notified_keys"), array.toString()).apply()
        }
    }

    fun isFeedBaselineInitialized(context: Context, uid: String, feed: String): Boolean =
        prefs(context).getBoolean(keyFor(uid, "baseline_$feed"), false)

    fun setFeedBaselineInitialized(context: Context, uid: String, feed: String) {
        prefs(context).edit().putBoolean(keyFor(uid, "baseline_$feed"), true).apply()
    }

    fun getSeenIds(context: Context, uid: String, feed: String): Set<String> =
        prefs(context).getStringSet(keyFor(uid, "seen_ids_$feed"), emptySet())?.toSet() ?: emptySet()

    fun saveSeenIds(context: Context, uid: String, feed: String, ids: Set<String>) {
        prefs(context).edit().putStringSet(keyFor(uid, "seen_ids_$feed"), ids.toSet()).apply()
    }

    fun getStatusMap(context: Context, uid: String, feed: String): Map<String, String> {
        val raw = prefs(context).getString(keyFor(uid, "status_map_$feed"), null) ?: return emptyMap()
        return try {
            val json = JSONObject(raw)
            buildMap {
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    put(key, json.optString(key))
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveStatusMap(context: Context, uid: String, feed: String, statuses: Map<String, String>) {
        val json = JSONObject()
        statuses.forEach { (k, v) -> json.put(k, v) }
        prefs(context).edit().putString(keyFor(uid, "status_map_$feed"), json.toString()).apply()
    }

    fun saveCachedBillsForReminders(
        context: Context,
        uid: String,
        bills: List<CachedBillReminderInfo>
    ) {
        val array = JSONArray()
        bills.forEach { bill ->
            array.put(
                JSONObject().apply {
                    put("id", bill.id)
                    put("utilityType", bill.utilityType)
                    put("billingMonth", bill.billingMonth)
                    put("amountPkr", bill.amountPkr)
                    put("dueDateMillis", bill.dueDateMillis)
                    put("status", bill.status)
                }
            )
        }
        prefs(context).edit().putString(keyFor(uid, "cached_bills"), array.toString()).apply()
    }

    fun getCachedBillsForReminders(context: Context, uid: String): List<CachedBillReminderInfo> {
        val raw = prefs(context).getString(keyFor(uid, "cached_bills"), null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    if (id.isEmpty()) continue
                    add(
                        CachedBillReminderInfo(
                            id = id,
                            utilityType = obj.optString("utilityType", "MAINTENANCE"),
                            billingMonth = obj.optString("billingMonth", ""),
                            amountPkr = obj.optDouble("amountPkr", 0.0),
                            dueDateMillis = obj.optLong("dueDateMillis", 0L),
                            status = obj.optString("status", "UNPAID")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveInbox(context: Context, uid: String, items: List<KbNotificationItem>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("body", item.body)
                    put("category", item.category.name)
                    put("targetType", item.targetType.name)
                    put("targetId", item.targetId ?: "")
                    put("createdAtMillis", item.createdAtMillis)
                    put("isRead", item.isRead)
                }
            )
        }
        prefs(context).edit().putString(keyFor(uid, "inbox"), array.toString()).apply()
    }

    private fun parseInboxJson(raw: String): List<KbNotificationItem> {
        return try {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val title = obj.optString("title").trim()
                    val body = obj.optString("body").trim()
                    if (id.isEmpty() || title.isEmpty()) continue
                    val category = runCatching {
                        KbNotificationCategory.valueOf(obj.optString("category", KbNotificationCategory.GENERAL.name))
                    }.getOrDefault(KbNotificationCategory.GENERAL)
                    val targetType = runCatching {
                        KbNotificationTargetType.valueOf(obj.optString("targetType", KbNotificationTargetType.HOME.name))
                    }.getOrDefault(KbNotificationTargetType.HOME)
                    val targetId = obj.optString("targetId", "").trim().takeIf { it.isNotEmpty() }
                    add(
                        KbNotificationItem(
                            id = id,
                            title = title,
                            body = body,
                            category = category,
                            targetType = targetType,
                            targetId = targetId,
                            createdAtMillis = obj.optLong("createdAtMillis", 0L),
                            isRead = obj.optBoolean("isRead", false)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun keyFor(uid: String, suffix: String): String = "${uid.trim()}_$suffix"
}
