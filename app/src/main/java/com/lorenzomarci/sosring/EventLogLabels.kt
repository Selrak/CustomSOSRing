package com.lorenzomarci.sosring

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import java.util.Date

/** The words of the event log, on the screen and in the exported text. */
object EventLogLabels {
    fun time(context: Context, at: Long): String = DateFormat.getTimeFormat(context).format(Date(at))

    fun day(context: Context, at: Long, now: Long): String {
        val days = TemporaryAccessRules.daysBetween(at, now)
        return if (days in 0..1) DateUtils.getRelativeTimeSpanString(at, now, DateUtils.DAY_IN_MILLIS).toString()
            else DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE)
    }

    private fun appName(context: Context, app: MessageApp): String = context.getString(when (app) {
        MessageApp.WHATSAPP -> R.string.message_app_whatsapp
        MessageApp.SMS -> R.string.message_app_google_messages
        MessageApp.TELEGRAM -> R.string.message_app_telegram
    })

    /** "from Camille (VIP)"; French writes "d'Alice". */
    private fun from(context: Context, e: LogEvent, unknown: Int): String {
        val name = e.who ?: return context.getString(unknown)
        val shown = if (e.vip) context.getString(R.string.log_vip, name) else name
        val vowel = TemporaryAuthorizationPolicy.normalizeName(name).firstOrNull() in setOf('a', 'e', 'i', 'o', 'u', 'œ', 'æ')
        return context.getString(if (vowel) R.string.log_of_vowel else R.string.log_of, shown)
    }

    private fun people(context: Context, access: List<String>?): String = access.orEmpty().joinToString(", ") {
        when (it) {
            EventLogPolicy.EVERYONE -> context.getString(R.string.log_everyone)
            EventLogPolicy.ALL_GROUPS -> context.getString(R.string.all_discussions_lower)
            EventLogPolicy.UNNAMED -> context.getString(R.string.log_unnamed)
            else -> it
        }
    }

    fun title(context: Context, e: LogEvent): String {
        fun people() = people(context, e.access)
        fun text(id: Int, vararg args: Any) = context.getString(id, *args)
        // Where it came from is always said: the name alone is the same for every app.
        fun message() = listOfNotNull(e.app?.let { appName(context, it) }, from(context, e, R.string.log_unknown_sender)).joinToString(" ")
            .let { if (e.group == null) it else text(R.string.log_in_group, it, e.group) }
        return when (e.kind) {
            EventKind.CALL -> when {
                e.group != null -> text(R.string.log_group_call, e.app?.let { appName(context, it) }.orEmpty(), e.group)
                e.app != null -> text(R.string.log_app_call, appName(context, e.app),
                    from(context, e, if (e.hidden) R.string.log_no_name else R.string.log_unknown_number))
                e.hidden -> text(R.string.log_hidden_call)
                else -> text(R.string.log_call, from(context, e, R.string.log_unknown_number))
            }
            EventKind.OTHER_APP_CALL -> text(R.string.log_other_app_call)
            EventKind.MESSAGE -> message()
            EventKind.REMINDER -> text(R.string.log_reminder, e.volume ?: 0, message())
            EventKind.REMINDER_STOPPED -> text(R.string.log_reminder_stopped, message())
            EventKind.ACCESS_ADDED -> text(R.string.log_access_added, people())
            EventKind.ACCESS_CHANGED -> text(R.string.log_access_changed, people())
            EventKind.ACCESS_EXTENDED -> text(R.string.log_access_extended, people())
            EventKind.ACCESS_RESTARTED -> text(R.string.log_access_restarted, people())
            EventKind.ACCESS_STOPPED -> text(R.string.log_access_stopped, people())
            EventKind.ACCESS_DELETED -> text(R.string.log_access_deleted, people())
            EventKind.ACCESS_STARTED -> text(R.string.log_access_started, people())
            EventKind.ACCESS_ENDED -> text(R.string.log_access_ended, people())
            EventKind.VIP_ADDED -> text(R.string.log_vip_added, e.who ?: text(R.string.log_unnamed))
            EventKind.VIP_REMOVED -> text(R.string.log_vip_removed, e.who ?: text(R.string.log_unnamed))
            EventKind.PAUSED -> text(R.string.log_paused)
            EventKind.PAUSE_LIFTED -> text(R.string.log_pause_lifted)
            EventKind.PAUSE_ENDED -> text(R.string.log_pause_ended)
            EventKind.MONITORING_STARTED -> text(R.string.log_monitoring_started)
            EventKind.MONITORING_STOPPED -> text(R.string.log_monitoring_stopped)
            EventKind.MONITORING_REFUSED -> text(R.string.log_monitoring_refused)
            EventKind.NOTIFICATIONS_LOST -> text(R.string.log_notifications_lost)
            EventKind.NOTIFICATIONS_BACK -> text(R.string.log_notifications_back)
            EventKind.PERMISSION_MISSING -> text(R.string.log_permission_missing)
        }
    }

    /** What happened and why; empty when the title says it all. */
    fun detail(context: Context, e: LogEvent): String = when {
        e.kind == EventKind.PAUSED -> e.until?.let { AccessLabels.until(context, it, e.at) } ?: context.getString(R.string.no_end_lower)
        e.kind in setOf(EventKind.ACCESS_ADDED, EventKind.ACCESS_CHANGED, EventKind.ACCESS_EXTENDED, EventKind.ACCESS_RESTARTED, EventKind.ACCESS_STARTED) -> {
            val how = context.getString(when {
                !e.rings -> R.string.alert_vibrates_lower
                e.vibrates -> R.string.alert_both_lower
                else -> R.string.alert_rings_lower
            })
            how + " " + when {
                e.from == null -> AccessLabels.until(context, e.until, e.at)
                e.until == null -> context.getString(R.string.from_moment, AccessLabels.moment(context, e.from, e.at))
                else -> context.getString(R.string.from_to, AccessLabels.moment(context, e.from, e.at), AccessLabels.moment(context, e.until, e.at))
            }
        }
        e.kind == EventKind.REMINDER_STOPPED -> why(context, e.why).orEmpty()
        e.kind in setOf(EventKind.CALL, EventKind.OTHER_APP_CALL, EventKind.MESSAGE, EventKind.REMINDER) -> listOfNotNull(
            context.getString(when {
                e.rings && e.vibrates -> R.string.log_did_both
                e.rings -> R.string.log_did_ring
                e.vibrates -> R.string.log_did_vibrate
                else -> R.string.log_did_nothing
            }),
            e.count?.let { if (it == 1) context.getString(R.string.log_first_call) else context.getString(R.string.log_nth_call, it) },
            e.access?.let {
                // The name of the caller is in the title already.
                if (it.size == 1 && it[0] == e.who) context.getString(R.string.log_access_same) else context.getString(R.string.log_access_for, people(context, it))
            },
            why(context, e.why),
            if (e.silenced) context.getString(R.string.log_silenced) else null,
            when (e.ending) {
                CallEnding.ANSWERED -> context.getString(R.string.log_answered)
                CallEnding.UNANSWERED -> context.getString(R.string.log_unanswered)
                null -> null
            }).joinToString(" · ")
        else -> ""
    }

    private fun why(context: Context, why: EventReason?): String? = when (why) {
        null -> null
        EventReason.NO_ACCESS -> R.string.log_why_no_access
        EventReason.NIGHT -> R.string.log_why_night
        EventReason.CALLS_OFF -> R.string.log_why_calls_off
        EventReason.MESSAGES_OFF -> R.string.log_why_messages_off
        EventReason.PAUSED -> R.string.log_why_paused
        EventReason.PHONE_AUDIBLE -> R.string.log_why_audible
        EventReason.IN_CALL -> R.string.log_why_in_call
        EventReason.ALREADY_ALERTING -> R.string.log_why_already
        EventReason.VIP_MESSAGE -> R.string.log_why_vip_message
        EventReason.FAILED -> R.string.log_why_failed
        EventReason.LOCKED -> R.string.log_why_locked
        EventReason.OVERRULED -> R.string.log_why_overruled
        EventReason.READ -> R.string.log_why_read
        EventReason.ACCESS_OVER -> R.string.log_why_access_over
        EventReason.MAX_REACHED -> R.string.log_why_max
        EventReason.GROUP_PACE -> R.string.log_why_group_pace
        EventReason.ANSWERED -> R.string.log_why_answered
    }?.let(context::getString)

    /** The whole log as text, oldest first, one event per line. */
    fun export(context: Context, events: List<LogEvent>): String = events.joinToString("\n", postfix = "\n") { e ->
        val date = DateUtils.formatDateTime(context, e.at,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_NUMERIC_DATE)
        listOf("$date ${time(context, e.at)}", title(context, e), detail(context, e)).filter { it.isNotEmpty() }.joinToString(" · ")
    }
}
