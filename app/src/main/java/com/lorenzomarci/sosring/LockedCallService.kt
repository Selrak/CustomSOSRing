package com.lorenzomarci.sosring

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.telephony.TelephonyManager
import android.util.Log
import java.security.MessageDigest

/**
 * VIP call alerts between a reboot and the first unlock (direct boot). The normal service cannot
 * run then: its settings, ringtone and contacts live in credential-encrypted storage. This one
 * reads the device-protected snapshot, plays a sound bundled with the app, and stops at unlock,
 * when BOOT_COMPLETED starts the normal service.
 */
class LockedCallService : Service() {
    private lateinit var audioManager: AudioManager
    private lateinit var notificationManager: NotificationManager
    private var config: LockedBootConfig? = null
    private val tracker = RepeatCallTracker()
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var overriding = false
    private var savedAlarmVolume = 0
    private var savedDndFilter = NotificationManager.INTERRUPTION_FILTER_ALL
    private var stopAfterCall = false
    private var callEvent: LogEvent? = null
    private var callNumber: String? = null

    /** Written once the phone is unlocked. */
    private fun logCall(event: LogEvent) {
        callEvent = event
        EventLog.add(this, event, listOfNotNull(callNumber))
    }

    private fun logRinging(number: String?, isVip: Boolean, rang: Boolean) {
        if (callEvent != null) return // The same call, announced again.
        callNumber = number
        val now = System.currentTimeMillis()
        logCall(LogEvent(now, EventKind.CALL, "call:$now", hidden = number.isNullOrBlank(), vip = isVip,
            rings = rang, vibrates = rang, why = EventReason.LOCKED, count = if (isVip) tracker.attempt else null))
    }

    private val phoneReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!intent.hasExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)) return
            val cfg = config ?: return
            when (intent.getStringExtra(TelephonyManager.EXTRA_STATE)) {
                TelephonyManager.EXTRA_STATE_RINGING -> {
                    val match = DirectBootSnapshot.match(cfg, intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER))
                    val key = match?.first?.number?.let(::hash)
                    val decision = tracker.onRinging(key, true, SystemClock.elapsedRealtime(),
                        cfg.windowMinutes * 60_000L, match?.second ?: cfg.mode, cfg.volumePercent, false)
                    Log.d(TAG, "Locked boot: RINGING, vip=${match != null}, ring=${decision?.shouldRing}")
                    if (decision?.shouldRing == true) startAlert(decision.volumePercent, match?.first?.number)
                    logRinging(intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER), match != null, decision?.shouldRing == true)
                }
                TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                    tracker.onAnswered()
                    stopSoundAndVibration()
                    callEvent?.takeIf { it.ending == null }?.let { logCall(it.copy(ending = CallEnding.ANSWERED)) }
                }
                TelephonyManager.EXTRA_STATE_IDLE -> {
                    tracker.onIdle(SystemClock.elapsedRealtime())
                    restore()
                    callEvent?.takeIf { it.ending == null }?.let { logCall(it.copy(ending = CallEnding.UNANSWERED)) }
                    callEvent = null
                    if (stopAfterCall) stopSelf()
                }
            }
        }
    }

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            Log.i(TAG, "Locked boot: user unlocked, handing over to the normal service.")
            if (overriding) stopAfterCall = true else stopSelf()
        }
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        config = DirectBootSnapshot.load(this)
        notificationManager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.locked_boot_channel), NotificationManager.IMPORTANCE_LOW)
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.locked_boot_title))
            .setContentText(getString(R.string.locked_boot_text))
            .setSmallIcon(R.drawable.ic_notification_sos)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        registerReceiver(phoneReceiver, IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED))
        registerReceiver(unlockReceiver, IntentFilter(Intent.ACTION_USER_UNLOCKED))
        Log.i(TAG, "Locked boot service started: VIPs=${config?.vips?.size ?: 0}, mode=${config?.mode}")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // The unlock broadcast may have come before this service listened for it (PIN typed right
        // after boot, or a sticky restart): the normal service then takes over.
        if (getSystemService(android.os.UserManager::class.java).isUserUnlocked && !overriding) {
            Log.i(TAG, "Locked boot: already unlocked, stopping.")
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        restore()
        runCatching { unregisterReceiver(phoneReceiver) }
        runCatching { unregisterReceiver(unlockReceiver) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startAlert(volumePercent: Int, vipNumber: String?) {
        if (overriding) return
        overriding = true
        savedAlarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        savedDndFilter = notificationManager.currentInterruptionFilter
        try {
            if (notificationManager.isNotificationPolicyAccessGranted) {
                notificationManager.setInterruptionFilter(DndRestorePolicy.IMPOSED_FILTER)
            }
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM,
                AlertVolumePolicy.targetStreamVolume(max, volumePercent), 0)
            var copy = RingtoneCache.fileFor(this, vipNumber)
            player = copy?.let { file ->
                runCatching { startPlayer { java.io.FileInputStream(file).use { fd -> setDataSource(fd.fd) } } }
                    .onFailure { Log.w(TAG, "Locked boot: ringtone copy unreadable, using the bundled sound: ${it.message}") }
                    .getOrNull()
            } ?: startPlayer {
                copy = null
                resources.openRawResourceFd(R.raw.locked_alert).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            }
            startVibration()
            Log.i(TAG, "Locked boot: alert started (${copy?.name?.substringBefore('_') ?: "bundled sound"}, alarm stream).")
        } catch (e: Exception) {
            Log.e(TAG, "Locked boot: alert failed: ${e.message}")
        }
    }

    private fun startPlayer(source: MediaPlayer.() -> Unit): MediaPlayer = MediaPlayer().apply {
        try {
            source()
            setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            isLooping = true
            prepare()
            start()
        } catch (e: Exception) {
            release()
            throw e
        }
    }

    private fun startVibration() {
        val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION") getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator = v
        val effect = if (v.hasAmplitudeControl()) VibrationEffect.createWaveform(
            AlertVibrationPolicy.timings, AlertVibrationPolicy.amplitudes, AlertVibrationPolicy.REPEAT_FROM)
        else VibrationEffect.createWaveform(AlertVibrationPolicy.timings, AlertVibrationPolicy.REPEAT_FROM)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }

    private fun stopSoundAndVibration() {
        runCatching { player?.stop(); player?.release() }
        player = null
        vibrator?.cancel()
        vibrator = null
    }

    private fun restore() {
        if (!overriding) return
        stopSoundAndVibration()
        runCatching {
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, savedAlarmVolume, 0)
            if (notificationManager.isNotificationPolicyAccessGranted &&
                DndRestorePolicy.shouldRestore(notificationManager.currentInterruptionFilter)) {
                notificationManager.setInterruptionFilter(savedDndFilter)
            }
        }
        overriding = false
        Log.i(TAG, "Locked boot: state restored.")
    }

    private fun hash(number: String) = MessageDigest.getInstance("SHA-256")
        .digest(PhoneUtils.normalize(number).toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        private const val TAG = "SOSRing"
        private const val CHANNEL_ID = "sosring_locked_boot"
        private const val NOTIFICATION_ID = 41

        fun start(context: Context) {
            context.startForegroundService(Intent(context, LockedCallService::class.java))
        }
    }
}
