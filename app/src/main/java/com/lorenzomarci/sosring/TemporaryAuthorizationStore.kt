package com.lorenzomarci.sosring

import android.content.Context
import org.json.JSONObject
import java.util.UUID

/** An escalating reminder in progress for one unread message notification. */
data class PendingEscalation(
    val notificationKey: String,
    val authorizationId: String,
    val startedAtMillis: Long,
    val contactIsVip: Boolean,
    /** The sender, to know which access applies to them when a step is due. Erased with the reminder. */
    val app: MessageApp? = null,
    val senderName: String? = null,
    val senderNumber: String? = null,
    /** The group it was written in. */
    val discussion: Discussion? = null
)

/**
 * Temporary authorizations (lot 4) and their runtime state: which conversation is bound to which
 * authorization (WhatsApp ids are anonymous "@lid", so the name match is remembered), the last
 * event seen per conversation (to alert once per new message) and the escalation in progress.
 */
class TemporaryAuthorizationStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    init {
        val old = prefs.getString(KEY_GROUPS, null)
        if (Groups.isOld(old)) convertGroups(old)
    }

    fun all(): List<TemporaryAuthorization> = TemporaryAuthorizationCodec.decode(prefs.getString(KEY_LIST, "[]"), groups)

    val groups: List<Group> get() = Groups.decode(prefs.getString(KEY_GROUPS, null))

    /**
     * Saves the groups, and with them the accesses and shortcuts: they follow at once, and keep the
     * members of a deleted group. Those for exactly the people of [named], without a group, become for it.
     */
    fun saveGroups(groups: List<Group>, named: Group? = null) {
        val before = all()
        val after = before.map { a ->
            if (named != null && !a.everyone && Groups.isFor(named, a.people, a.groups)) a.copy(groups = listOf(named)) else Groups.follow(a, groups) }
        val shortcuts = shortcuts().map { s ->
            if (named != null && !s.everyone && Groups.isFor(named, s.people, s.groups)) s.copy(groups = listOf(named)) else Groups.follow(s, groups) }
        prefs.edit().putString(KEY_GROUPS, Groups.encode(groups)).putString(KEY_LIST, TemporaryAuthorizationCodec.encode(after))
            .putString(KEY_SHORTCUTS, TemporaryAuthorizationCodec.encodeShortcuts(shortcuts)).apply()
        // A new name alone is not a change of the access.
        val changed = after.filter { a -> before.any { it.id == a.id && (it.people != a.people || it.discussions != a.discussions) } }.map { it.id }.toSet()
        saved(before.filter { it.id in changed }, after.filter { it.id in changed })
    }

    /** Once, at the update. Each name becomes the group of the accesses and shortcuts for exactly these people. */
    private fun convertGroups(old: String?) {
        val groups = Groups.fromOld(old) { UUID.randomUUID().toString() }
        fun of(people: List<AccessPerson>) = groups.firstOrNull { Groups.isFor(it, people, emptyList()) }.let(::listOfNotNull)
        prefs.edit().putString(KEY_GROUPS, Groups.encode(groups))
            .putString(KEY_LIST, TemporaryAuthorizationCodec.encode(TemporaryAuthorizationCodec.decode(prefs.getString(KEY_LIST, "[]")).map { it.copy(groups = of(it.people)) }))
            .putString(KEY_SHORTCUTS, TemporaryAuthorizationCodec.encodeShortcuts(
                TemporaryAuthorizationCodec.decodeShortcuts(prefs.getString(KEY_SHORTCUTS, "[]")).map { it.copy(groups = of(it.people)) }))
            .apply()
    }

    fun save(accesses: List<TemporaryAuthorization>) {
        val before = all()
        // The list may come from before a change of the groups.
        val list = groups.let { g -> accesses.map { Groups.follow(it, g) } }
        prefs.edit().putString(KEY_LIST, TemporaryAuthorizationCodec.encode(list)).apply()
        saved(before, list)
    }

    /** An access whose people changed must recognise its conversations again. */
    private fun saved(before: List<TemporaryAuthorization>, list: List<TemporaryAuthorization>) {
        val changed = TemporaryAuthorizationPolicy.withOtherPeople(before, list)
        if (changed.isNotEmpty()) {
            val bindings = obj(KEY_BINDINGS)
            bindings.keys().asSequence().toList().filter { bindings.optString(it) in changed }.forEach { bindings.remove(it) }
            put(KEY_BINDINGS, bindings)
        }
        list.forEach { a -> before.firstOrNull { it.id == a.id && it != a }?.let { TemporaryEscalation.peopleChanged(appContext, it, a) } }
        EventLog.add(appContext, EventLogPolicy.accessChanges(before, list, System.currentTimeMillis()))
        ShortcutWidget.refresh(appContext)
        CallMonitorService.getInstance()?.refreshNotification()
    }

    fun upsert(a: TemporaryAuthorization) = save(all().filterNot { it.id == a.id } + a)

    /** One list, shared by the app and the home screen widget. */
    fun shortcuts(): List<AccessShortcut> = TemporaryAuthorizationCodec.decodeShortcuts(prefs.getString(KEY_SHORTCUTS, "[]"), groups = groups)

    fun saveShortcuts(shortcuts: List<AccessShortcut>) {
        val list = groups.let { g -> shortcuts.map { Groups.follow(it, g) } }
        prefs.edit().putString(KEY_SHORTCUTS, TemporaryAuthorizationCodec.encodeShortcuts(list)).apply()
        ShortcutWidget.refresh(appContext)
    }

    /** Once, at the update: a day of the week becomes a number of days, counted from that day on. */
    fun convertWeekdayShortcuts() {
        if (prefs.getString(KEY_SHORTCUTS, null)?.contains("\"day\":") == true) shortcuts().let { if (it.isNotEmpty()) saveShortcuts(it) }
    }

    /** Night hours of every "except at night" access; the "until tonight" ones follow a change. */
    var nightHours: NightHours
        get() = NightHours(prefs.getInt(KEY_NIGHT_START, NightHours.DEFAULT.startMinute),
            prefs.getInt(KEY_NIGHT_END, NightHours.DEFAULT.endMinute))
        set(value) {
            prefs.edit().putInt(KEY_NIGHT_START, value.startMinute).putInt(KEY_NIGHT_END, value.endMinute).apply()
            save(TemporaryAccessRules.followNight(all(), value, System.currentTimeMillis()))
        }

    fun stop(id: String, now: Long) = save(all().map { if (it.id == id) TemporaryAccessRules.stop(it, now) else it })

    fun delete(id: String) = save(all().filterNot { it.id == id })

    fun boundAuthorization(conversationHash: String): String? = obj(KEY_BINDINGS).optString(conversationHash).ifBlank { null }

    fun bind(conversationHash: String, authorizationId: String) =
        put(KEY_BINDINGS, obj(KEY_BINDINGS).put(conversationHash, authorizationId))

    /** True once per new message of a conversation (notification updates repeat the same event). */
    fun isNewEvent(conversationHash: String, fingerprint: String): Boolean {
        val events = obj(KEY_EVENTS)
        if (events.optString(conversationHash) == fingerprint) return false
        events.remove(conversationHash)   // put back last: the first ones are the oldest
        events.put(conversationHash, fingerprint)
        put(KEY_EVENTS, events.keepLast(MAX_EVENTS))
        return true
    }

    /** The groups seen in a notification for a year, offered in the panel. */
    val seenDiscussions: List<SeenDiscussion> get() = DiscussionCodec.decodeSeen(prefs.getString(KEY_SEEN, null))

    fun usedPeople(): List<AccessPerson> = shortcuts().flatMap { it.people } + all().flatMap { it.people }

    /** The accesses, with the groups that the names typed by hand stand for. To decide, not to save. */
    fun resolved(): List<TemporaryAuthorization> = TypedNames.resolve(all(), seenDiscussions.map { it.discussion })

    fun noteDiscussion(d: Discussion, now: Long) {
        val before = seenDiscussions
        val after = SeenDiscussions.seen(before, d, now)
        if (after !== before) prefs.edit().putString(KEY_SEEN, DiscussionCodec.encodeSeen(after)).apply()
    }

    /** One more message of a group; true if it alerts. Call [groupAlerted] once the alert was really played. */
    fun groupAlerts(key: String, scope: DiscussionScope, now: Long): Boolean {
        val before = pace(key)
        if (DiscussionPace.alerts(before, now, scope)) return true
        savePace(key, before!!.copy(silent = before.silent + 1))
        return false
    }

    fun groupAlerted(key: String, now: Long) = savePace(key, DiscussionPace.State(now, 0))

    private fun pace(key: String): DiscussionPace.State? =
        obj(KEY_PACE).optJSONObject(key)?.let { DiscussionPace.State(it.optLong("at"), it.optInt("silent")) }

    private fun savePace(key: String, state: DiscussionPace.State) {
        val all = obj(KEY_PACE)
        all.remove(key)
        all.put(key, JSONObject().put("at", state.alertedAt).put("silent", state.silent))
        put(KEY_PACE, all.keepLast(MAX_PACES))
    }

    /** Option (default on): a swipe counts as reading the message, if its text was visible. */
    var swipeCountsAsRead: Boolean
        get() = prefs.getBoolean(KEY_SWIPE_READ, true)
        set(value) = prefs.edit().putBoolean(KEY_SWIPE_READ, value).apply()

    var pendingEscalation: PendingEscalation?
        get() = prefs.getString(KEY_ESCALATION, null)?.let {
            runCatching {
                val o = JSONObject(it)
                PendingEscalation(o.getString("key"), o.getString("auth"), o.getLong("start"), o.optBoolean("vip"),
                    MessageApp.fromStorageId(o.optString("app")), o.optString("name").ifBlank { null }, o.optString("number").ifBlank { null },
                    DiscussionCodec.decodeOne(o.optString("group")))
            }.getOrNull()
        }
        set(value) {
            prefs.edit().apply {
                if (value == null) remove(KEY_ESCALATION) else putString(KEY_ESCALATION, JSONObject()
                    .put("key", value.notificationKey).put("auth", value.authorizationId)
                    .put("start", value.startedAtMillis).put("vip", value.contactIsVip)
                    .put("app", value.app?.storageId).put("name", value.senderName).put("number", value.senderNumber)
                    .put("group", value.discussion?.let(DiscussionCodec::encodeOne)).toString())
            }.apply()
        }

    private fun JSONObject.keepLast(max: Int): JSONObject =
        apply { keys().asSequence().take((length() - max).coerceAtLeast(0)).toList().forEach(::remove) }

    private fun obj(key: String) = runCatching { JSONObject(prefs.getString(key, "{}") ?: "{}") }.getOrDefault(JSONObject())
    private fun put(key: String, value: JSONObject) = prefs.edit().putString(key, value.toString()).apply()

    companion object {
        private const val PREFS = "temporary_authorizations"
        const val KEY_LIST = "list"
        private const val KEY_SHORTCUTS = "shortcuts"
        private const val KEY_GROUPS = "groups"
        private const val KEY_NIGHT_START = "night_start"
        private const val KEY_NIGHT_END = "night_end"
        private const val KEY_BINDINGS = "bindings"
        private const val KEY_EVENTS = "last_events"
        private const val MAX_EVENTS = 300
        private const val KEY_SEEN = "discussions"
        private const val KEY_PACE = "discussion_pace"
        private const val MAX_PACES = 100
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
