package com.lorenzomarci.sosring

import org.json.JSONArray
import org.json.JSONObject

enum class CallAlertMode { INHERIT, FIRST, SECOND;
    companion object {
        fun parse(value: String?, fallback: CallAlertMode = FIRST): CallAlertMode =
            entries.firstOrNull { it.name == value } ?: fallback
    }
}

data class CallAlertDecision(val shouldRing: Boolean, val volumePercent: Int)

object RepeatCallPolicy {
    val windowOptions = listOf(3, 5, 10)

    /**
     * Some networks re-deliver a call they could not complete (seen on O2 Germany roaming in France:
     * a rejected or unanswered call rings again ~1 s after it ended). A ring from the same caller
     * that starts this soon after the previous one ended is that same call, not a new attempt.
     * A human redial cannot be this fast: call setup alone took 2.2-3.4 s in our measurements,
     * before any time to see the failure and press redial.
     */
    const val REPRESENTATION_MS = 2_000L
    fun windowMinutes(value: Int): Int = value.takeIf { it in windowOptions } ?: 5

    fun decide(mode: CallAlertMode, attempt: Int, baseVolume: Int, escalate: Boolean): CallAlertDecision {
        val firstAudible = if (mode == CallAlertMode.SECOND) 2 else 1
        val base = baseVolume.coerceIn(25, 100)
        val progressive = escalate && base < 50
        var volume = base
        if (progressive) repeat((attempt - firstAudible).coerceIn(0, 2)) {
            volume = (volume * 2).coerceAtMost(100)
        }
        return CallAlertDecision(attempt >= firstAudible, volume)
    }
}

/** One aggregate cellular call session. Repeated broadcasts and call waiting are not new attempts. */
class RepeatCallTracker {
    private data class Attempt(val startedAt: Long, val count: Int)
    private val history = mutableMapOf<String, Attempt>()
    var busy = false
        private set
    private var ringing = false
    private var claimed = false
    private var activeKey: String? = null
    private var activeAttempt: Attempt? = null
    private var activeDecision: CallAlertDecision? = null
    /** Which call of the window is ringing. */
    val attempt: Int? get() = activeAttempt?.count
    private var lastEndedKey: String? = null
    private var lastEndedAt: Long? = null
    private var lastEndedDecision: CallAlertDecision? = null

    fun onRinging(
        key: String?, allowed: Boolean, now: Long, windowMs: Long,
        mode: CallAlertMode, baseVolume: Int, escalate: Boolean
    ): CallAlertDecision? {
        prune(now, windowMs)
        if (!busy) {
            busy = true
            ringing = true
            claimed = false
        }
        if (!ringing || claimed || key == null) return null
        claimed = true
        activeKey = key
        if (!allowed) {
            resetHistory()
            return null
        }
        val previous = history[key]
        val endedAt = lastEndedAt
        if (key == lastEndedKey && previous != null && endedAt != null &&
            now - endedAt in 0..RepeatCallPolicy.REPRESENTATION_MS) {
            // Re-delivery of the call that just ended: same attempt, same outcome.
            activeAttempt = previous
            activeDecision = lastEndedDecision
            return lastEndedDecision
        }
        val attempt = Attempt(previous?.startedAt ?: now, ((previous?.count ?: 0) + 1).coerceAtMost(4))
        activeAttempt = attempt
        activeDecision = RepeatCallPolicy.decide(mode, attempt.count, baseVolume, escalate)
        return activeDecision
    }

    fun onAnswered() {
        activeKey?.let(history::remove)
        activeAttempt = null
        activeDecision = null
        lastEndedKey = null
        busy = true
        ringing = false
        claimed = true
    }

    fun onIdle(now: Long? = null) {
        val key = activeKey
        val attempt = activeAttempt
        if (ringing && key != null && attempt != null) {
            history[key] = attempt
            lastEndedKey = key
            lastEndedAt = now
            lastEndedDecision = activeDecision
        }
        busy = false
        ringing = false
        claimed = false
        activeKey = null
        activeAttempt = null
        activeDecision = null
    }

    fun resetHistory() {
        history.clear()
        activeAttempt = null
        lastEndedKey = null
        // Changing a setting or entering a pause cannot re-arm a call already in progress.
        if (busy) claimed = true
    }

    fun prune(now: Long, windowMs: Long) {
        // The window is inclusive: a call exactly windowMs after the first one still counts.
        history.entries.removeAll { now < it.value.startedAt || now - it.value.startedAt > windowMs }
    }

    fun snapshot(): JSONObject = JSONObject().apply {
        put("history", JSONArray().apply {
            history.forEach { (key, attempt) ->
                put(JSONObject().put("key", key).put("start", attempt.startedAt).put("count", attempt.count))
            }
        })
        put("active", activeKey ?: JSONObject.NULL)
    }

    fun restore(snapshot: JSONObject, now: Long, windowMs: Long, phoneBusy: Boolean) {
        history.clear()
        val rows = snapshot.optJSONArray("history") ?: JSONArray()
        for (i in 0 until minOf(rows.length(), 1000)) {
            val row = rows.optJSONObject(i) ?: continue
            val key = row.optString("key")
            val count = row.optInt("count")
            val startedAt = row.optLong("start", -1)
            if (key.matches(Regex("[a-f0-9]{64}")) && count in 1..4 && startedAt >= 0) {
                history[key] = Attempt(startedAt, count)
            }
        }
        // If the process died during a call, its outcome is unknown: never infer a missed call.
        history.remove(snapshot.optString("active"))
        prune(now, windowMs)
        busy = phoneBusy
        ringing = phoneBusy
        claimed = phoneBusy
        activeKey = null
        activeAttempt = null
    }
}
