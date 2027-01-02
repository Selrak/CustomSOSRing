package com.lorenzomarci.sosring

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.ZoneId

/** How a contact's calls are treated during its window (lot 4). */
enum class TemporaryCallMode(val rings: Boolean, val vibrates: Boolean) {
    NONE(false, false), RING_AND_VIBRATE(true, true), VIBRATE_ONLY(false, true), RING_ONLY(true, false);
    companion object { fun parse(v: String?) = entries.firstOrNull { it.name == v } ?: NONE }
}

/** How a contact's messages alert during its window: moderate, never the emergency maximum. */
enum class TemporaryMessageAlert(val rings: Boolean, val vibrates: Boolean) {
    VIBRATE_ONLY(false, true), SOUND_AND_VIBRATE(true, true), SOUND_ONLY(true, false);
    companion object { fun parse(v: String?) = entries.firstOrNull { it.name == v } ?: SOUND_AND_VIBRATE }
}

/** What the escalating reminder does once it reaches 100 %. */
enum class AfterMaximum { CONTINUE, STOP;
    companion object { fun parse(v: String?) = entries.firstOrNull { it.name == v } }
}

/**
 * Escalating reminder until the message is read: a first normal alert, then louder ones every
 * [frequencyMinutes] until 100 % after [durationToMaxMinutes]. [afterMaximum] null means the
 * default: continue for a contact who is also a VIP, stop otherwise.
 */
data class EscalationSettings(
    val durationToMaxMinutes: Int,
    val frequencyMinutes: Int,
    val afterMaximum: AfterMaximum? = null
)

/** Someone an access lets through. [name] is the name shown by WhatsApp, used to recognise its conversation. */
data class AccessPerson(val name: String, val numbers: List<String>) {
    fun covers(number: String?): Boolean = !number.isNullOrBlank() && numbers.any { PhoneUtils.matches(number, it) }
}

/**
 * A temporary authorization: one or several [people] (not only VIPs), or [everyone], whose messages
 * and optionally calls get a moderate alert during a window. [endMillis] null means no end.
 */
data class TemporaryAuthorization(
    val id: String,
    val people: List<AccessPerson>,
    val apps: Set<MessageApp>,
    val startMillis: Long,
    val endMillis: Long?,
    val messageAlert: TemporaryMessageAlert = TemporaryMessageAlert.SOUND_AND_VIBRATE,
    val callMode: TemporaryCallMode = TemporaryCallMode.NONE,
    val escalation: EscalationSettings? = null,
    /** When it was stopped by hand, if it was. */
    val stoppedMillis: Long? = null,
    /** Any contact or number, known or not, hidden numbers included. */
    val everyone: Boolean = false,
    /** When it was last activated: the latest one applies first. */
    val activatedMillis: Long = startMillis,
    /** Ends on a chosen day: extended by days rather than minutes. */
    val untilDay: Boolean = false,
    /** Silent during the night hours of the general settings. */
    val exceptNight: Boolean = false,
    /** "Until tonight": ends when the night starts, and follows that setting until extended by hand. */
    val untilNight: Boolean = false,
    /** The shortcut that started it, if any. */
    val shortcutId: String? = null,
    /** The group conversations it lets through. */
    val discussions: DiscussionScope = DiscussionScope(),
    /** The groups some of [people] and [discussions] come from. */
    val groups: List<Group> = emptyList()
) {
    /** Chosen apart from the groups. */
    val ownPeople: List<AccessPerson> get() = Groups.ownPeople(people, groups)
    val ownDiscussions: List<Discussion> get() = Groups.ownDiscussions(discussions.chosen, groups)

    /** One person, possibly with several numbers. */
    constructor(
        id: String, name: String, numbers: List<String>, apps: Set<MessageApp>, startMillis: Long, endMillis: Long?,
        messageAlert: TemporaryMessageAlert = TemporaryMessageAlert.SOUND_AND_VIBRATE,
        callMode: TemporaryCallMode = TemporaryCallMode.NONE, escalation: EscalationSettings? = null, stoppedMillis: Long? = null
    ) : this(id, listOf(AccessPerson(name, numbers)), apps, startMillis, endMillis, messageAlert, callMode, escalation, stoppedMillis)

    val name: String get() = people.map { it.name }.filter { it.isNotBlank() }.joinToString(", ")
    val numbers: List<String> get() = people.flatMap { it.numbers }

    /** An access planned for later counts as activated when it starts. */
    val rank: Long get() = maxOf(activatedMillis, startMillis)

    fun covers(number: String?): Boolean = people.any { it.covers(number) }
}

object TemporaryAuthorizationPolicy {

    fun isActive(a: TemporaryAuthorization, now: Long): Boolean =
        a.stoppedMillis == null && now >= a.startMillis && (a.endMillis == null || now < a.endMillis)

    /** Active and not in its night break. */
    fun isAvailable(a: TemporaryAuthorization, now: Long, night: NightHours, zone: ZoneId = ZoneId.systemDefault()): Boolean =
        isActive(a, now) && !(a.exceptNight && night.contains(now, zone))

    /** The order in which accesses apply: the last activated first; on a tie, the last of the list. */
    fun byPriority(list: List<TemporaryAuthorization>): List<TemporaryAuthorization> =
        list.asReversed().sortedByDescending { it.rank }

    /** Ids of the accesses that no longer let through the same people. */
    fun withOtherPeople(before: List<TemporaryAuthorization>, after: List<TemporaryAuthorization>): Set<String> =
        after.filter { a -> before.any { it.id == a.id && it.people != a.people } }.map { it.id }.toSet()

    /** Case, accents, spacing and invisible marks do not matter when comparing display names. */
    fun normalizeName(name: String?): String {
        if (name.isNullOrBlank()) return ""
        val noMarks = Normalizer.normalize(name, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        return noMarks.replace(Regex("[\\p{Cf}\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069]"), "")
            .lowercase().replace(Regex("\\s+"), " ").trim()
    }

    sealed interface Match {
        /** [person] null: let through by an "everyone" access, or by a remembered conversation. */
        data class Found(val authorization: TemporaryAuthorization, val person: AccessPerson? = null) : Match
        object None : Match
    }

    /**
     * The access that applies to a message: the last activated one among those that let it through
     * now. An access that excludes this app, is in its night break or has not started is skipped.
     *
     * The sender is recognised by number (SMS), else by displayed name (WhatsApp shows names, its
     * conversation id is an anonymous "@lid"). [boundId], the access this conversation was last
     * recognised by, only helps when there is no number: it never outranks a later access.
     * [nameNumbers]: the numbers the phone book gives for that name, or shown in its place. They let
     * someone through too, when the access holds another name; they never exclude the same name.
     *
     * [messageMillis] is when the message was sent: one that came during the night break stays silent
     * even if the app posts its notification again in the morning.
     */
    fun matchMessage(
        authorizations: List<TemporaryAuthorization>,
        now: Long,
        app: MessageApp,
        senderName: String?,
        senderNumber: String?,
        boundId: String?,
        night: NightHours = NightHours.DEFAULT,
        messageMillis: Long = now,
        zone: ZoneId = ZoneId.systemDefault(),
        nameNumbers: Set<String> = emptySet()
    ): Match {
        val usable = byPriority(authorizations).filter {
            app in it.apps && isAvailable(it, now, night, zone) && !(it.exceptNight && night.contains(messageMillis, zone))
        }
        // A known number decides; the name is only used when no access has that number.
        val numberKnown = usable.any { it.covers(senderNumber) }
        val wanted = normalizeName(senderName)
        for (a in usable) {
            val person = if (numberKnown) a.people.firstOrNull { it.covers(senderNumber) }
                else a.people.firstOrNull { wanted.isNotEmpty() && normalizeName(it.name) == wanted }
                    ?: a.people.firstOrNull { p -> nameNumbers.any(p::covers) }
            if (person != null) return Match.Found(a, person)
            if (a.everyone || (senderNumber.isNullOrBlank() && a.id == boundId)) return Match.Found(a)
        }
        return Match.None
    }

    /** How a call from [incoming] (null or blank: hidden number) alerts, from the first access that lets it through. */
    fun callMode(
        authorizations: List<TemporaryAuthorization>, now: Long, incoming: String?,
        night: NightHours = NightHours.DEFAULT, zone: ZoneId = ZoneId.systemDefault()
    ): TemporaryCallMode = callMode(authorizations, now, night, zone) { it.covers(incoming) }

    fun callMode(
        authorizations: List<TemporaryAuthorization>, now: Long, night: NightHours,
        zone: ZoneId = ZoneId.systemDefault(), covers: (TemporaryAuthorization) -> Boolean
    ): TemporaryCallMode = callAccess(authorizations, now, night, zone, covers)?.callMode ?: TemporaryCallMode.NONE

    /** The access that applies to a call: the first that lets it through. */
    fun callAccess(
        authorizations: List<TemporaryAuthorization>, now: Long, night: NightHours,
        zone: ZoneId = ZoneId.systemDefault(), covers: (TemporaryAuthorization) -> Boolean
    ): TemporaryAuthorization? = byPriority(authorizations).firstOrNull {
        it.callMode != TemporaryCallMode.NONE && isAvailable(it, now, night, zone) && (it.everyone || covers(it))
    }

    fun afterMaximum(settings: EscalationSettings, contactIsVip: Boolean): AfterMaximum =
        settings.afterMaximum ?: if (contactIsVip) AfterMaximum.CONTINUE else AfterMaximum.STOP
}

/** One step of the escalating reminder: when (after the message) and how loud. */
data class EscalationStep(val afterMinutes: Int, val volumePercent: Int)

object EscalationPlan {
    const val FIRST_VOLUME_PERCENT = 40

    /** Number of alerts until 100 %: the first one plus one every frequency within the duration. */
    fun alertCount(s: EscalationSettings): Int =
        if (s.frequencyMinutes <= 0 || s.durationToMaxMinutes <= 0) 1 else s.durationToMaxMinutes / s.frequencyMinutes + 1

    /** Steps from the first normal alert to 100 %, volumes rising linearly. */
    fun steps(s: EscalationSettings): List<EscalationStep> {
        val n = alertCount(s)
        if (n == 1) return listOf(EscalationStep(0, 100))
        return (0 until n).map { i ->
            EscalationStep(i * s.frequencyMinutes, FIRST_VOLUME_PERCENT + (100 - FIRST_VOLUME_PERCENT) * i / (n - 1))
        }
    }

    /** Volume of the alert due at [elapsedMinutes] after the message, or null when the reminder is over. */
    fun volumeAt(s: EscalationSettings, contactIsVip: Boolean, elapsedMinutes: Int): Int? {
        val steps = steps(s)
        steps.lastOrNull { it.afterMinutes <= elapsedMinutes && elapsedMinutes <= steps.last().afterMinutes }
            ?.let { return it.volumePercent }
        if (TemporaryAuthorizationPolicy.afterMaximum(s, contactIsVip) == AfterMaximum.CONTINUE) return 100
        // A last step delivered late (Doze, inexact alarm) still plays, but not a later one.
        return if (elapsedMinutes < steps.last().afterMinutes + s.frequencyMinutes.coerceAtLeast(1)) 100 else null
    }

    /**
     * True while a more recent access applies to the sender ("Sam rings", then "Sam vibrates for
     * 30 min" for a meeting): the reminder stays silent, and resumes if the first access does.
     */
    fun isOverruled(p: PendingEscalation, list: List<TemporaryAuthorization>, now: Long, night: NightHours,
                    zone: ZoneId = ZoneId.systemDefault(), nameNumbers: Set<String> = emptySet()): Boolean {
        if (p.discussion != null) return DiscussionPolicy.matchMessage(list, now, p.discussion, p.senderName, nameNumbers, night, zone = zone)
            .let { it != null && it.access.id != p.authorizationId }
        val match = TemporaryAuthorizationPolicy.matchMessage(
            list, now, p.app ?: return false, p.senderName, p.senderNumber, p.authorizationId, night, zone = zone, nameNumbers = nameNumbers)
        return match is TemporaryAuthorizationPolicy.Match.Found && match.authorization.id != p.authorizationId
    }

    /** The next step after [elapsedMinutes], or the repeat at 100 % when continuing, or null to stop. */
    fun next(s: EscalationSettings, contactIsVip: Boolean, elapsedMinutes: Int): EscalationStep? {
        steps(s).firstOrNull { it.afterMinutes > elapsedMinutes }?.let { return it }
        if (TemporaryAuthorizationPolicy.afterMaximum(s, contactIsVip) == AfterMaximum.STOP) return null
        val last = steps(s).last().afterMinutes
        val freq = s.frequencyMinutes.coerceAtLeast(1)
        val periods = (elapsedMinutes - last) / freq + 1
        return EscalationStep(last + periods * freq, 100)
    }
}

object TemporaryAuthorizationCodec {
    fun encode(list: List<TemporaryAuthorization>): String = JSONArray().apply {
        list.forEach { a ->
            put(JSONObject().apply {
                put("id", a.id); put("people", people(a.ownPeople)); groups(this, a.groups); put("everyone", a.everyone)
                put("apps", apps(a.apps))
                put("start", a.startMillis); a.endMillis?.let { put("end", it) }
                put("message", a.messageAlert.name); put("calls", a.callMode.name); a.stoppedMillis?.let { put("stopped", it) }
                a.escalation?.let { put("escalation", escalation(it)) }
                put("activated", a.activatedMillis); put("untilDay", a.untilDay); put("exceptNight", a.exceptNight); put("untilNight", a.untilNight)
                a.shortcutId?.let { put("shortcut", it) }
                DiscussionCodec.put(this, a.discussions.copy(chosen = a.ownDiscussions))
            })
        }
    }.toString()

    /** [groups]: the saved ones, whose members are added to the accesses that use them. */
    fun decode(json: String?, groups: List<Group> = emptyList()): List<TemporaryAuthorization> = objects(json) { o, id ->
        val members = members(o, groups)
        TemporaryAuthorization(
            id = id,
            people = members.people,
            apps = apps(o),
            startMillis = o.optLong("start"),
            endMillis = if (o.has("end")) o.optLong("end") else null,
            messageAlert = TemporaryMessageAlert.parse(o.optString("message")),
            callMode = TemporaryCallMode.parse(o.optString("calls")),
            escalation = escalation(o),
            // Before 31/12/2026 only the fact was saved, not the time.
            stoppedMillis = if (o.has("stopped")) o.optLong("stopped") else o.optLong("start").takeIf { o.optBoolean("revoked", false) },
            everyone = o.optBoolean("everyone", false),
            activatedMillis = if (o.has("activated")) o.optLong("activated") else o.optLong("start"),
            untilDay = o.optBoolean("untilDay", false),
            exceptNight = o.optBoolean("exceptNight", false),
            untilNight = o.optBoolean("untilNight", false),
            shortcutId = o.optString("shortcut").ifBlank { null },
            discussions = members.discussions,
            groups = members.groups
        )
    }

    fun encodeShortcuts(list: List<AccessShortcut>): String = JSONArray().apply {
        list.forEach { s ->
            put(JSONObject().apply {
                put("id", s.id); put("people", people(s.ownPeople)); groups(this, s.groups); put("everyone", s.everyone); put("apps", apps(s.apps))
                put("message", s.messageAlert.name); put("calls", s.callMode.name)
                s.escalation?.let { put("escalation", escalation(it)) }
                DiscussionCodec.put(this, s.discussions.copy(chosen = s.ownDiscussions))
                when (val e = s.end) {
                    is ShortcutEnd.After -> put("minutes", e.minutes)
                    is ShortcutEnd.Days -> { put("days", e.days); put("at", e.minuteOfDay); put("exceptNight", e.exceptNight) }
                    is ShortcutEnd.Weekday -> { put("weekday", e.day.value); put("at", e.minuteOfDay); put("exceptNight", e.exceptNight) }
                    ShortcutEnd.Tonight -> put("tonight", true)
                    ShortcutEnd.Never -> Unit
                }
            })
        }
    }.toString()

    fun decodeShortcuts(
        json: String?, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault(), groups: List<Group> = emptyList()
    ): List<AccessShortcut> = objects(json) { o, id ->
        val members = members(o, groups)
        AccessShortcut(
            id = id,
            people = members.people,
            everyone = o.optBoolean("everyone", false),
            apps = apps(o),
            messageAlert = TemporaryMessageAlert.parse(o.optString("message")),
            callMode = TemporaryCallMode.parse(o.optString("calls")),
            escalation = escalation(o),
            end = when {
                o.has("minutes") -> ShortcutEnd.After(o.getInt("minutes"))
                o.has("days") -> ShortcutEnd.Days(o.getInt("days"), o.getInt("at"), o.optBoolean("exceptNight", false))
                o.has("weekday") -> ShortcutEnd.Weekday(DayOfWeek.of(o.getInt("weekday")), o.getInt("at"), o.optBoolean("exceptNight", false))
                // Until 31/12/2026 a shortcut aimed at a day of the week.
                o.has("day") -> ShortcutEnd.Days(TemporaryAccessRules.daysBetween(now,
                    TemporaryAccessRules.nextOccurrence(DayOfWeek.of(o.getInt("day")), o.getInt("at"), now, zone), zone),
                    o.getInt("at"), o.optBoolean("exceptNight", false))
                o.optBoolean("tonight", false) -> ShortcutEnd.Tonight
                else -> ShortcutEnd.Never
            },
            discussions = members.discussions,
            groups = members.groups
        )
    }

    private fun groups(o: JSONObject, groups: List<Group>) { if (groups.isNotEmpty()) o.put("groups", JSONArray(groups.map { it.id })) }

    private fun members(o: JSONObject, groups: List<Group>): Groups.Members {
        val ids = o.optJSONArray("groups")?.let { a -> (0 until a.length()).map(a::optString) }.orEmpty()
        return Groups.expand(people(o), DiscussionCodec.read(o), ids.mapNotNull { id -> groups.firstOrNull { it.id == id } })
    }

    private fun <T : Any> objects(json: String?, read: (JSONObject, String) -> T): List<T> = try {
        val arr = JSONArray(json ?: "[]")
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            o.optString("id").takeIf { it.isNotBlank() }?.let { read(o, it) }
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun people(list: List<AccessPerson>) = JSONArray().apply {
        list.forEach { put(JSONObject().put("name", it.name).put("numbers", JSONArray(it.numbers))) }
    }

    /** Before 31/12/2026 an access had one person, in "name" and "numbers" (or "number" before 20/12/2026). */
    private fun people(o: JSONObject): List<AccessPerson> =
        o.optJSONArray("people")?.let(::people)
            ?: listOf(AccessPerson(o.optString("name"), numbers(o)))

    fun people(list: JSONArray): List<AccessPerson> =
        (0 until list.length()).mapNotNull { list.optJSONObject(it) }.map { AccessPerson(it.optString("name"), numbers(it)) }

    private fun numbers(o: JSONObject): List<String> =
        o.optJSONArray("numbers")?.let { n -> (0 until n.length()).map { n.optString(it) } }?.filter { it.isNotBlank() }
            ?: listOfNotNull(o.optString("number").takeIf { it.isNotBlank() })

    private fun apps(apps: Set<MessageApp>) = JSONArray(apps.map { it.storageId })
    private fun apps(o: JSONObject): Set<MessageApp> = o.optJSONArray("apps")
        ?.let { a -> (0 until a.length()).mapNotNull { MessageApp.fromStorageId(a.optString(it)) } }.orEmpty().toSet()

    private fun escalation(e: EscalationSettings) = JSONObject().put("duration", e.durationToMaxMinutes)
        .put("frequency", e.frequencyMinutes).apply { e.afterMaximum?.let { put("after", it.name) } }
    private fun escalation(o: JSONObject): EscalationSettings? = o.optJSONObject("escalation")?.let { e ->
        EscalationSettings(e.optInt("duration"), e.optInt("frequency"), AfterMaximum.parse(e.optString("after")))
    }
}
