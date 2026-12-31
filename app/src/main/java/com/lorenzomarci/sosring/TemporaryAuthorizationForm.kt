package com.lorenzomarci.sosring

/** Durations offered when creating an authorization; ENDLESS has no end, CUSTOM uses chosen dates. */
enum class TemporaryDuration(val minutes: Int?) { M30(30), H1(60), H2(120), H4(240), ENDLESS(null), CUSTOM(null) }

/** What the creation form collected, before it becomes a [TemporaryAuthorization]. */
data class TemporaryAuthorizationDraft(
    val name: String,
    /** One or several numbers, separated by commas, semicolons or new lines. */
    val number: String,
    val apps: Set<MessageApp>,
    val duration: TemporaryDuration,
    val messageAlert: TemporaryMessageAlert,
    val callMode: TemporaryCallMode,
    val escalationOn: Boolean,
    val escalationDurationMinutes: Int?,
    val escalationFrequencyMinutes: Int?,
    val afterMaximum: AfterMaximum?,
    /** CUSTOM only: start (null = now) and end chosen in the date and time pickers. */
    val customStartMillis: Long? = null,
    val customEndMillis: Long? = null
)

enum class DraftError { NAME_OR_NUMBER, NO_APP, NUMBER_FOR_SMS_OR_CALLS, ESCALATION_VALUES, DATES }

object TemporaryAuthorizationForm {

    fun validate(d: TemporaryAuthorizationDraft, now: Long = System.currentTimeMillis()): List<DraftError> = buildList {
        val numbers = numbers(d.number)
        if (d.name.isBlank() && numbers.isEmpty()) add(DraftError.NAME_OR_NUMBER)
        if (d.apps.isEmpty() && d.callMode == TemporaryCallMode.NONE) add(DraftError.NO_APP)
        if (numbers.isEmpty() && (MessageApp.SMS in d.apps || d.callMode != TemporaryCallMode.NONE)) {
            add(DraftError.NUMBER_FOR_SMS_OR_CALLS)
        }
        if (d.duration == TemporaryDuration.CUSTOM) {
            val start = d.customStartMillis ?: now
            val end = d.customEndMillis
            if (end == null || end <= start || end <= now) add(DraftError.DATES)
        }
        if (d.escalationOn) {
            val dur = d.escalationDurationMinutes ?: 0
            val freq = d.escalationFrequencyMinutes ?: 0
            if (dur <= 0 || freq <= 0 || freq > dur) add(DraftError.ESCALATION_VALUES)
        }
    }

    fun build(d: TemporaryAuthorizationDraft, now: Long, id: String): TemporaryAuthorization = TemporaryAuthorization(
        id = id,
        name = d.name.trim(),
        numbers = numbers(d.number),
        apps = d.apps,
        startMillis = if (d.duration == TemporaryDuration.CUSTOM) d.customStartMillis ?: now else now,
        endMillis = if (d.duration == TemporaryDuration.CUSTOM) d.customEndMillis else d.duration.minutes?.let { now + it * 60_000L },
        messageAlert = d.messageAlert,
        callMode = d.callMode,
        escalation = if (d.escalationOn) EscalationSettings(
            d.escalationDurationMinutes ?: 0, d.escalationFrequencyMinutes ?: 0, d.afterMaximum
        ) else null
    ).copy(activatedMillis = now)

    fun numbers(text: String): List<String> = text.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    /** Number of alerts the escalation will produce, shown live in the form; null if not computable. */
    fun alertCount(durationMinutes: Int?, frequencyMinutes: Int?): Int? {
        val dur = durationMinutes ?: return null
        val freq = frequencyMinutes ?: return null
        if (dur <= 0 || freq <= 0 || freq > dur) return null
        return EscalationPlan.alertCount(EscalationSettings(dur, freq))
    }

    /** Active or upcoming (not revoked, not ended): it can still be revoked. */
    fun isCurrent(a: TemporaryAuthorization, now: Long): Boolean =
        !a.revoked && (a.endMillis == null || now < a.endMillis)

    /** Active and upcoming first (soonest end first, endless last), then ended or revoked, most recent first. */
    fun sortForDisplay(list: List<TemporaryAuthorization>, now: Long): List<TemporaryAuthorization> {
        val (active, inactive) = list.partition { isCurrent(it, now) }
        return active.sortedBy { it.endMillis ?: Long.MAX_VALUE } + inactive.sortedByDescending { it.startMillis }
    }

    /** Authorizations ended or revoked for more than a day are not worth keeping. */
    fun prune(list: List<TemporaryAuthorization>, now: Long): List<TemporaryAuthorization> = list.filter {
        TemporaryAuthorizationPolicy.isActive(it, now) || (!it.revoked && (it.endMillis ?: Long.MAX_VALUE) > now - DAY) ||
            (it.revoked && it.startMillis > now - DAY)
    }

    private const val DAY = 24 * 60 * 60_000L
}
