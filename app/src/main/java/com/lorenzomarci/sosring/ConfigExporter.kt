package com.lorenzomarci.sosring

import org.json.JSONArray
import org.json.JSONObject

data class AppConfig(
    val version: Int,
    val exportedAt: Long,
    val volumePercent: Int,
    val overrideSoundType: Int,
    val messageVolumePercent: Int,
    val messageSoundEnabled: Boolean,
    val messageSoundType: Int,
    val contacts: List<VipContact>,
    val callAlertMode: CallAlertMode = CallAlertMode.FIRST,
    val repeatCallWindowMinutes: Int = 5,
    val escalateCallVolume: Boolean = false,
    val callRampEnabled: Boolean? = null,
    val callRamp: CallVolumeRamp? = null
)

object ConfigExporter {

    private const val CURRENT_VERSION = 1

    fun buildConfig(
        volumePercent: Int,
        overrideSoundType: Int,
        messageVolumePercent: Int,
        messageSoundEnabled: Boolean,
        messageSoundType: Int,
        contacts: List<VipContact>,
        callAlertMode: CallAlertMode = CallAlertMode.FIRST,
        repeatCallWindowMinutes: Int = 5,
        escalateCallVolume: Boolean = false,
        callRampEnabled: Boolean? = null,
        callRamp: CallVolumeRamp? = null
    ): AppConfig = AppConfig(
        version = CURRENT_VERSION,
        exportedAt = System.currentTimeMillis(),
        volumePercent = volumePercent,
        overrideSoundType = overrideSoundType,
        messageVolumePercent = messageVolumePercent,
        messageSoundEnabled = messageSoundEnabled,
        messageSoundType = messageSoundType,
        contacts = contacts,
        callAlertMode = callAlertMode,
        repeatCallWindowMinutes = repeatCallWindowMinutes,
        escalateCallVolume = escalateCallVolume,
        callRampEnabled = callRampEnabled,
        callRamp = callRamp
    )

    fun export(config: AppConfig): String {
        val contactsArr = JSONArray()
        config.contacts.forEach { c ->
            contactsArr.put(JSONObject().apply {
                put("name", c.name)
                put("number", c.number)
                put("ringtoneEnabled", c.ringtoneEnabled)
                put("callAlertMode", c.callAlertMode.name)
                c.putNumbers(this)
            })
        }
        val root = JSONObject().apply {
            put("version", config.version)
            put("exportedAt", config.exportedAt)
            put("volumePercent", config.volumePercent)
            put("overrideSoundType", config.overrideSoundType)
            put("messageVolumePercent", config.messageVolumePercent)
            put("messageSoundEnabled", config.messageSoundEnabled)
            put("messageSoundType", config.messageSoundType)
            put("callAlertMode", config.callAlertMode.name)
            put("repeatCallWindowMinutes", config.repeatCallWindowMinutes)
            put("escalateCallVolume", config.escalateCallVolume)
            config.callRampEnabled?.let { put("callRampEnabled", it) }
            config.callRamp?.let {
                put("callRampStartPercent", it.startPercent)
                put("callRampEndPercent", it.endPercent)
            }
            put("contacts", contactsArr)
        }
        return root.toString(2)
    }

    fun import(json: String): AppConfig? {
        return try {
            val root = JSONObject(json)
            val version = root.optInt("version", CURRENT_VERSION)
            val exportedAt = root.optLong("exportedAt", 0L)
            val volumePercent = root.optInt("volumePercent", PrefsManager.DEFAULT_VOLUME_PERCENT)
            val overrideSoundType = root.optInt("overrideSoundType", PrefsManager.SOUND_TYPE_RINGTONE)
            val messageVolumePercent = root.optInt(
                "messageVolumePercent",
                PrefsManager.DEFAULT_MESSAGE_VOLUME_PERCENT
            )
            val messageSoundEnabled = root.optBoolean(
                "messageSoundEnabled",
                PrefsManager.DEFAULT_MESSAGE_SOUND_ENABLED
            )
            val messageSoundType = root.optInt("messageSoundType", PrefsManager.MESSAGE_SOUND_DEFAULT)

            val contactsArr = root.optJSONArray("contacts")
            val contacts = mutableListOf<VipContact>()
            if (contactsArr != null) {
                for (i in 0 until contactsArr.length()) {
                    val obj = contactsArr.getJSONObject(i)
                    contacts.add(VipContact(
                        name = obj.optString("name", ""),
                        number = obj.optString("number", ""),
                        ringtoneEnabled = obj.optBoolean("ringtoneEnabled", true),
                        callAlertMode = CallAlertMode.parse(obj.optString("callAlertMode"), CallAlertMode.INHERIT),
                        moreNumbers = VipContact.moreNumbers(obj)
                    ))
                }
            }

            AppConfig(
                version = version,
                exportedAt = exportedAt,
                volumePercent = volumePercent,
                overrideSoundType = overrideSoundType,
                messageVolumePercent = messageVolumePercent,
                messageSoundEnabled = messageSoundEnabled,
                messageSoundType = messageSoundType,
                contacts = contacts,
                callAlertMode = CallAlertMode.parse(root.optString("callAlertMode")).let {
                    if (it == CallAlertMode.INHERIT) CallAlertMode.FIRST else it
                },
                repeatCallWindowMinutes = RepeatCallPolicy.windowMinutes(root.optInt("repeatCallWindowMinutes", 5)),
                escalateCallVolume = root.optBoolean("escalateCallVolume", false),
                callRampEnabled = if (root.has("callRampEnabled")) root.optBoolean("callRampEnabled") else null,
                callRamp = if (root.has("callRampEnabled")) CallVolumeRampPolicy.normalize(
                    root.optInt("callRampStartPercent", CallVolumeRampPolicy.DEFAULT_START_PERCENT),
                    root.optInt("callRampEndPercent", CallVolumeRampPolicy.DEFAULT_END_PERCENT)
                ) else null
            )
        } catch (e: Exception) {
            null
        }
    }
}
