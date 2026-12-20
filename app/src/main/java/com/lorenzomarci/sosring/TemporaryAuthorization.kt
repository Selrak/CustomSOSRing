package com.lorenzomarci.sosring

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer

/** How a contact's calls are treated during its window (lot 4). */
enum class TemporaryCallMode { NONE, RING_AND_VIBRATE, VIBRATE_ONLY;
    companion object { fun parse(v: String?) = entries.firstOrNull { it.name == v } ?: NONE }
}

/** How a contact's messages alert during its window: moderate, never the emergency maximum. */
enum class TemporaryMessageAlert { VIBRATE_ONLY, SOUND_AND_VIBRATE;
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

/**
 * A temporary authorization: any contact (not only VIPs) whose messages, and optionally calls,
 * get a moderate alert during a window. [endMillis] null means no end (until revoked).
 * [name] is the contact name as shown by WhatsApp, used to recognise its conversation.
 */
data class TemporaryAuthorization(
    val id: String,
    val name: String,
    val numbers: List<String>,
    val apps: Set<MessageApp>,
    val startMillis: Long,
    val endMillis: Long?,
    val messageAlert: TemporaryMessageAlert = TemporaryMessageAlert.SOUND_AND_VIBRATE,
    val callMode: TemporaryCallMode = TemporaryCallMode.NONE,
    val escalation: EscalationSettings? = null,
    val revoked: Boolean = false
) {
    /** One authorization can cover several numbers of the same contact, with the same settings. */
    fun covers(number: String?): Boolean = !number.isNullOrBlank() && numbers.any { PhoneUtils.matches(number, it) }
}

object TemporaryAuthorizationPolicy {

    fun isActive(a: TemporaryAuthorization, now: Long): Boolean =
        !a.revoked && now >= a.startMillis && (a.endMillis == null || now < a.endMillis)

    /** Case, accents, spacing and invisible marks do not matter when comparing display names. */
    fun normalizeName(name: String?): String {
        if (name.isNullOrBlank()) return ""
        val noMarks = Normalizer.normalize(name, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        return noMarks.replace(Regex("[\\p{Cf}\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069]"), "")
            .lowercase().replace(Regex("\\s+"), " ").trim()
    }

    sealed interface Match {
        /** [candidates] > 1: several active authorizations share the name or number (homonyms). */
        data class Found(val authorization: TemporaryAuthorization,
                         val candidates: List<TemporaryAuthorization> = listOf(authorization)) : Match
        object None : Match
    }

    /**
     * Homonyms (decision of 20/12/2026): the sender is one of several authorized contacts, so the
     * message alerts, with the most insistent settings: sound over vibration only, an escalating
     * reminder over none (the longest one), then the longest window.
     */
    fun mostInsistent(candidates: List<TemporaryAuthorization>): TemporaryAuthorization =
        candidates.maxWith(compareBy<TemporaryAuthorization>(
            { if (it.messageAlert == TemporaryMessageAlert.SOUND_AND_VIBRATE) 1 else 0 },
            { if (it.escalation != null) 1 else 0 },
            { it.escalation?.durationToMaxMinutes ?: 0 },
            { it.endMillis ?: Long.MAX_VALUE }
        ))

    private fun found(list: List<TemporaryAuthorization>): Match =
        if (list.isEmpty()) Match.None else Match.Found(mostInsistent(list), list)

    /**
     * The active authorization a message belongs to. A conversation already bound to an
     * authorization ([boundId]) wins; otherwise the sender number (SMS) or the displayed name
     * (WhatsApp shows names, its conversation id is an anonymous "@lid"). Homonyms: see [mostInsistent].
     */
    fun matchMessage(
        authorizations: List<TemporaryAuthorization>,
        now: Long,
        app: MessageApp,
        senderName: String?,
        senderNumber: String?,
        boundId: String?
    ): Match {
        val active = authorizations.filter { isActive(it, now) && app in it.apps }
        boundId?.let { id -> active.firstOrNull { it.id == id }?.let { return Match.Found(it) } }
        if (!senderNumber.isNullOrBlank()) {
            val byNumber = active.filter { it.covers(senderNumber) }
            if (byNumber.isNotEmpty()) return found(byNumber)
        }
        val wanted = normalizeName(senderName)
        if (wanted.isEmpty()) return Match.None
        return found(active.filter { normalizeName(it.name) == wanted })
    }

    /** The active authorization covering a call from [incoming], if it lets calls through. */
    fun callMode(authorizations: List<TemporaryAuthorization>, now: Long, incoming: String?): TemporaryCallMode {
        if (incoming.isNullOrBlank()) return TemporaryCallMode.NONE
        val modes = authorizations.filter { isActive(it, now) && it.covers(incoming) }
            .map { it.callMode }.toSet()
        // The most audible option wins when several authorizations cover the same number.
        return listOf(TemporaryCallMode.RING_AND_VIBRATE, TemporaryCallMode.VIBRATE_ONLY)
            .firstOrNull { it in modes } ?: TemporaryCallMode.NONE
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
                put("id", a.id); put("name", a.name); put("numbers", JSONArray(a.numbers))
                put("apps", JSONArray(a.apps.map { it.storageId }))
                put("start", a.startMillis); a.endMillis?.let { put("end", it) }
                put("message", a.messageAlert.name); put("calls", a.callMode.name); put("revoked", a.revoked)
                a.escalation?.let { e ->
                    put("escalation", JSONObject().put("duration", e.durationToMaxMinutes).put("frequency", e.frequencyMinutes)
                        .apply { e.afterMaximum?.let { put("after", it.name) } })
                }
            })
        }
    }.toString()

    fun decode(json: String?): List<TemporaryAuthorization> = try {
        val arr = JSONArray(json ?: "[]")
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val apps = o.optJSONArray("apps")?.let { a -> (0 until a.length()).mapNotNull { MessageApp.fromStorageId(a.optString(it)) } }
                .orEmpty().toSet()
            TemporaryAuthorization(
                id = id,
                name = o.optString("name"),
                // "number" is the single-number format written before 20/12/2026.
                numbers = o.optJSONArray("numbers")?.let { n -> (0 until n.length()).map { n.optString(it) } }
                    ?.filter { it.isNotBlank() } ?: listOfNotNull(o.optString("number").takeIf { it.isNotBlank() }),
                apps = apps,
                startMillis = o.optLong("start"),
                endMillis = if (o.has("end")) o.optLong("end") else null,
                messageAlert = TemporaryMessageAlert.parse(o.optString("message")),
                callMode = TemporaryCallMode.parse(o.optString("calls")),
                escalation = o.optJSONObject("escalation")?.let { e ->
                    EscalationSettings(e.optInt("duration"), e.optInt("frequency"), AfterMaximum.parse(e.optString("after")))
                },
                revoked = o.optBoolean("revoked", false)
            )
        }
    } catch (_: Exception) {
        emptyList()
    }
}
