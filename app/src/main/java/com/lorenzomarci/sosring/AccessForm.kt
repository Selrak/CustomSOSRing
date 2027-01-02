package com.lorenzomarci.sosring

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

/** The end chosen in the panel. */
sealed interface DraftEnd {
    data class After(val minutes: Int) : DraftEnd
    object Never : DraftEnd
    object Tonight : DraftEnd
    data class Until(val endMillis: Long, val exceptNight: Boolean) : DraftEnd
    /** For a shortcut, which has no date. */
    data class Days(val days: Int, val minuteOfDay: Int, val exceptNight: Boolean) : DraftEnd
    data class Weekday(val day: DayOfWeek, val minuteOfDay: Int, val exceptNight: Boolean) : DraftEnd
}

/** What the panel holds, for an access or a shortcut. */
data class AccessDraft(
    val people: List<AccessPerson> = emptyList(),
    val everyone: Boolean = false,
    /** Null: the end of the current access is not changed. */
    val end: DraftEnd? = DraftEnd.After(60),
    /** Null: now. */
    val startMillis: Long? = null,
    /** One of the two at least. */
    val vibrates: Boolean = true,
    val rings: Boolean = false,
    val calls: Boolean = true,
    val messages: Boolean = true,
    val reminder: Boolean = false,
    val reminderDuration: Int? = 30,
    val reminderFrequency: Int? = 5,
    val afterMaximum: AfterMaximum? = null,
    /** Null: not touched. Blank: these people no longer have a name together. */
    val groupName: String? = null,
    val discussions: DiscussionScope = DiscussionScope()
)

enum class DraftError { NOBODY, NOTHING_ALLOWED, NUMBER_FOR_CALLS, REMINDER, DATES }

object AccessForm {
    val DURATIONS = listOf(30, 60, 120, 240)
    private val ALL_APPS = MessageApp.entries.toSet()

    /** An access being edited keeps its id, and its priority while it is current. */
    fun build(
        d: AccessDraft, now: Long, night: NightHours, newId: String, existing: TemporaryAuthorization? = null,
        zone: ZoneId = ZoneId.systemDefault()
    ): TemporaryAuthorization {
        val current = existing?.takeIf { TemporaryAccessRules.isCurrent(it, now) }
        val start = d.startMillis?.takeIf { it > now } ?: current?.startMillis?.takeIf { it <= now } ?: now
        val from = maxOf(start, now)
        val end = d.end ?: if (current == null) DraftEnd.After(60) else null
        return TemporaryAuthorization(
            id = existing?.id ?: newId,
            people = if (d.everyone) emptyList() else d.people,
            everyone = d.everyone,
            apps = if (d.messages) existing?.apps?.ifEmpty { null } ?: ALL_APPS else emptySet(),
            startMillis = start,
            endMillis = when (end) {
                is DraftEnd.After -> from + end.minutes * 60_000L
                is DraftEnd.Until -> end.endMillis
                is DraftEnd.Days -> TemporaryAccessRules.inDays(end.days, end.minuteOfDay, from, zone)
                is DraftEnd.Weekday -> TemporaryAccessRules.nextOccurrence(end.day, end.minuteOfDay, from, zone)
                DraftEnd.Tonight -> TemporaryAccessRules.tonight(from, night, zone)
                DraftEnd.Never -> null
                null -> current?.endMillis
            },
            messageAlert = when {
                !d.rings -> TemporaryMessageAlert.VIBRATE_ONLY
                d.vibrates -> TemporaryMessageAlert.SOUND_AND_VIBRATE
                else -> TemporaryMessageAlert.SOUND_ONLY
            },
            callMode = when {
                !d.calls -> TemporaryCallMode.NONE
                !d.rings -> TemporaryCallMode.VIBRATE_ONLY
                d.vibrates -> TemporaryCallMode.RING_AND_VIBRATE
                else -> TemporaryCallMode.RING_ONLY
            },
            escalation = if (d.reminder && d.messages)
                EscalationSettings(d.reminderDuration ?: 0, d.reminderFrequency ?: 0, d.afterMaximum) else null,
            activatedMillis = current?.activatedMillis ?: now,
            untilDay = if (end == null) current?.untilDay == true else end is DraftEnd.Until || end is DraftEnd.Days || end is DraftEnd.Weekday,
            exceptNight = if (end == null) current?.exceptNight == true else (end is DraftEnd.Until && end.exceptNight) || (end is DraftEnd.Days && end.exceptNight) ||
                (end is DraftEnd.Weekday && end.exceptNight),
            untilNight = if (end == null) current?.untilNight == true else end == DraftEnd.Tonight,
            shortcutId = existing?.shortcutId,
            // Someone's messages in the groups: pointless with all of them, or with nobody.
            discussions = d.discussions.let { it.copy(people = it.people && !it.all && !d.everyone && d.people.isNotEmpty()) }
        )
    }

    fun validate(d: AccessDraft, built: TemporaryAuthorization, now: Long): DraftError? = when {
        !d.everyone && d.people.isEmpty() && !d.discussions.hasGroups -> DraftError.NOBODY
        !d.calls && !d.messages -> DraftError.NOTHING_ALLOWED
        // WhatsApp shows names: without a number only its messages can be recognised.
        !d.messages && !d.everyone && d.people.any { it.numbers.isEmpty() } -> DraftError.NUMBER_FOR_CALLS
        d.reminder && d.messages && alertCount(d.reminderDuration, d.reminderFrequency) == null -> DraftError.REMINDER
        built.endMillis != null && built.endMillis <= maxOf(built.startMillis, now) -> DraftError.DATES
        else -> null
    }

    /** The shortcut being edited. Its days are kept as typed: "until 22:00" stays so, even after 22:00. */
    fun shortcut(d: AccessDraft, built: TemporaryAuthorization, id: String): AccessShortcut = shortcutFrom(built, id).let { s ->
        when (val e = d.end) {
            is DraftEnd.Days -> s.copy(end = ShortcutEnd.Days(e.days, e.minuteOfDay, e.exceptNight))
            is DraftEnd.Weekday -> s.copy(end = ShortcutEnd.Weekday(e.day, e.minuteOfDay, e.exceptNight))
            else -> s
        }
    }

    /** The permanent form of an access: same people, same settings. A date becomes a day of the week
     * ("until Sunday") when it is less than a week away, else a number of days. */
    fun shortcutFrom(a: TemporaryAuthorization, id: String, zone: ZoneId = ZoneId.systemDefault()): AccessShortcut = AccessShortcut(
        id, a.people, a.everyone, a.apps, a.messageAlert, a.callMode, a.escalation,
        when {
            a.endMillis == null -> ShortcutEnd.Never
            a.untilNight -> ShortcutEnd.Tonight
            a.untilDay -> Instant.ofEpochMilli(a.endMillis).atZone(zone).let {
                val days = TemporaryAccessRules.daysBetween(a.startMillis, a.endMillis, zone)
                val minute = it.hour * 60 + it.minute
                if (days in 1..6) ShortcutEnd.Weekday(it.dayOfWeek, minute, a.exceptNight) else ShortcutEnd.Days(days, minute, a.exceptNight)
            }
            else -> ShortcutEnd.After(((a.endMillis - a.startMillis) / 60_000L).toInt().coerceAtLeast(1))
        },
        discussions = a.discussions,
        groups = a.groups
    )

    /** A current access keeps its end until the user picks another; an ended one gets the same kind of end again. */
    fun draftOf(a: TemporaryAuthorization, now: Long, zone: ZoneId = ZoneId.systemDefault()): AccessDraft {
        val current = TemporaryAccessRules.isCurrent(a, now)
        val end = when {
            current -> null
            a.endMillis == null -> DraftEnd.Never
            a.untilNight -> DraftEnd.Tonight
            a.untilDay -> DraftEnd.Until(TemporaryAccessRules.extend(a, AccessExtension.Days(1), now, zone).endMillis!!, a.exceptNight)
            else -> ((a.endMillis - a.startMillis) / 60_000L).toInt().let { DraftEnd.After(if (it in DURATIONS) it else 60) }
        }
        return draft(a.people, a.everyone, a.apps, a.messageAlert, a.callMode, a.escalation, end)
            .copy(startMillis = a.startMillis.takeIf { current && it > now }, discussions = a.discussions)
    }

    fun draftOf(s: AccessShortcut): AccessDraft =
        draft(s.people, s.everyone, s.apps, s.messageAlert, s.callMode, s.escalation, when (val e = s.end) {
            is ShortcutEnd.After -> DraftEnd.After(e.minutes)
            is ShortcutEnd.Weekday -> DraftEnd.Weekday(e.day, e.minuteOfDay, e.exceptNight)
            is ShortcutEnd.Days -> DraftEnd.Days(e.days, e.minuteOfDay, e.exceptNight)
            ShortcutEnd.Tonight -> DraftEnd.Tonight
            ShortcutEnd.Never -> DraftEnd.Never
        }).copy(discussions = s.discussions)

    private fun draft(
        people: List<AccessPerson>, everyone: Boolean, apps: Set<MessageApp>, alert: TemporaryMessageAlert,
        calls: TemporaryCallMode, escalation: EscalationSettings?, end: DraftEnd?
    ) = AccessDraft(
        people, everyone, end, null,
        vibrates = calls.vibrates || (apps.isNotEmpty() && alert.vibrates),
        rings = calls.rings || (apps.isNotEmpty() && alert.rings),
        calls = calls != TemporaryCallMode.NONE, messages = apps.isNotEmpty(), reminder = escalation != null,
        reminderDuration = escalation?.durationToMaxMinutes ?: 30, reminderFrequency = escalation?.frequencyMinutes ?: 5,
        afterMaximum = escalation?.afterMaximum
    )

    /** Number of alerts of the reminder, shown live in the panel; null if not computable. */
    fun alertCount(durationMinutes: Int?, frequencyMinutes: Int?): Int? {
        val dur = durationMinutes ?: return null
        val freq = frequencyMinutes ?: return null
        if (dur <= 0 || freq <= 0 || freq > dur) return null
        return EscalationPlan.alertCount(EscalationSettings(dur, freq))
    }
}
