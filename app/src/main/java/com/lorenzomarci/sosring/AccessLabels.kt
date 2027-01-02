package com.lorenzomarci.sosring

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.Calendar
import java.util.Date

/** The words of the home screen, the panel and the widget. */
object AccessLabels {
    fun names(context: Context, a: TemporaryAuthorization): String = parts(context, a).joinToString(", ")
    fun names(context: Context, s: AccessShortcut): String = parts(context, s.everyone, s.groups, s.ownPeople, s.discussions, s.ownDiscussions).joinToString(", ")

    fun names(context: Context, people: List<AccessPerson>, everyone: Boolean): String =
        if (everyone) context.getString(R.string.everyone)
        else each(people).joinToString(", ")

    /** The groups by their name, then whoever was chosen apart. */
    fun parts(context: Context, a: TemporaryAuthorization): List<String> = parts(context, a.everyone, a.groups, a.ownPeople, a.discussions, a.ownDiscussions)

    private fun parts(context: Context, everyone: Boolean, groups: List<Group>, people: List<AccessPerson>, scope: DiscussionScope, discussions: List<Discussion>) =
        ((if (everyone) listOf(context.getString(R.string.everyone)) else groups.map { it.name } + each(people)) +
            if (scope.all) listOf(context.getString(R.string.all_discussions)) else discussions.map { it.name }).filter { it.isNotBlank() }

    fun each(people: List<AccessPerson>): List<String> =
        people.map { it.name.ifBlank { it.numbers.firstOrNull().orEmpty() } }.filter { it.isNotBlank() }

    /** "vibrates", "rings", "vibrates and rings". */
    private fun alert(context: Context, alert: TemporaryMessageAlert, calls: TemporaryCallMode, apps: Set<MessageApp>): String {
        val rings = calls.rings || (apps.isNotEmpty() && alert.rings)
        val vibrates = calls.vibrates || (apps.isNotEmpty() && alert.vibrates)
        return context.getString(when {
            !rings -> R.string.alert_vibrates_lower
            vibrates -> R.string.alert_both_lower
            else -> R.string.alert_rings_lower
        })
    }

    private fun alert(context: Context, a: TemporaryAuthorization) = alert(context, a.messageAlert, a.callMode, a.apps)

    fun clock(context: Context, minuteOfDay: Int): String = DateFormat.getTimeFormat(context).format(
        Date(Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, minuteOfDay / 60); set(Calendar.MINUTE, minuteOfDay % 60) }.timeInMillis))

    /** "17:54" today, "Sun 23:00" within the week, else with the date. */
    fun moment(context: Context, millis: Long, now: Long): String {
        val time = DateFormat.getTimeFormat(context).format(Date(millis))
        val days = ChronoUnit.DAYS.between(date(now), date(millis))
        return if (days == 0L) time else day(context, millis, weekdayOnly = days in -6..6) + " " + time
    }

    private fun date(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

    fun day(context: Context, millis: Long, weekdayOnly: Boolean = false): String = DateUtils.formatDateTime(context, millis,
        DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL or
            if (weekdayOnly) 0 else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_YEAR)

    fun until(context: Context, end: Long?, now: Long): String =
        if (end == null) context.getString(R.string.no_end_lower) else context.getString(R.string.until_moment, moment(context, end, now))

    fun duration(context: Context, minutes: Int): String = when {
        minutes % 60 == 0 -> context.getString(R.string.duration_hours, minutes / 60)
        minutes < 60 -> context.getString(R.string.duration_minutes, minutes)
        else -> context.getString(R.string.duration_hours_minutes, minutes / 60, minutes % 60)
    }

    fun weekday(day: DayOfWeek, style: TextStyle = TextStyle.FULL): String = day.getDisplayName(style, Locale.getDefault())

    /** "3 days"; 0 is the same day. */
    fun days(context: Context, days: Int): String =
        if (days == 0) context.getString(R.string.same_day) else context.resources.getQuantityString(R.plurals.days, days, days)

    /** Second line of a shortcut that is not running: "vibrates · 1 h". */
    private fun shortcut(context: Context, s: AccessShortcut): String = alert(context, s.messageAlert, s.callMode, s.apps) + " · " + when (val e = s.end) {
        is ShortcutEnd.After -> duration(context, e.minutes)
        is ShortcutEnd.Days -> clock(context, e.minuteOfDay).let {
            if (e.days == 0) context.getString(R.string.until_moment, it) else context.getString(R.string.days_end_at, days(context, e.days), it)
        }
        is ShortcutEnd.Weekday -> context.getString(R.string.until_moment, weekday(e.day, TextStyle.SHORT) + " " + clock(context, e.minuteOfDay))
        ShortcutEnd.Tonight -> context.getString(R.string.until_tonight_lower)
        ShortcutEnd.Never -> context.getString(R.string.no_end_lower)
    }

    /** Second line of a shortcut. "Until tonight" reads the same before and after a tap; the time is given by the access itself. */
    fun shortcut(context: Context, s: AccessShortcut, running: TemporaryAuthorization?, now: Long): String = when {
        running == null -> shortcut(context, s)
        running.untilNight -> alert(context, running) + " · " + context.getString(R.string.until_tonight_lower)
        else -> running(context, running, now)
    }

    fun running(context: Context, a: TemporaryAuthorization, now: Long): String =
        alert(context, a) + " " + until(context, a.endMillis, now)

    /** "vibrates · Thu 14 Jan 23:00", where [running] is too long. */
    fun runningShort(context: Context, a: TemporaryAuthorization, now: Long): String =
        alert(context, a) + " · " + (a.endMillis?.let { moment(context, it, now) } ?: context.getString(R.string.no_end_lower))

    /** Second line of an access: how, until when, and what differs from the usual settings. */
    fun access(context: Context, line: AccessLine, now: Long): String {
        val a = line.access
        val how = alert(context, a)
        val first = when (line.state) {
            AccessState.RUNNING -> running(context, a, now)
            AccessState.PLANNED -> how + " " + (a.endMillis?.let {
                context.getString(R.string.from_to, moment(context, a.startMillis, now), moment(context, it, now))
            } ?: context.getString(R.string.from_moment, moment(context, a.startMillis, now)))
            AccessState.ENDED -> running(context, a, now) + " · " + context.getString(R.string.access_ended)
            AccessState.STOPPED -> running(context, a, now) + " · " + context.getString(R.string.access_stopped)
            // Stopped or not, the end shown is the planned one.
        }
        return listOfNotNull(
            first,
            if (a.exceptNight) context.getString(R.string.except_night_lower) else null,
            when {
                a.apps.isEmpty() -> context.getString(R.string.calls_only)
                a.callMode == TemporaryCallMode.NONE -> context.getString(R.string.messages_only)
                else -> null
            },
            if (a.escalation != null) context.getString(R.string.with_reminder) else null
        ).joinToString(" · ")
    }

    fun extension(context: Context, by: AccessExtension): String =
        context.getString(if (by is AccessExtension.Days) R.string.plus_day else R.string.plus_30)
}
