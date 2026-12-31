package com.lorenzomarci.sosring

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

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
    /** Always the next such day: the shortcut stays usable every week. */
    data class OnDay(val day: DayOfWeek, val minuteOfDay: Int, val exceptNight: Boolean) : ShortcutEnd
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
    val end: ShortcutEnd
)

/** Extending an access and starting one from a shortcut. The lists are returned, never stored here. */
object TemporaryAccessRules {
    const val DEFAULT_END_MINUTE = 23 * 60

    /** One day for an access that runs until a chosen day, else 30 minutes. */
    fun defaultExtension(a: TemporaryAuthorization): AccessExtension =
        if (a.untilDay) AccessExtension.Days(1) else AccessExtension.Minutes(30)

    /** Extending never changes the priority. Endless, ended or revoked accesses stay as they are. */
    fun extend(a: TemporaryAuthorization, by: AccessExtension, now: Long, zone: ZoneId = ZoneId.systemDefault()): TemporaryAuthorization {
        val end = a.endMillis ?: return a
        if (!TemporaryAuthorizationForm.isCurrent(a, now)) return a
        return a.copy(endMillis = when (by) {
            is AccessExtension.Minutes -> end + by.minutes * 60_000L
            is AccessExtension.Days -> Instant.ofEpochMilli(end).atZone(zone).plusDays(by.days.toLong()).toInstant().toEpochMilli()
        })
    }

    /** The next [day] at [minuteOfDay] that is still to come. */
    fun nextOccurrence(day: DayOfWeek, minuteOfDay: Int, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return (0L..7L).map { today.plusDays(it) }.filter { it.dayOfWeek == day }
            .map { it.atTime(minuteOfDay / 60, minuteOfDay % 60).atZone(zone).toInstant().toEpochMilli() }
            .first { it > now }
    }

    /**
     * One tap on a shortcut. Its access takes the first place with the shortcut's settings; if it is
     * already running it is extended (by the same duration, or one day), otherwise it starts now.
     */
    fun tap(
        list: List<TemporaryAuthorization>, shortcut: AccessShortcut, now: Long, newId: String,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<TemporaryAuthorization> {
        val running = list.filter { it.shortcutId == shortcut.id && TemporaryAuthorizationPolicy.isActive(it, now) }
            .maxByOrNull { it.rank }
        val end = shortcut.end
        val endMillis = if (running != null) when (end) {
            is ShortcutEnd.After -> extend(running, AccessExtension.Minutes(end.minutes), now, zone).endMillis
            is ShortcutEnd.OnDay -> extend(running, AccessExtension.Days(1), now, zone).endMillis
            ShortcutEnd.Never -> null
        } else when (end) {
            is ShortcutEnd.After -> now + end.minutes * 60_000L
            is ShortcutEnd.OnDay -> nextOccurrence(end.day, end.minuteOfDay, now, zone)
            ShortcutEnd.Never -> null
        }
        val access = TemporaryAuthorization(
            id = running?.id ?: newId,
            people = shortcut.people,
            everyone = shortcut.everyone,
            apps = shortcut.apps,
            startMillis = running?.startMillis ?: now,
            endMillis = endMillis,
            messageAlert = shortcut.messageAlert,
            callMode = shortcut.callMode,
            escalation = shortcut.escalation,
            activatedMillis = now,
            untilDay = end is ShortcutEnd.OnDay,
            exceptNight = end is ShortcutEnd.OnDay && end.exceptNight,
            shortcutId = shortcut.id
        )
        return list.filterNot { it.id == access.id } + access
    }
}
