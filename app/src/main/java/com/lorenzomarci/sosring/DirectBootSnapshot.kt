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
    val vips: List<LockedBootVip>
)

/** [number] identifies the VIP; [more] are the other numbers of the same person. */
data class LockedBootVip(val number: String, val mode: CallAlertMode, val more: List<String> = emptyList())

/**
 * Copy of the call settings in device-protected storage, readable before the first unlock after a
 * reboot (the normal settings live in credential-encrypted storage, unreadable until then).
 * Only what call alerts need: whether the monitoring was set up, mode, window, volume and VIP numbers.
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
        put("vips", JSONArray().apply {
            config.vips.forEach { put(JSONObject().put("number", it.number).put("mode", it.mode.name).put("more", JSONArray(it.more))) }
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
                    val more = v.optJSONArray("more") ?: JSONArray()
                    LockedBootVip(number, CallAlertMode.parse(v.optString("mode"), CallAlertMode.INHERIT),
                        (0 until more.length()).map { more.optString(it) }.filter { it.isNotBlank() })
                }
            )
        }
    } catch (_: Exception) {
        null
    }

    /** The VIP matching an incoming number, and the mode that applies to it. */
    fun match(config: LockedBootConfig, incoming: String?): Pair<LockedBootVip, CallAlertMode>? {
        if (incoming.isNullOrBlank() || PhoneUtils.normalize(incoming).isBlank()) return null
        val vip = config.vips.firstOrNull { PhoneUtils.matches(incoming, it.number) }
            ?: config.vips.firstOrNull { v -> v.more.any { PhoneUtils.matches(incoming, it) } } ?: return null
        return vip to (vip.mode.takeUnless { it == CallAlertMode.INHERIT } ?: config.mode)
    }

    fun save(context: Context, prefs: PrefsManager) {
        try {
            val config = LockedBootConfig(
                enabled = prefs.monitoringSetUp,
                mode = prefs.callAlertMode,
                windowMinutes = prefs.repeatCallWindowMinutes,
                volumePercent = prefs.volumePercent,
                vips = prefs.getContacts().map { v ->
                    // The phone book cannot be read before the unlock: the numbers of the card are copied now.
                    val all = (v.numbers + v.numbers.flatMap { PersonNumbers.of(context, it) }).map(PhoneUtils::normalize).distinct()
                    LockedBootVip(all.first(), v.callAlertMode, all.drop(1))
                }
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
