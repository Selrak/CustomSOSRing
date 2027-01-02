package com.lorenzomarci.sosring

import org.json.JSONArray
import org.json.JSONObject

/** Stored by name in the log: never rename one, never reuse a name. */
enum class EventKind {
    CALL, OTHER_APP_CALL, MESSAGE, REMINDER, REMINDER_STOPPED,
    ACCESS_ADDED, ACCESS_CHANGED, ACCESS_EXTENDED, ACCESS_RESTARTED, ACCESS_STOPPED, ACCESS_DELETED, ACCESS_STARTED, ACCESS_ENDED,
    VIP_ADDED, VIP_REMOVED, PAUSED, PAUSE_LIFTED, PAUSE_ENDED,
    MONITORING_STARTED, MONITORING_STOPPED, MONITORING_REFUSED, NOTIFICATIONS_LOST, NOTIFICATIONS_BACK, PERMISSION_MISSING;

    val isAccess: Boolean get() = name.startsWith("ACCESS_")
}

/** Why there was no alert, or only a part of it; or why a reminder stopped. Stored by name too. */
enum class EventReason {
    NO_ACCESS, NIGHT, CALLS_OFF, MESSAGES_OFF, PAUSED, PHONE_AUDIBLE, IN_CALL, ALREADY_ALERTING, VIP_MESSAGE, FAILED, LOCKED,
    OVERRULED, READ, ACCESS_OVER, MAX_REACHED, GROUP_PACE, ANSWERED
}

enum class CallEnding { ANSWERED, UNANSWERED }

/** What the app did for a call or a message, and under which access. */
data class AlertOutcome(
    val rang: Boolean = false, val vibrated: Boolean = false, val why: EventReason? = null, val access: TemporaryAuthorization? = null
)

/**
 * One line of the event log. It holds names, never a number nor the text of a message. The words are
 * chosen when it is shown, so that they follow the language of the phone.
 */
data class LogEvent(
    val at: Long,
    val kind: EventKind,
    /** A later line with the same id replaces this one: a call is written when it rings, then when it ends. */
    val id: String? = null,
    val who: String? = null,
    /** The caller is hidden, not merely absent from the contacts. */
    val hidden: Boolean = false,
    val vip: Boolean = false,
    val app: MessageApp? = null,
    /** For an access: how it alerts. For the rest: what the app did. */
    val rings: Boolean = false,
    val vibrates: Boolean = false,
    val why: EventReason? = null,
    /** The people of the access: names, [EventLogPolicy.EVERYONE] or [EventLogPolicy.UNNAMED]. */
    val access: List<String>? = null,
    /** Which call of a VIP in the window. */
    val count: Int? = null,
    val volume: Int? = null,
    val from: Long? = null,
    val until: Long? = null,
    val ending: CallEnding? = null,
    val silenced: Boolean = false,
    /** The group conversation of a message or a call. */
    val group: String? = null
) {
    val alerted: Boolean get() = rings || vibrates

    fun with(outcome: AlertOutcome): LogEvent = copy(rings = outcome.rang, vibrates = outcome.vibrated, why = outcome.why,
        access = outcome.access?.let(EventLogPolicy::people))
}

object EventLogPolicy {
    const val KEEP_MS = 60 * 24 * 60 * 60_000L
    const val EVERYONE = "*"
    const val UNNAMED = "#"
    const val ALL_GROUPS = "*g"

    private val digitRuns = Regex("""[+(]?\d[\d\s().\-\u00A0\u202F]{4,}\d""")

    /** A name fit for the log: null when it is only a number; a number inside a name is masked. */
    fun safeName(name: CharSequence?): String? {
        val text = digitRuns.replace(name?.toString()?.trim().orEmpty()) { if (it.value.count(Char::isDigit) >= 6) "…" else it.value }
        return text.takeIf { t -> t.any { !it.isDigit() && !it.isWhitespace() && it !in "+-().…/#*" } }
    }

    /** The events that are about what someone did; the others already carry the app's own names. */
    val FROM_SOMEONE = setOf(EventKind.CALL, EventKind.MESSAGE, EventKind.REMINDER, EventKind.REMINDER_STOPPED)

    /**
     * One name per person, whatever the app they use: the one given in this app, a VIP's first, else
     * the contact card's, else the one shown by the messaging app. [numbers]: the surest ones first.
     */
    fun personName(vips: List<AccessPerson>, people: List<AccessPerson>, numbers: List<String>, card: String?, shown: String?): String? {
        val wanted = TemporaryAuthorizationPolicy.normalizeName(shown)
        fun given(list: List<AccessPerson>) = numbers.firstNotNullOfOrNull { n -> list.firstOrNull { it.covers(n) } }
            ?: list.firstOrNull { wanted.isNotEmpty() && TemporaryAuthorizationPolicy.normalizeName(it.name) == wanted }
        return listOf(given(vips)?.name, given(people)?.name, card, shown).firstNotNullOfOrNull(::safeName)
    }

    fun people(a: TemporaryAuthorization): List<String> =
        (if (a.everyone) listOf(EVERYONE) else a.groups.map { safeName(it.name) ?: UNNAMED } + a.ownPeople.map { safeName(it.name) ?: UNNAMED }) +
            (if (a.discussions.all) listOf(ALL_GROUPS) else a.ownDiscussions.map { safeName(it.name) ?: UNNAMED })

    /** The short view: everything but the messages that concern no VIP and no access, or that a lively group keeps silent. */
    fun isEssential(e: LogEvent): Boolean =
        e.kind != EventKind.MESSAGE || e.alerted || e.vip ||
            (e.why != EventReason.GROUP_PACE && (e.access != null || e.why !in setOf(null, EventReason.NO_ACCESS)))

    /** Android may announce the same call again: what was already played stays. */
    fun sameCall(before: LogEvent?, now: LogEvent): LogEvent =
        if (before == null || !before.alerted || now.alerted) now.copy(at = before?.at ?: now.at)
        else now.copy(at = before.at, rings = before.rings, vibrates = before.vibrates, why = before.why, access = before.access)

    /** Why no access let a message through. */
    fun whyNoMessage(isVip: Boolean, active: List<TemporaryAuthorization>, app: MessageApp, matches: (List<TemporaryAuthorization>) -> Boolean) = when {
        matches(active.map { it.copy(exceptNight = false) }) -> EventReason.NIGHT
        matches(active.map { it.copy(exceptNight = false, apps = it.apps + app) }) -> EventReason.MESSAGES_OFF
        isVip -> EventReason.VIP_MESSAGE
        else -> EventReason.NO_ACCESS
    }

    /** Why no access let a call through. */
    fun whyNoCall(list: List<TemporaryAuthorization>, now: Long, covers: (TemporaryAuthorization) -> Boolean): EventReason {
        val covering = list.filter { TemporaryAuthorizationPolicy.isActive(it, now) && (it.everyone || covers(it)) }
        return when {
            covering.any { it.callMode != TemporaryCallMode.NONE } -> EventReason.NIGHT
            covering.isNotEmpty() -> EventReason.CALLS_OFF
            else -> EventReason.NO_ACCESS
        }
    }

    private fun event(kind: EventKind, a: TemporaryAuthorization, at: Long, id: String? = null) = LogEvent(
        at, kind, id, access = people(a),
        rings = a.callMode.rings || (a.apps.isNotEmpty() && a.messageAlert.rings),
        vibrates = a.callMode.vibrates || (a.apps.isNotEmpty() && a.messageAlert.vibrates),
        from = a.startMillis.takeIf { it > at }, until = a.endMillis)

    /** What the user did to the accesses, found by comparing the lists. An ended access leaving the list is nothing. */
    fun accessChanges(before: List<TemporaryAuthorization>, after: List<TemporaryAuthorization>, now: Long): List<LogEvent> {
        val old = before.associateBy { it.id }
        val kept = after.map { it.id }.toSet()
        return after.mapNotNull { a -> accessChange(old[a.id], a, now)?.let { event(it, a, now) } } +
            before.filter { it.id !in kept && TemporaryAccessRules.isCurrent(it, now) }.map { event(EventKind.ACCESS_DELETED, it, now) }
    }

    private fun accessChange(old: TemporaryAuthorization?, a: TemporaryAuthorization, now: Long): EventKind? {
        val current = TemporaryAccessRules.isCurrent(a, now)
        if (old == null) return EventKind.ACCESS_ADDED.takeIf { current }
        if (old == a) return null
        val wasCurrent = TemporaryAccessRules.isCurrent(old, now)
        val sameButEnd = old.copy(endMillis = a.endMillis, untilNight = a.untilNight, activatedMillis = a.activatedMillis) == a
        return when {
            wasCurrent && a.stoppedMillis != null -> EventKind.ACCESS_STOPPED
            !wasCurrent -> EventKind.ACCESS_RESTARTED.takeIf { current }
            sameButEnd && old.endMillis == a.endMillis -> EventKind.ACCESS_RESTARTED
            sameButEnd && old.endMillis != null && (a.endMillis == null || a.endMillis > old.endMillis) -> EventKind.ACCESS_EXTENDED
            else -> EventKind.ACCESS_CHANGED
        }
    }

    /** What happened by itself: planned accesses that started, accesses and pause that ended. Same id each time. */
    fun passed(list: List<TemporaryAuthorization>, pauseUntil: Long, now: Long): List<LogEvent> = buildList {
        list.filter { it.stoppedMillis == null }.forEach { a ->
            if (a.startMillis > a.activatedMillis && a.startMillis <= now)
                add(event(EventKind.ACCESS_STARTED, a, a.startMillis, "start:${a.id}:${a.startMillis}"))
            if (a.endMillis != null && a.endMillis <= now)
                add(event(EventKind.ACCESS_ENDED, a, a.endMillis, "end:${a.id}:${a.endMillis}"))
        }
        if (pauseUntil in 1..now) add(LogEvent(pauseUntil, EventKind.PAUSE_ENDED, "pause:$pauseUntil"))
    }

    fun vipChanges(before: List<VipContact>, after: List<VipContact>, now: Long): List<LogEvent> {
        fun missing(from: List<VipContact>, other: List<VipContact>, kind: EventKind) =
            from.filter { v -> other.none { it.has(v.number) } }.map { LogEvent(now, kind, who = safeName(it.name)) }
        return missing(after, before, EventKind.VIP_ADDED) + missing(before, after, EventKind.VIP_REMOVED)
    }

    /** From the lines of the file: the last version of each event, within the 60 days, oldest first. */
    fun merge(events: List<LogEvent>, now: Long): List<LogEvent> {
        val byId = LinkedHashMap<Any, LogEvent>()
        events.forEachIndexed { i, e -> byId[e.id ?: i] = e }
        return byId.values.filter { it.at >= now - KEEP_MS }.sortedBy { it.at }
    }
}

object EventLogCodec {
    fun encode(e: LogEvent): String = JSONObject().apply {
        put("at", e.at); put("kind", e.kind.name)
        e.id?.let { put("id", it) }; e.who?.let { put("who", it) }
        if (e.hidden) put("hidden", true); if (e.vip) put("vip", true)
        e.app?.let { put("app", it.storageId) }
        if (e.rings) put("rings", true); if (e.vibrates) put("vibrates", true)
        e.why?.let { put("why", it.name) }; e.access?.let { put("access", JSONArray(it)) }
        e.count?.let { put("count", it) }; e.volume?.let { put("volume", it) }
        e.from?.let { put("from", it) }; e.until?.let { put("until", it) }
        e.ending?.let { put("ending", it.name) }; if (e.silenced) put("silenced", true)
        e.group?.let { put("group", it) }
    }.toString()

    /** Null for a damaged line, or one written by a later version. */
    fun decode(line: String): LogEvent? = try {
        val o = JSONObject(line)
        fun long(key: String) = if (o.has(key)) o.getLong(key) else null
        fun int(key: String) = if (o.has(key)) o.getInt(key) else null
        LogEvent(
            o.getLong("at"), EventKind.valueOf(o.getString("kind")), o.optString("id").ifEmpty { null }, o.optString("who").ifEmpty { null },
            o.optBoolean("hidden"), o.optBoolean("vip"), MessageApp.fromStorageId(o.optString("app")),
            o.optBoolean("rings"), o.optBoolean("vibrates"),
            EventReason.entries.firstOrNull { it.name == o.optString("why") },
            o.optJSONArray("access")?.let { a -> (0 until a.length()).map { a.getString(it) } },
            int("count"), int("volume"), long("from"), long("until"),
            CallEnding.entries.firstOrNull { it.name == o.optString("ending") }, o.optBoolean("silenced"), o.optString("group").ifEmpty { null })
    } catch (_: Exception) {
        null
    }
}
