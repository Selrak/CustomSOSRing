package com.lorenzomarci.sosring

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import org.json.JSONObject
import java.security.MessageDigest
import kotlin.math.abs

class RepeatCallStore(context: Context, private val prefs: PrefsManager, phoneBusy: Boolean) {
    private val storage = context.getSharedPreferences("sosring_call_attempts", Context.MODE_PRIVATE)
    private val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    private val tracker = RepeatCallTracker()
    private var checkedElapsed = SystemClock.elapsedRealtime()
    private var checkedWall = System.currentTimeMillis()
    val busy: Boolean get() = tracker.busy
    val attempt: Int? get() = tracker.attempt
    private val windowMs: Long get() = prefs.repeatCallWindowMinutes * 60_000L

    init {
        val saved = runCatching { JSONObject(storage.getString("state", "{}") ?: "{}") }.getOrDefault(JSONObject())
        if (boot >= 0 && saved.optInt("boot", -2) == boot) {
            checkedElapsed = saved.optLong("elapsed", checkedElapsed)
            checkedWall = saved.optLong("wall", checkedWall)
            tracker.restore(saved, SystemClock.elapsedRealtime(), windowMs, phoneBusy)
        } else {
            tracker.restore(JSONObject(), checkedElapsed, windowMs, phoneBusy)
        }
        checkClock()
        save()
    }

    fun onRinging(contact: VipContact?): CallAlertDecision? {
        checkClock()
        val mode = contact?.callAlertMode?.takeUnless { it == CallAlertMode.INHERIT } ?: prefs.callAlertMode
        val key = contact?.let {
            MessageDigest.getInstance("SHA-256").digest(PhoneUtils.normalize(it.number).toByteArray())
                .joinToString("") { byte -> "%02x".format(byte) }
        }
        val result = tracker.onRinging(key, true, checkedElapsed, windowMs, mode, prefs.volumePercent,
            prefs.escalateCallVolume && !prefs.callRampEnabled)
        save()
        return result
    }

    fun onAnswered() { checkClock(); tracker.onAnswered(); save() }
    fun onIdle() { checkClock(); tracker.onIdle(checkedElapsed); save() }
    /** The end of a call known only by its notification, which outlives it: the next call is never a re-delivery. */
    fun onNotifiedCallOver() { checkClock(); tracker.onIdle(null); save() }
    fun reset() { tracker.resetHistory(); save() }

    /** A changed clock or a long silence forgets the past calls. Nothing suspends the VIPs. */
    private fun checkClock() {
        val now = SystemClock.elapsedRealtime()
        val wall = System.currentTimeMillis()
        val clockChanged = now < checkedElapsed || abs((wall - checkedWall) - (now - checkedElapsed)) > 2_000L
        if (clockChanged || now - checkedElapsed > windowMs) tracker.resetHistory()
        tracker.prune(now, windowMs)
        checkedElapsed = now
        checkedWall = wall
    }

    private fun save() {
        storage.edit().putString("state", tracker.snapshot().put("boot", boot)
            .put("elapsed", checkedElapsed).put("wall", checkedWall).toString()).apply()
    }
}
