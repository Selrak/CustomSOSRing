package com.lorenzomarci.sosring

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/** What the locked-boot service needs to recognise a VIP call before the first unlock. */
data class LockedBootConfig(
    val enabled: Boolean,
    val mode: CallAlertMode,
    val windowMinutes: Int,
    val volumePercent: Int,
    val vips: List<LockedBootVip>,
    val muteUntil: Long = 0L,
    val quietRules: List<QuietRule> = emptyList()
)

data class LockedBootVip(val number: String, val mode: CallAlertMode)

/**
 * Copy of the call settings in device-protected storage, readable before the first unlock after a
 * reboot (the normal settings live in credential-encrypted storage, unreadable until then).
 * Only what call alerts need: monitoring switch, pause, quiet hours, mode, window, volume and VIP numbers.
 */
object DirectBootSnapshot {
    private const val PREFS = "direct_boot_snapshot"
    private const val KEY = "config"
    private const val TAG = "SOSRing"

    fun encode(config: LockedBootConfig): String = JSONObject().apply {
        put("enabled", config.enabled)
        put("mode", config.mode.name)
        put("window", config.windowMinutes)
        put("volume", config.volumePercent)
        put("muteUntil", config.muteUntil)
        put("quiet", JSONArray().apply {
            config.quietRules.forEach { r ->
                put(JSONObject().put("days", JSONArray(r.days.toList())).put("sh", r.startHour)
                    .put("sm", r.startMinute).put("eh", r.endHour).put("em", r.endMinute))
            }
        })
        put("vips", JSONArray().apply {
            config.vips.forEach { put(JSONObject().put("number", it.number).put("mode", it.mode.name)) }
        })
    }.toString()

    fun decode(json: String?): LockedBootConfig? = try {
        json?.let { JSONObject(it) }?.let { o ->
            val arr = o.optJSONArray("vips") ?: JSONArray()
            LockedBootConfig(
                enabled = o.optBoolean("enabled", false),
                mode = CallAlertMode.parse(o.optString("mode"), CallAlertMode.FIRST).let {
                    if (it == CallAlertMode.INHERIT) CallAlertMode.FIRST else it
                },
                windowMinutes = RepeatCallPolicy.windowMinutes(o.optInt("window", 5)),
                volumePercent = o.optInt("volume", 100).coerceIn(25, 100),
                vips = (0 until arr.length()).mapNotNull { i ->
                    val v = arr.optJSONObject(i) ?: return@mapNotNull null
                    val number = v.optString("number").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    LockedBootVip(number, CallAlertMode.parse(v.optString("mode"), CallAlertMode.INHERIT))
                },
                muteUntil = o.optLong("muteUntil", 0L),
                quietRules = o.optJSONArray("quiet")?.let { q ->
                    (0 until q.length()).mapNotNull { i ->
                        val r = q.optJSONObject(i) ?: return@mapNotNull null
                        val d = r.optJSONArray("days") ?: JSONArray()
                        QuietRule((0 until d.length()).map { d.getInt(it) }.toSet(),
                            r.getInt("sh"), r.getInt("sm"), r.getInt("eh"), r.getInt("em"))
                    }
                } ?: emptyList()
            )
        }
    } catch (_: Exception) {
        null
    }

    /** Same gate as the normal service: monitoring on, not paused, outside quiet hours. */
    fun allowsCall(config: LockedBootConfig, nowMs: Long, dayOfWeek: Int, minuteOfDay: Int): Boolean =
        AlertGatePolicy.allowsCall(
            config.enabled,
            MutePolicy.isMuted(config.muteUntil, nowMs),
            config.quietRules.isNotEmpty() && QuietHoursPolicy.isQuiet(config.quietRules, dayOfWeek, minuteOfDay)
        )

    /** The VIP matching an incoming number, and the mode that applies to it. */
    fun match(config: LockedBootConfig, incoming: String?): Pair<LockedBootVip, CallAlertMode>? {
        if (incoming.isNullOrBlank() || PhoneUtils.normalize(incoming).isBlank()) return null
        val vip = config.vips.firstOrNull { PhoneUtils.matches(incoming, it.number) } ?: return null
        return vip to (vip.mode.takeUnless { it == CallAlertMode.INHERIT } ?: config.mode)
    }

    fun save(context: Context, prefs: PrefsManager) {
        try {
            val config = LockedBootConfig(
                enabled = prefs.isServiceEnabled,
                mode = prefs.callAlertMode,
                windowMinutes = prefs.repeatCallWindowMinutes,
                volumePercent = prefs.volumePercent,
                vips = prefs.getContacts().map { LockedBootVip(PhoneUtils.normalize(it.number), it.callAlertMode) },
                muteUntil = prefs.muteUntilTimestamp,
                quietRules = prefs.getQuietRules()
            )
            storage(context).edit().putString(KEY, encode(config)).apply()
        } catch (e: Exception) {
            Log.w(TAG, "Could not write the locked-boot snapshot: ${e.message}")
        }
    }

    fun load(context: Context): LockedBootConfig? = decode(storage(context).getString(KEY, null))

    private fun storage(context: Context) = context.createDeviceProtectedStorageContext()
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
