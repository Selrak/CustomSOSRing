package com.lorenzomarci.sosring

import android.content.Context
import org.json.JSONObject

/** An escalating reminder in progress for one unread message notification. */
data class PendingEscalation(
    val notificationKey: String,
    val authorizationId: String,
    val startedAtMillis: Long,
    val contactIsVip: Boolean
)

/**
 * Temporary authorizations (lot 4) and their runtime state: which conversation is bound to which
 * authorization (WhatsApp ids are anonymous "@lid", so the name match is remembered), the last
 * event seen per conversation (to alert once per new message) and the escalation in progress.
 */
class TemporaryAuthorizationStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun all(): List<TemporaryAuthorization> = TemporaryAuthorizationCodec.decode(prefs.getString(KEY_LIST, "[]"))

    fun save(list: List<TemporaryAuthorization>) {
        prefs.edit().putString(KEY_LIST, TemporaryAuthorizationCodec.encode(list)).apply()
    }

    fun upsert(a: TemporaryAuthorization) = save(all().filterNot { it.id == a.id } + a)

    fun revoke(id: String) = save(all().map { if (it.id == id) it.copy(revoked = true) else it })

    /** Removes an ended or revoked authorization from the list (the trash icon). */
    fun delete(id: String) = save(all().filterNot { it.id == id })

    fun boundAuthorization(conversationHash: String): String? = obj(KEY_BINDINGS).optString(conversationHash).ifBlank { null }

    fun bind(conversationHash: String, authorizationId: String) =
        put(KEY_BINDINGS, obj(KEY_BINDINGS).put(conversationHash, authorizationId))

    /** True once per new message of a conversation (notification updates repeat the same event). */
    fun isNewEvent(conversationHash: String, fingerprint: String): Boolean {
        val events = obj(KEY_EVENTS)
        if (events.optString(conversationHash) == fingerprint) return false
        put(KEY_EVENTS, events.put(conversationHash, fingerprint))
        return true
    }

    /** Option (default on): a swipe counts as reading the message, if its text was visible. */
    var swipeCountsAsRead: Boolean
        get() = prefs.getBoolean(KEY_SWIPE_READ, true)
        set(value) = prefs.edit().putBoolean(KEY_SWIPE_READ, value).apply()

    var pendingEscalation: PendingEscalation?
        get() = prefs.getString(KEY_ESCALATION, null)?.let {
            runCatching {
                val o = JSONObject(it)
                PendingEscalation(o.getString("key"), o.getString("auth"), o.getLong("start"), o.optBoolean("vip"))
            }.getOrNull()
        }
        set(value) {
            prefs.edit().apply {
                if (value == null) remove(KEY_ESCALATION) else putString(KEY_ESCALATION, JSONObject()
                    .put("key", value.notificationKey).put("auth", value.authorizationId)
                    .put("start", value.startedAtMillis).put("vip", value.contactIsVip).toString())
            }.apply()
        }

    private fun obj(key: String) = runCatching { JSONObject(prefs.getString(key, "{}") ?: "{}") }.getOrDefault(JSONObject())
    private fun put(key: String, value: JSONObject) = prefs.edit().putString(key, value.toString()).apply()

    companion object {
        private const val PREFS = "temporary_authorizations"
        const val KEY_LIST = "list"
        private const val KEY_BINDINGS = "bindings"
        private const val KEY_EVENTS = "last_events"
        private const val KEY_ESCALATION = "escalation"
        private const val KEY_SWIPE_READ = "swipe_counts_as_read"
    }
}

/** The sender's display name of a direct-message notification, wherever the app puts it. */
object MessageSender {
    fun name(lastMessageSender: CharSequence?, senderPersonName: CharSequence?,
             conversationTitle: CharSequence?, title: CharSequence?): String? =
        listOf(lastMessageSender, senderPersonName, conversationTitle, title)
            .firstOrNull { !it.isNullOrBlank() }?.toString()?.trim()
}
