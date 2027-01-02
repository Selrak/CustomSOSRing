package com.lorenzomarci.sosring

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import kotlin.math.roundToInt

object ReminderPolicy {
    private fun same(a: String?, b: String?) = TemporaryAuthorizationPolicy.normalizeName(a).let { it.isNotEmpty() && it == TemporaryAuthorizationPolicy.normalizeName(b) }

    private fun sender(p: PendingEscalation, people: List<AccessPerson>, numbers: Set<String>): AccessPerson? =
        people.firstOrNull { numbers.any(it::covers) } ?: people.firstOrNull { same(it.name, p.senderName) }

    /** The access does not let the sender, or the group, through any more. */
    fun isOut(p: PendingEscalation, before: TemporaryAuthorization, after: TemporaryAuthorization, numbers: Set<String>): Boolean {
        fun isIn(a: TemporaryAuthorization) = a.everyone || (p.discussion != null && a.discussions.covers(p.discussion)) || sender(p, a.people, numbers) != null
        return isIn(before) && !isIn(after)
    }

    /** [numbers]: those known for the sender; the person of the access may have others, or another name. */
    fun isSender(pending: PendingEscalation, people: List<AccessPerson>, numbers: Set<String>, caller: AppCaller): Boolean {
        if (pending.discussion != null) return false
        val person = sender(pending, people, numbers)
        return (numbers + person?.numbers.orEmpty()).any { n -> caller.numbers.any { PhoneUtils.matches(it, n) } } ||
            same(caller.name, pending.senderName) || same(caller.name, person?.name)
    }
}

/**
 * Escalating reminder until the message is read (lot 4). One reminder at a time: a newer message
 * replaces it. Stops when the message notification disappears (read or dismissed), when the
 * authorization ends or is revoked, or after 100 % for a contact who is not a VIP (default), or when a call from
 * the sender is answered.
 */
object TemporaryEscalation {
    private const val TAG = "SOSRingMessages"
    private const val REQUEST = 7301

    fun start(context: Context, pending: PendingEscalation, settings: EscalationSettings) {
        val store = TemporaryAuthorizationStore(context)
        store.pendingEscalation = pending
        scheduleNext(context, pending, settings, elapsedMinutes = 0)
    }

    fun stopFor(context: Context, notificationKey: String) {
        val store = TemporaryAuthorizationStore(context)
        if (store.pendingEscalation?.notificationKey != notificationKey) return
        cancel(context, "message read or dismissed", EventReason.READ)
    }

    fun cancel(context: Context, reason: String, why: EventReason) {
        val store = TemporaryAuthorizationStore(context)
        store.pendingEscalation?.let { EventLog.add(context, event(it, EventKind.REMINDER_STOPPED).copy(why = why), listOfNotNull(it.senderNumber)) }
        store.pendingEscalation = null
        alarmManager(context).cancel(intent(context))
        Log.i(TAG, "Escalating reminder stopped: $reason")
    }

    private fun senderNumbers(context: Context, p: PendingEscalation): Set<String> =
        PersonNumbers.of(context, p.senderNumber) + SmsVipResolver.numbersForSender(context, p.app, p.senderName)

    /** A call from the sender was answered: nothing more to remind of. A group is not a person. */
    fun onAnswered(context: Context, caller: () -> AppCaller?) {
        val store = TemporaryAuthorizationStore(context)
        val pending = store.pendingEscalation ?: return
        val who = caller() ?: return
        val people = store.all().firstOrNull { it.id == pending.authorizationId }?.people.orEmpty()
        val numbers = senderNumbers(context, pending)
        if (ReminderPolicy.isSender(pending, people, numbers, who)) cancel(context, "call answered", EventReason.ANSWERED)
    }

    /** Its access is no longer for the same people. */
    fun peopleChanged(context: Context, before: TemporaryAuthorization, after: TemporaryAuthorization) {
        val pending = TemporaryAuthorizationStore(context).pendingEscalation?.takeIf { it.authorizationId == after.id } ?: return
        if (ReminderPolicy.isOut(pending, before, after, senderNumbers(context, pending))) cancel(context, "sender removed", EventReason.NO_ACCESS)
    }

    /** A reminder in progress ends with its access. */
    fun accessStopped(context: Context, id: String) {
        if (TemporaryAuthorizationStore(context).pendingEscalation?.authorizationId == id) cancel(context, "access stopped", EventReason.ACCESS_OVER)
    }

    private fun event(p: PendingEscalation, kind: EventKind) =
        LogEvent(System.currentTimeMillis(), kind, who = p.senderName, vip = p.contactIsVip, app = p.app, group = p.discussion?.name)

    /** Called by [TemporaryEscalationReceiver] when a step is due. */
    fun onStep(context: Context) {
        val store = TemporaryAuthorizationStore(context)
        val pending = store.pendingEscalation ?: return
        val now = System.currentTimeMillis()
        val auth = store.all().firstOrNull { it.id == pending.authorizationId }
        val settings = auth?.escalation
        if (auth == null || settings == null || !TemporaryAuthorizationPolicy.isActive(auth, now)) {
            cancel(context, "authorization ended", EventReason.ACCESS_OVER)
            return
        }
        val night = store.nightHours
        if (!TemporaryAuthorizationPolicy.isAvailable(auth, now, night)) {
            cancel(context, "night", EventReason.NIGHT)
            return
        }
        val elapsed = ((now - pending.startedAtMillis) / 60_000.0).roundToInt()
        val volume = EscalationPlan.volumeAt(settings, pending.contactIsVip, elapsed)
        if (volume == null) {
            cancel(context, "reached 100 %", EventReason.MAX_REACHED)
            return
        }
        if (EscalationPlan.isOverruled(pending, if (pending.discussion == null) store.all() else store.resolved(), now, night,
                nameNumbers = senderNumbers(context, pending))) {
            Log.i(TAG, "Escalating reminder: minute $elapsed silent, another access applies")
            EventLog.add(context, event(pending, EventKind.REMINDER).copy(why = EventReason.OVERRULED, volume = volume), listOfNotNull(pending.senderNumber))
        } else {
            Log.i(TAG, "Escalating reminder: minute $elapsed at $volume%")
            // The reminder always sounds; without vibration only if the access is set so.
            val outcome = CallMonitorService.playTemporaryMessageAlert(context, volume,
                if (auth.messageAlert.vibrates) TemporaryMessageAlert.SOUND_AND_VIBRATE else TemporaryMessageAlert.SOUND_ONLY,
                reminder = true)
            EventLog.add(context, event(pending, EventKind.REMINDER).with(outcome.copy(access = auth)).copy(volume = volume), listOfNotNull(pending.senderNumber))
        }
        scheduleNext(context, pending, settings, elapsed)
    }

    private fun scheduleNext(context: Context, pending: PendingEscalation, settings: EscalationSettings, elapsedMinutes: Int) {
        val next = EscalationPlan.next(settings, pending.contactIsVip, elapsedMinutes)
        if (next == null) {
            cancel(context, "no further step", EventReason.MAX_REACHED)
            return
        }
        val at = pending.startedAtMillis + next.afterMinutes * 60_000L
        val am = alarmManager(context)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(context))
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(context))
        }
        Log.i(TAG, "Escalating reminder: next step at minute ${next.afterMinutes} (${next.volumePercent}%)")
    }

    private fun alarmManager(context: Context) = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun intent(context: Context) = PendingIntent.getBroadcast(
        context, REQUEST, Intent(context, TemporaryEscalationReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

class TemporaryEscalationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = TemporaryEscalation.onStep(context)
}
