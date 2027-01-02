package com.lorenzomarci.sosring

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Night hours, in minutes of the day. Same start and end: no night. */
data class NightHours(val startMinute: Int, val endMinute: Int) {
    fun contains(timeMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val t = Instant.ofEpochMilli(timeMillis).atZone(zone).toLocalTime()
        val minute = t.hour * 60 + t.minute
        return if (startMinute <= endMinute) minute in startMinute until endMinute
        else minute >= startMinute || minute < endMinute
    }

    companion object { val DEFAULT = NightHours(23 * 60, 7 * 60) }
}

/** By how much an access is extended. A day is a calendar day: the end keeps its clock time. */
sealed interface AccessExtension {
    data class Minutes(val minutes: Int) : AccessExtension
    data class Days(val days: Int) : AccessExtension
}

/** How long an access started from a shortcut lasts. */
sealed interface ShortcutEnd {
    data class After(val minutes: Int) : ShortcutEnd
    object Never : ShortcutEnd
    /** When the night starts. */
    object Tonight : ShortcutEnd
    /** That many days later, at that time; 0: the next time the clock shows it. */
    data class Days(val days: Int, val minuteOfDay: Int, val exceptNight: Boolean) : ShortcutEnd
    /** The next such day; today if the time is still to come. */
    data class Weekday(val day: DayOfWeek, val minuteOfDay: Int, val exceptNight: Boolean) : ShortcutEnd
}

/** A permanent one-tap access: what it lets through, for whom and for how long. */
data class AccessShortcut(
    val id: String,
    val people: List<AccessPerson>,
    val everyone: Boolean = false,
    val apps: Set<MessageApp>,
    val messageAlert: TemporaryMessageAlert,
    val callMode: TemporaryCallMode,
    val escalation: EscalationSettings? = null,
    val end: ShortcutEnd,
    val discussions: DiscussionScope = DiscussionScope(),
    /** As in [TemporaryAuthorization]. */
    val groups: List<Group> = emptyList()
) {
    val ownPeople: List<AccessPerson> get() = Groups.ownPeople(people, groups)
    val ownDiscussions: List<Discussion> get() = Groups.ownDiscussions(discussions.chosen, groups)
}

enum class AccessState { RUNNING, PLANNED, ENDED, STOPPED }

/**
 * One line of the home screen. [number]: only for the running accesses in conflict, the smallest wins.
 * [group]: the accesses in conflict with one another, directly or through a third one.
 */
data class AccessLine(val access: TemporaryAuthorization, val state: AccessState, val number: Int? = null, val group: Int? = null)

/** Extending an access and starting one from a shortcut. The lists are returned, never stored here. */
object TemporaryAccessRules {
    const val DEFAULT_END_MINUTE = 23 * 60

    /** One day for an access that runs until a chosen day, else 30 minutes. */
    fun defaultExtension(a: TemporaryAuthorization): AccessExtension =
        if (a.untilDay) AccessExtension.Days(1) else AccessExtension.Minutes(30)

    /** Running or planned: neither stopped nor ended. */
    fun isCurrent(a: TemporaryAuthorization, now: Long): Boolean =
        a.stoppedMillis == null && (a.endMillis == null || now < a.endMillis)

    /**
     * Extending a running or planned access never changes the priority. An ended or stopped one starts
     * again now, like an activation; a day keeps the clock time of a chosen end.
     */
    fun extend(a: TemporaryAuthorization, by: AccessExtension, now: Long, zone: ZoneId = ZoneId.systemDefault()): TemporaryAuthorization {
        val current = isCurrent(a, now)
        val end = a.endMillis
        if (current && end == null) return a
        val from = Instant.ofEpochMilli(if (current) end!! else now).atZone(zone)
        val newEnd = when (by) {
            is AccessExtension.Minutes -> from.plusMinutes(by.minutes.toLong())
            is AccessExtension.Days -> from.plusDays(by.days.toLong()).let { day ->
                if (!current && a.untilDay && end != null) day.with(Instant.ofEpochMilli(end).atZone(zone).toLocalTime()) else day
            }
        }.toInstant().toEpochMilli()
        return if (current) a.copy(endMillis = newEnd, untilNight = false)
            else a.copy(startMillis = now, endMillis = newEnd, activatedMillis = now, stoppedMillis = null, untilNight = false)
    }

    /** The next [day] at [minuteOfDay] that is still to come. */
    fun nextOccurrence(day: DayOfWeek, minuteOfDay: Int, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return (0L..7L).map { today.plusDays(it) }.filter { it.dayOfWeek == day }
            .map { it.atTime(minuteOfDay / 60, minuteOfDay % 60).atZone(zone).toInstant().toEpochMilli() }
            .first { it > now }
    }

    fun daysBetween(from: Long, to: Long, zone: ZoneId = ZoneId.systemDefault()): Int = ChronoUnit.DAYS.between(
        Instant.ofEpochMilli(from).atZone(zone).toLocalDate(), Instant.ofEpochMilli(to).atZone(zone).toLocalDate()).toInt()

    /** [days] days after [now], at [minuteOfDay]; with 0 day, the next time that is still to come. */
    fun inDays(days: Int, minuteOfDay: Int, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        fun on(plus: Int) = today.plusDays(plus.toLong()).atTime(minuteOfDay / 60, minuteOfDay % 60).atZone(zone).toInstant().toEpochMilli()
        return on(days).takeIf { it > now } ?: on(1)
    }

    /** When the night next starts. */
    fun tonight(now: Long, night: NightHours, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate().let { today ->
            (0L..1L).map { today.plusDays(it).atTime(night.startMinute / 60, night.startMinute % 60).atZone(zone).toInstant().toEpochMilli() }
                .first { it > now }
        }

    /**
     * The night hours changed: the current "until tonight" accesses follow, on the same evening. One
     * whose new end is already past is over. A night that starts before noon belongs to the evening before.
     */
    fun followNight(
        list: List<TemporaryAuthorization>, night: NightHours, now: Long, zone: ZoneId = ZoneId.systemDefault()
    ): List<TemporaryAuthorization> = list.map { a ->
        if (!a.untilNight || a.endMillis == null || !isCurrent(a, now)) return@map a
        val old = Instant.ofEpochMilli(a.endMillis).atZone(zone)
        val evening = if (old.hour < 12) old.toLocalDate().minusDays(1) else old.toLocalDate()
        val day = if (night.startMinute < 12 * 60) evening.plusDays(1) else evening
        a.copy(endMillis = day.atTime(night.startMinute / 60, night.startMinute % 60).atZone(zone).toInstant().toEpochMilli())
    }

    /**
     * One tap on a shortcut: starts its access, first in priority; if it is already running, stops it.
     * A second tap within [DOUBLE_TAP_MS] is the same one: the list is returned as it was.
     */
    fun tap(
        list: List<TemporaryAuthorization>, shortcut: AccessShortcut, now: Long, newId: String, night: NightHours,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<TemporaryAuthorization> {
        fun justNow(at: Long?) = at != null && now - at in 0 until DOUBLE_TAP_MS
        val own = list.filter { it.shortcutId == shortcut.id }
        if (own.any { justNow(it.activatedMillis) || justNow(it.stoppedMillis) }) return list
        val running = own.filter { TemporaryAuthorizationPolicy.isActive(it, now) }.map { it.id }
        if (running.isNotEmpty()) return list.map { if (it.id in running) stop(it, now) else it }
        val end = shortcut.end
        val access = TemporaryAuthorization(
            id = newId,
            people = shortcut.people,
            everyone = shortcut.everyone,
            apps = shortcut.apps,
            startMillis = now,
            endMillis = when (end) {
                is ShortcutEnd.After -> now + end.minutes * 60_000L
                is ShortcutEnd.Days -> inDays(end.days, end.minuteOfDay, now, zone)
                is ShortcutEnd.Weekday -> nextOccurrence(end.day, end.minuteOfDay, now, zone)
                ShortcutEnd.Tonight -> tonight(now, night, zone)
                ShortcutEnd.Never -> null
            },
            messageAlert = shortcut.messageAlert,
            callMode = shortcut.callMode,
            escalation = shortcut.escalation,
            activatedMillis = now,
            untilDay = end is ShortcutEnd.Days || end is ShortcutEnd.Weekday,
            exceptNight = (end is ShortcutEnd.Days && end.exceptNight) || (end is ShortcutEnd.Weekday && end.exceptNight),
            untilNight = end == ShortcutEnd.Tonight,
            shortcutId = shortcut.id,
            discussions = shortcut.discussions,
            groups = shortcut.groups
        )
        // The ended access of this shortcut would only repeat it in the list.
        return list.filterNot { it.shortcutId == shortcut.id && !isCurrent(it, now) } + access
    }

    fun stop(a: TemporaryAuthorization, now: Long): TemporaryAuthorization =
        if (isCurrent(a, now)) a.copy(stoppedMillis = now) else a

    /** Until when an ended or stopped access stays in the list: half the duration it had, 24 h if it had no end. */
    fun visibleUntil(a: TemporaryAuthorization): Long? {
        val over = a.stoppedMillis ?: a.endMillis ?: return null
        return over + (a.endMillis?.let { ((it - a.startMillis) / 2).coerceAtLeast(0) } ?: DAY)
    }

    /** Without the ended accesses whose time in the list is over, nor those a later look-alike replaces. */
    fun prune(list: List<TemporaryAuthorization>, now: Long): List<TemporaryAuthorization> {
        val visible = list.filter { a -> isCurrent(a, now) || visibleUntil(a).let { it != null && now < it } }
        // By start, then by place in the list: of two look-alikes, exactly one stays.
        val latestFirst = visible.filterNot { isCurrent(it, now) }.asReversed().sortedByDescending { it.startMillis }
        val kept = mutableListOf<TemporaryAuthorization>()
        latestFirst.forEach { a -> if (kept.none { alike(it, a) }) kept += a }
        return visible.filter { isCurrent(it, now) || it in kept }
    }

    /** Started a few minutes apart, for the same people, with the same settings and the same duration or end. */
    private fun alike(a: TemporaryAuthorization, b: TemporaryAuthorization): Boolean {
        fun minutes(millis: Long) = Math.round(millis / 60_000.0)
        fun duration(x: TemporaryAuthorization) = x.endMillis?.let { minutes(it - x.startMillis) }
        return abs(a.startMillis - b.startMillis) <= ALIKE_MS &&
            (duration(a) == duration(b) || a.endMillis?.let(::minutes) == b.endMillis?.let(::minutes)) &&
            a.apps == b.apps && a.messageAlert == b.messageAlert && a.callMode == b.callMode &&
            a.escalation == b.escalation && a.exceptNight == b.exceptNight && a.everyone == b.everyone &&
            a.discussions == b.discussions && samePeople(a.people, b.people)
    }

    fun samePeople(a: List<AccessPerson>, b: List<AccessPerson>): Boolean =
        a.size == b.size && a.all { p -> b.any { samePerson(p, it) } } && b.all { p -> a.any { samePerson(p, it) } }

    /** Both apply to someone, for calls or for messages, and would treat them differently. */
    fun inConflict(a: TemporaryAuthorization, b: TemporaryAuthorization): Boolean {
        val calls = a.callMode != TemporaryCallMode.NONE && b.callMode != TemporaryCallMode.NONE && a.callMode != b.callMode
        val messages = a.apps.any { it in b.apps } && (a.messageAlert != b.messageAlert || a.escalation != b.escalation)
        // "Everyone" is not for the groups.
        val people = (a.everyone && (b.everyone || b.people.isNotEmpty())) || (b.everyone && a.people.isNotEmpty()) ||
            a.people.any { p -> b.people.any { samePerson(p, it) } }
        return (calls || messages) && (people || a.discussions.sharesGroup(b.discussions))
    }

    private fun samePerson(a: AccessPerson, b: AccessPerson): Boolean =
        a.numbers.any { b.covers(it) } ||
            TemporaryAuthorizationPolicy.normalizeName(a.name).let { it.isNotEmpty() && it == TemporaryAuthorizationPolicy.normalizeName(b.name) }

    /** The accesses linked by conflicts, each group and the groups themselves by priority. Those without conflict are alone. */
    private fun conflictGroups(byPriority: List<TemporaryAuthorization>): List<List<TemporaryAuthorization>> {
        val left = byPriority.toMutableList()
        return buildList {
            while (left.isNotEmpty()) {
                val group = mutableListOf(left.removeAt(0))
                while (true) {
                    val linked = left.filter { a -> group.any { inConflict(a, it) } }.ifEmpty { break }
                    group += linked
                    left -= linked.toSet()
                }
                add(byPriority.filter { it in group })
            }
        }
    }

    /**
     * Running accesses: those in conflict first, group by group, with one numbering; then the others.
     * Then the planned ones, soonest first; then the ended ones, latest first.
     */
    fun display(list: List<TemporaryAuthorization>, now: Long): List<AccessLine> {
        val (current, over) = prune(list, now).partition { isCurrent(it, now) }
        val (running, planned) = current.partition { it.startMillis <= now }
        val (conflicts, alone) = conflictGroups(TemporaryAuthorizationPolicy.byPriority(running)).partition { it.size > 1 }
        return conflicts.flatMapIndexed { group, list -> list.map { it to group } }
            .mapIndexed { i, (a, group) -> AccessLine(a, AccessState.RUNNING, i + 1, group) } +
            alone.flatten().map { AccessLine(it, AccessState.RUNNING) } +
            planned.sortedBy { it.startMillis }.map { AccessLine(it, AccessState.PLANNED) } +
            over.sortedByDescending { it.stoppedMillis ?: it.endMillis }
                .map { AccessLine(it, if (it.stoppedMillis != null) AccessState.STOPPED else AccessState.ENDED) }
    }

    private const val DAY = 24 * 60 * 60_000L
    private const val DOUBLE_TAP_MS = 1_000L
    private const val ALIKE_MS = 5 * 60_000L
}
