package com.lorenzomarci.sosring

import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import java.util.Calendar
import org.json.JSONArray
import org.json.JSONObject

data class VipContact(val name: String, val number: String,
    val ringtoneEnabled: Boolean = true, val callAlertMode: CallAlertMode = CallAlertMode.INHERIT)

data class QuietRule(
    val days: Set<Int>,    // Calendar.MONDAY(2)..SUNDAY(1)
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int
)

enum class AppPalette {
    INDACO,
    TEAL,
    ARGILLA,
    ARDESIA;

    companion object {
        fun fromStoredOrdinal(value: Int): AppPalette = values().getOrElse(value) { INDACO }
    }
}

class PrefsManager(context: Context) {

    private val appContext: Context = context.applicationContext ?: context

    private val prefs: SharedPreferences =
        context.getSharedPreferences("sosring_prefs", Context.MODE_PRIVATE)
    private val callAttempts = context.getSharedPreferences("sosring_call_attempts", Context.MODE_PRIVATE)

    private fun setCallPreference(key: String, value: Any) {
        if (prefs.all[key] == value) return
        // Invalidate persisted attempts even if the monitoring service is not currently running.
        callAttempts.edit().clear().apply()
        prefs.edit().apply {
            when (value) {
                is Boolean -> putBoolean(key, value)
                is Int -> putInt(key, value)
                is Long -> putLong(key, value)
                is String -> putString(key, value)
            }
        }.apply()
        // Keep the copy used before the first unlock after a reboot in step (lot 3).
        DirectBootSnapshot.save(appContext, this)
    }

    companion object {
        private const val KEY_CONTACTS = "vip_contacts"
        private const val KEY_SERVICE_ENABLED = "service_enabled"
        private const val KEY_VOLUME_PERCENT = "volume_percent"
        const val MIN_VOLUME_PERCENT = 25
        const val MAX_VOLUME_PERCENT = 100
        const val DEFAULT_VOLUME_PERCENT = 100

        const val KEY_CALL_RAMP_ENABLED = "call_ramp_enabled"
        const val KEY_CALL_RAMP_START = "call_ramp_start_percent"
        const val KEY_CALL_RAMP_END = "call_ramp_end_percent"
        private const val KEY_CALL_RAMP_PROMPT = "call_ramp_prompt_pending"

        private const val KEY_MESSAGE_VOLUME_PERCENT = "message_volume_percent"
        const val MIN_MESSAGE_VOLUME_PERCENT = 5
        const val DEFAULT_MESSAGE_VOLUME_PERCENT = 100
        private const val KEY_MESSAGE_SOUND_ENABLED = "message_sound_enabled"
        const val DEFAULT_MESSAGE_SOUND_ENABLED = true
        private const val KEY_MESSAGE_SOUND_TYPE = "message_sound_type"
        const val MESSAGE_SOUND_DEFAULT = 0
        const val MESSAGE_SOUND_CONTACT = 1

        private const val KEY_MUTE_UNTIL = "mute_until_timestamp"
        private const val KEY_OVERRIDE_SOUND_TYPE = "override_sound_type"
        const val SOUND_TYPE_RINGTONE = 0
        const val SOUND_TYPE_NOTIFICATION = 1

        val DEFAULT_CONTACTS = emptyList<VipContact>()

        private const val KEY_QUIET_RULES = "quiet_rules"
        const val MAX_QUIET_RULES = 10

        private const val KEY_LAST_PERM_WARNING = "last_perm_warning"
        private const val KEY_AUTO_REVOKE_WARNING_DISMISSED = "auto_revoke_warning_dismissed"

        private const val KEY_OVERRIDE_ACTIVE = "override_active"
        private const val KEY_SAVED_ALARM_VOLUME = "saved_alarm_volume"
        private const val KEY_SAVED_DND_FILTER = "saved_dnd_filter"

        private const val KEY_THEME_PALETTE = "theme_palette"
        private const val KEY_THEME_MODE = "theme_mode"
    }

    var isServiceEnabled: Boolean
        get() = prefs.getBoolean(KEY_SERVICE_ENABLED, false)
        set(value) = setCallPreference(KEY_SERVICE_ENABLED, value)

    var themePalette: AppPalette
        get() = AppPalette.fromStoredOrdinal(prefs.getInt(KEY_THEME_PALETTE, AppPalette.INDACO.ordinal))
        set(value) = prefs.edit().putInt(KEY_THEME_PALETTE, value.ordinal).apply()

    var themeMode: Int
        get() = prefs.getInt(KEY_THEME_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM).let { stored ->
            when (stored) {
                AppCompatDelegate.MODE_NIGHT_NO,
                AppCompatDelegate.MODE_NIGHT_YES,
                AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM -> stored
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
        }
        set(value) {
            val safeValue = when (value) {
                AppCompatDelegate.MODE_NIGHT_NO,
                AppCompatDelegate.MODE_NIGHT_YES,
                AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM -> value
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
            prefs.edit().putInt(KEY_THEME_MODE, safeValue).apply()
        }

    var volumePercent: Int
        get() = prefs.getInt(KEY_VOLUME_PERCENT, DEFAULT_VOLUME_PERCENT)
        set(value) = setCallPreference(KEY_VOLUME_PERCENT, value.coerceIn(MIN_VOLUME_PERCENT, MAX_VOLUME_PERCENT))

    var callAlertMode: CallAlertMode
        get() = CallAlertMode.parse(prefs.getString("call_alert_mode", null)).let {
            if (it == CallAlertMode.INHERIT) CallAlertMode.FIRST else it
        }
        set(value) = setCallPreference("call_alert_mode", value.name)

    var repeatCallWindowMinutes: Int
        get() = RepeatCallPolicy.windowMinutes(prefs.getInt("repeat_call_window_minutes", 5))
        set(value) = setCallPreference("repeat_call_window_minutes", RepeatCallPolicy.windowMinutes(value))

    var escalateCallVolume: Boolean
        get() = prefs.getBoolean("escalate_call_volume", false)
        set(value) = setCallPreference("escalate_call_volume", value)

    var callRampEnabled: Boolean
        get() = prefs.getBoolean(KEY_CALL_RAMP_ENABLED, false)
        set(value) = setCallPreference(KEY_CALL_RAMP_ENABLED, value)

    var callRamp: CallVolumeRamp
        get() = CallVolumeRampPolicy.normalize(
            prefs.getInt(KEY_CALL_RAMP_START, CallVolumeRampPolicy.DEFAULT_START_PERCENT),
            prefs.getInt(KEY_CALL_RAMP_END, CallVolumeRampPolicy.DEFAULT_END_PERCENT)
        )
        set(value) {
            val ramp = CallVolumeRampPolicy.normalize(value.startPercent, value.endPercent)
            setCallPreference(KEY_CALL_RAMP_START, ramp.startPercent)
            setCallPreference(KEY_CALL_RAMP_END, ramp.endPercent)
        }

    var callRampPromptPending: Boolean
        get() = prefs.getBoolean(KEY_CALL_RAMP_PROMPT, false)
        set(value) = prefs.edit().putBoolean(KEY_CALL_RAMP_PROMPT, value).apply()

    fun initCallRamp(defaultEnabled: Boolean) {
        if (prefs.contains(KEY_CALL_RAMP_ENABLED)) return
        val setup = CallVolumeRampPolicy.initialSetup(prefs.all.isNotEmpty(), defaultEnabled)
        prefs.edit().putBoolean(KEY_CALL_RAMP_ENABLED, setup.enabled)
            .putBoolean(KEY_CALL_RAMP_PROMPT, setup.prompt).apply()
    }

    fun registerChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    fun unregisterChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)

    var messageVolumePercent: Int
        get() = prefs.getInt(KEY_MESSAGE_VOLUME_PERCENT, DEFAULT_MESSAGE_VOLUME_PERCENT)
            .coerceIn(MIN_MESSAGE_VOLUME_PERCENT, MAX_VOLUME_PERCENT)
        set(value) = prefs.edit()
            .putInt(KEY_MESSAGE_VOLUME_PERCENT, value.coerceIn(MIN_MESSAGE_VOLUME_PERCENT, MAX_VOLUME_PERCENT))
            .apply()

    var messageSoundEnabled: Boolean
        get() = prefs.getBoolean(KEY_MESSAGE_SOUND_ENABLED, DEFAULT_MESSAGE_SOUND_ENABLED)
        set(value) = prefs.edit().putBoolean(KEY_MESSAGE_SOUND_ENABLED, value).apply()

    var messageSoundType: Int
        get() = prefs.getInt(KEY_MESSAGE_SOUND_TYPE, MESSAGE_SOUND_DEFAULT).let {
            if (it == MESSAGE_SOUND_CONTACT) MESSAGE_SOUND_CONTACT else MESSAGE_SOUND_DEFAULT
        }
        set(value) = prefs.edit()
            .putInt(KEY_MESSAGE_SOUND_TYPE, if (value == MESSAGE_SOUND_CONTACT) MESSAGE_SOUND_CONTACT else MESSAGE_SOUND_DEFAULT)
            .apply()

    var muteUntilTimestamp: Long
        get() = prefs.getLong(KEY_MUTE_UNTIL, 0L)
        set(value) = setCallPreference(KEY_MUTE_UNTIL, value)

    val isMuted: Boolean
        get() {
            val until = muteUntilTimestamp
            val muted = MutePolicy.isMuted(until, System.currentTimeMillis())
            if (!muted && until != 0L) {
                muteUntilTimestamp = 0L
            }
            return muted
        }

    var overrideSoundType: Int
        get() = prefs.getInt(KEY_OVERRIDE_SOUND_TYPE, SOUND_TYPE_RINGTONE)
        set(value) = prefs.edit().putInt(KEY_OVERRIDE_SOUND_TYPE, value).apply()

    fun getContacts(): List<VipContact> {
        val json = prefs.getString(KEY_CONTACTS, null) ?: return DEFAULT_CONTACTS
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                VipContact(
                    name = obj.getString("name"),
                    number = obj.getString("number"),
                    ringtoneEnabled = obj.optBoolean("ringtoneEnabled", true),
                    callAlertMode = CallAlertMode.parse(obj.optString("callAlertMode"), CallAlertMode.INHERIT)
                )
            }
        } catch (e: Exception) {
            DEFAULT_CONTACTS
        }
    }

    fun saveContacts(contacts: List<VipContact>) {
        val arr = JSONArray()
        contacts.forEach { c ->
            arr.put(JSONObject().apply {
                put("name", c.name)
                put("number", c.number)
                put("ringtoneEnabled", c.ringtoneEnabled)
                put("callAlertMode", c.callAlertMode.name)
            })
        }
        setCallPreference(KEY_CONTACTS, arr.toString())
    }

    fun getVipNumbers(): Set<String> {
        return getContacts().map { normalizeNumber(it.number) }.toSet()
    }

    fun findVipContact(incoming: String): VipContact? {
        if (PhoneUtils.normalize(incoming).isBlank()) return null
        return getContacts().find { contact -> PhoneUtils.matches(incoming, contact.number) }
    }

    fun normalizeNumber(number: String): String = PhoneUtils.normalize(number)

    fun getQuietRules(): List<QuietRule> {
        val json = prefs.getString(KEY_QUIET_RULES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                val daysArr = obj.getJSONArray("days")
                val days = (0 until daysArr.length()).map { daysArr.getInt(it) }.toSet()
                QuietRule(
                    days = days,
                    startHour = obj.getInt("startHour"),
                    startMinute = obj.getInt("startMinute"),
                    endHour = obj.getInt("endHour"),
                    endMinute = obj.getInt("endMinute")
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveQuietRules(rules: List<QuietRule>) {
        val arr = JSONArray()
        rules.forEach { r ->
            arr.put(JSONObject().apply {
                put("days", JSONArray(r.days.toList()))
                put("startHour", r.startHour)
                put("startMinute", r.startMinute)
                put("endHour", r.endHour)
                put("endMinute", r.endMinute)
            })
        }
        setCallPreference(KEY_QUIET_RULES, arr.toString())
    }

    fun isInQuietPeriod(): Boolean {
        val rules = getQuietRules()
        if (rules.isEmpty()) return false

        val cal = Calendar.getInstance()
        val currentDay = cal.get(Calendar.DAY_OF_WEEK)
        val currentTime = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return QuietHoursPolicy.isQuiet(rules, currentDay, currentTime)
    }

    var lastPermWarningMs: Long
        get() = prefs.getLong(KEY_LAST_PERM_WARNING, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_PERM_WARNING, value).apply()

    var autoRevokeWarningDismissed: Boolean
        get() = prefs.getBoolean(KEY_AUTO_REVOKE_WARNING_DISMISSED, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_REVOKE_WARNING_DISMISSED, value).apply()

    var overrideActive: Boolean
        get() = prefs.getBoolean(KEY_OVERRIDE_ACTIVE, false)
        set(value) = prefs.edit().putBoolean(KEY_OVERRIDE_ACTIVE, value).apply()

    var savedAlarmVolume: Int
        get() = prefs.getInt(KEY_SAVED_ALARM_VOLUME, 0)
        set(value) = prefs.edit().putInt(KEY_SAVED_ALARM_VOLUME, value).apply()

    var savedDndFilter: Int
        get() = prefs.getInt(KEY_SAVED_DND_FILTER, NotificationManager.INTERRUPTION_FILTER_ALL)
        set(value) = prefs.edit().putInt(KEY_SAVED_DND_FILTER, value).apply()

    /** Location sharing was removed on 31/12/2026: erase the positions, keys and history it left behind. */
    fun eraseLocationSharingData() {
        val leftovers = listOf("own_phone_number", "ntfy_server_url", "ntfy_auth_token", "user_passphrase",
            "passphrase_created_at", "location_logs", "pending_update_token").filter { prefs.contains(it) }
        if (leftovers.isNotEmpty()) prefs.edit().apply { leftovers.forEach { remove(it) } }.apply()
        listOf("sosring_unifiedpush", "sosring_replay", "sosring_p2p_notices", "sosring_peers", "sosring_live_budget")
            .forEach { appContext.deleteSharedPreferences(it) }
        appContext.deleteDatabase("sosring.db")
    }
}
