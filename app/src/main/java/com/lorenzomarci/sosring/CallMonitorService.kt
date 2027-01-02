package com.lorenzomarci.sosring

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.IBinder
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.content.pm.ServiceInfo
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class CallMonitorService : Service() {

    companion object {
        private const val TAG = "SOSRing"
        private const val CHANNEL_ID = "sosring_channel"
        private const val NOTIFICATION_ID = 1
        private const val OVERRIDE_CHANNEL_ID = "sosring_override"
        private const val OVERRIDE_NOTIFICATION_ID = 2
        private const val PERM_WARNING_NOTIFICATION_ID = 5
        private const val STOPPED_NOTIFICATION_ID = 6
        private const val UNKNOWN_CALL_NOTIFICATION_ID = 7
        private const val ACTION_MESSAGE_ALERT = "com.lorenzomarci.sosring.MESSAGE_VIP_ALERT"
        private const val EXTRA_VIP_NUMBER = "vip_number"
        private const val MESSAGE_ALERT_TIMEOUT_MS = 15_000L
        private const val ALERT_GATE_CHECK_MS = 1_000L
        private const val OVERRIDE_VOLUME_POLL_MS = 250L
        private const val ACTION_TOGGLE_OVERRIDE_SILENCE = "com.lorenzomarci.sosring.TOGGLE_OVERRIDE_SILENCE"

        fun start(context: Context) {
            launch(context, Intent(context, CallMonitorService::class.java))
        }

        /** After a restart of the phone or an update: starts the monitoring if it should be running. */
        fun restore(context: Context, cause: String) {
            if (!ServiceRestorePolicy.shouldStart(PrefsManager(context).monitoringSetUp, instance != null)) return
            Log.i(TAG, "Monitoring not running, starting it ($cause)")
            start(context)
        }

        /** Android may refuse a start from the background: the user is told, and the app does not crash. */
        private fun launch(context: Context, intent: Intent) {
            try {
                context.startForegroundService(intent)
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Monitoring start refused: ${e.javaClass.simpleName}")
                EventLog.add(context, LogEvent(System.currentTimeMillis(), EventKind.MONITORING_REFUSED))
                warnStopped(context)
            }
        }

        private fun warnStopped(context: Context) {
            createNotificationChannels(context)
            val open = PendingIntent.getActivity(context, STOPPED_NOTIFICATION_ID,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val text = context.getString(R.string.stopped_notif_text)
            context.getSystemService(NotificationManager::class.java).notify(STOPPED_NOTIFICATION_ID,
                NotificationCompat.Builder(context, OVERRIDE_CHANNEL_ID)
                    .setContentTitle(context.getString(R.string.perm_revoked_notif_title))
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setSmallIcon(R.drawable.ic_notification_sos)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setContentIntent(open)
                    .setOnlyAlertOnce(true)
                    .build())
        }

        private fun createNotificationChannels(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_service_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notif_service_channel_desc)
            }

            val overrideChannel = NotificationChannel(
                OVERRIDE_CHANNEL_ID,
                context.getString(R.string.notif_override_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notif_override_channel_desc)
            }

            manager.createNotificationChannel(serviceChannel)
            manager.createNotificationChannel(overrideChannel)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CallMonitorService::class.java))
        }

        fun playMessageAlert(context: Context, number: String) {
            instance?.let {
                it.overrideMessageAlert(number)
                return
            }
            val intent = Intent(context, CallMonitorService::class.java).apply {
                action = ACTION_MESSAGE_ALERT
                putExtra(EXTRA_VIP_NUMBER, number)
            }
            launch(context, intent)
        }

        /**
         * Moderate alert for a temporary authorization's message (lot 4): one notification sound at
         * [volumePercent] with a short vibration, or the vibration alone. Never the emergency maximum.
         * Returns what was played, or what was asked if the monitoring first has to start.
         */
        fun playTemporaryMessageAlert(context: Context, volumePercent: Int, alert: TemporaryMessageAlert, reminder: Boolean = false): AlertOutcome {
            instance?.let { return it.overrideTemporaryMessageAlert(volumePercent, alert, reminder) }
            launch(context, Intent(context, CallMonitorService::class.java).apply {
                action = ACTION_TEMPORARY_MESSAGE_ALERT
                putExtra(EXTRA_VOLUME_PERCENT, volumePercent)
                putExtra(EXTRA_ALERT, alert.name)
                putExtra(EXTRA_REMINDER, reminder)
            })
            return AlertOutcome(alert.rings, alert.vibrates)
        }

        /** Normal (not maximum) ringing for calls under a temporary authorization. */
        private const val TEMPORARY_CALL_VOLUME_PERCENT = 50
        private const val ACTION_TEMPORARY_MESSAGE_ALERT = "fr.selrak.appelsurgents.TEMPORARY_MESSAGE_ALERT"
        private const val EXTRA_VOLUME_PERCENT = "volume_percent"
        private const val EXTRA_ALERT = "alert"
        private const val EXTRA_REMINDER = "reminder"

        private var instance: CallMonitorService? = null
        fun getInstance(): CallMonitorService? = instance
    }

    private lateinit var prefs: PrefsManager
    private lateinit var audioManager: AudioManager
    private lateinit var notificationManager: NotificationManager
    private lateinit var repeatCalls: RepeatCallStore
    private val callPreferencesListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key in setOf("vip_contacts", "call_alert_mode", "repeat_call_window_minutes", "escalate_call_volume", "volume_percent",
                PrefsManager.KEY_CALL_RAMP_ENABLED, PrefsManager.KEY_CALL_RAMP_START, PrefsManager.KEY_CALL_RAMP_END)) {
            repeatCalls.reset()
            if (key == "vip_contacts") RingtoneCache.refreshAsync(this, prefs)
        }
        if (key == PrefsManager.KEY_MUTE_UNTIL && prefs.isPaused) suspendTemporaryAlert()
    }

    // Keeps the locked-boot copy of the default ringtone in step with the user's choice.
    private val ringtoneObserver = object : android.database.ContentObserver(
        android.os.Handler(android.os.Looper.getMainLooper())
    ) {
        override fun onChange(selfChange: Boolean) = RingtoneCache.refreshAsync(this@CallMonitorService, prefs)
    }

    private var isOverriding = false
    private var overrideKind: OverrideKind? = null
    private var overrideFromVip = true
    private var savedAlarmVolume = 0
    private var savedDndFilter = NotificationManager.INTERRUPTION_FILTER_ALL
    private val overrideHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var overrideSilenced = false
    private var overrideGain = 1f
    private var overrideVolumeMonitor: Runnable? = null

    private var currentRingingNumber: String? = null

    /** Ringing without a number: a hidden caller, or a WhatsApp call whose notification says who it is. */
    private var numberlessRing = false
    private var appCaller: AppCaller? = null
    /** The WhatsApp group that is calling, if it is one. */
    private var groupCall: Discussion? = null
    /** Another app (Telegram...) is calling: not an unidentified WhatsApp call. */
    private var otherAppCallAt = Long.MIN_VALUE / 2
    private val callerWait = android.os.Handler(android.os.Looper.getMainLooper())

    /** Who is on the phone: kept until the next call, unlike [appCaller]. */
    private var lastCaller: AppCaller? = null

    /** No name: an ordinary call is recognised by its number, and two people may have the same name. */
    private fun personAt(number: String) = AppCaller(null, PersonNumbers.of(this, number))

    private fun alertFor(number: String?, caller: AppCaller?) {
        lastCaller = caller
        // The number itself first; then the other numbers on the card of the person it belongs to.
        val vipContact = if (caller != null) AppCallPolicy.vip(caller, prefs.getContacts())
            else number?.let { findVipContact(it) ?: AppCallPolicy.vip(personAt(it), prefs.getContacts()) }
        val decision = repeatCalls.onRinging(vipContact)
        val outcome = if (decision?.shouldRing == true && vipContact != null) {
            overrideAudio(vipContact.number, decision)
        } else {
            // Lot 4: a temporary authorization may let this call through, moderately.
            // No number: hidden caller, only an "everyone" access covers it.
            startTemporaryCallAlert(number, caller)
        }
        logRinging(number, caller, vipContact, outcome)
    }

    // The event log. A call is written when it rings, then again, under the same id, when more is known.
    private var callEvent: LogEvent? = null
    private var callNumber: String? = null
    /** Those of the caller, for the name in the log: the line is written again when the call ends. */
    private var callNumbers: Collection<String> = emptyList()
    private var inCall = false
    /** Rang during another call: Android does not tell what became of it. */
    private var callWaiting = false

    private fun logRinging(number: String?, caller: AppCaller?, vip: VipContact?, outcome: AlertOutcome) {
        val now = System.currentTimeMillis()
        val before = callEvent?.takeIf { it.ending == null && (caller != null || callNumber == number) }
        val count = vip?.let { repeatCalls.attempt }
        val event = LogEvent(now, EventKind.CALL, before?.id ?: "call:$now", who = vip?.name ?: caller?.name,
            hidden = number.isNullOrBlank() && caller == null, vip = vip != null, app = if (caller != null) MessageApp.WHATSAPP else null, count = count)
        // For a VIP, the number of the call says why it stays silent.
        val why = if (vip == null || outcome.why != EventReason.NO_ACCESS) outcome.why else EventReason.IN_CALL.takeIf { count == null }
        if (before == null) callWaiting = inCall
        callNumber = number
        logCall(EventLogPolicy.sameCall(before, event.with(outcome.copy(why = why))), caller?.numbers ?: listOfNotNull(number))
    }

    private fun logCall(event: LogEvent, numbers: Collection<String> = callNumbers) {
        callEvent = event
        callNumbers = numbers
        EventLog.add(this, event, numbers)
    }

    private fun logCallEnding(ending: CallEnding) {
        callEvent?.takeIf { it.ending == null && !callWaiting }?.let { logCall(it.copy(ending = ending)) }
    }

    /** A call without a number that comes from an app, but not from a person on WhatsApp. */
    private fun logOtherAppCall() {
        callEvent?.takeIf { numberlessRing && appCaller == null && !isOrdinaryCall() }?.let { logCall(it.copy(kind = EventKind.OTHER_APP_CALL)) }
    }

    /** WhatsApp shows an incoming call. It can come before or after Android's own ringing signal. */
    fun onAppCallRinging(caller: AppCaller) {
        if (appCaller != null) return // Posted twice for one call.
        appCaller = caller
        callerWait.removeCallbacksAndMessages(null)
        prefs.unknownAppCall = false
        notificationManager.cancel(UNKNOWN_CALL_NOTIFICATION_ID)
        Log.i(TAG, "WhatsApp call: number known=${caller.numbers.isNotEmpty()}, ringing=$numberlessRing")
        if (!numberlessRing) return
        // An "everyone" access may already alert: now that the caller is known, decide again.
        suspendTemporaryAlert()
        alertFor(null, caller)
    }

    /** Like a call of one person, except that no VIP is concerned and that "everyone" does not cover it. */
    fun onGroupCallRinging(group: Discussion) {
        if (groupCall != null) return
        groupCall = group
        callerWait.removeCallbacksAndMessages(null)
        Log.i(TAG, "WhatsApp group call, ringing=$numberlessRing")
        if (!numberlessRing) return
        suspendTemporaryAlert()
        alertForGroup(group)
    }

    private fun alertForGroup(group: Discussion) {
        repeatCalls.onRinging(null)
        val store = TemporaryAuthorizationStore(this)
        val now = System.currentTimeMillis()
        val list = store.resolved().filter { it.discussions.covers(group) }
        val outcome = DiscussionPolicy.callAccess(list, now, group, store.nightHours)?.let { startTemporaryCallAlert(it, "") }
            ?: AlertOutcome(why = EventLogPolicy.whyNoCall(list, now) { true })
        val before = callEvent?.takeIf { it.ending == null }
        if (before == null) callWaiting = inCall
        callNumber = null
        logCall(LogEvent(before?.at ?: now, EventKind.CALL, before?.id ?: "call:$now", app = MessageApp.WHATSAPP, group = group.name).with(outcome), emptyList())
    }

    fun onOtherAppCall() {
        otherAppCallAt = SystemClock.elapsedRealtime()
        callerWait.removeCallbacksAndMessages(null)
        logOtherAppCall()
    }

    /** Still ringing, and no notification said who calls. */
    private fun onCallerUnknown() {
        val otherApp = SystemClock.elapsedRealtime() - otherAppCallAt < 2 * AppCallPolicy.WAIT_FOR_CALLER_MS
        if (otherApp) logOtherAppCall()
        if (!numberlessRing || appCaller != null || otherApp || isOrdinaryCall()) return
        Log.w(TAG, "App call without a known caller")
        callEvent?.let { logCall(it.copy(app = MessageApp.WHATSAPP)) }
        if (!prefs.unknownAppCall && prefs.getContacts().isNotEmpty()) warnUnknownCaller()
        if (isOverriding || temporaryCallVibration) return // An "everyone" access already alerts.
        val store = TemporaryAuthorizationStore(this)
        val access = AppCallPolicy.unknownCallAccess(store.all(), System.currentTimeMillis(), store.nightHours) ?: return
        val outcome = startTemporaryCallAlert(access, "")
        callEvent?.let { logCall(it.with(outcome)) }
    }

    /** True for a call of the phone network: here, one with a hidden number. */
    @Suppress("MissingPermission")
    private fun isOrdinaryCall(): Boolean = try {
        (getSystemService(Context.TELECOM_SERVICE) as android.telecom.TelecomManager).isInManagedCall
    } catch (e: SecurityException) {
        true
    }

    private fun warnUnknownCaller() {
        prefs.unknownAppCall = true
        val text = getString(R.string.notice_unknown_call)
        notificationManager.notify(UNKNOWN_CALL_NOTIFICATION_ID, NotificationCompat.Builder(this, OVERRIDE_CHANNEL_ID)
            .setContentTitle(getString(R.string.perm_revoked_notif_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSmallIcon(R.drawable.ic_notification_sos)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(PendingIntent.getActivity(this, UNKNOWN_CALL_NOTIFICATION_ID,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true)
            .build())
    }

    /** Answered, refused or missed. Android's signal follows and restores the audio state. */
    fun onAppCallStoppedRinging() {
        if (appCaller == null && groupCall == null) return
        appCaller = null
        groupCall = null
        if (!numberlessRing) return
        stopTemporaryCallVibration()
        if (isOverriding && overrideKind == OverrideKind.CALL) stopRingtoneAndVibration()
    }

    /** The notification of the ringing call to WhatsApp's inactive account. Android announces no such call. */
    private var inactiveAccountCall: String? = null
    /** Notifications still shown: an update of one is never a new call, even once its alert is over. */
    private val inactiveAccountShown = mutableSetOf<String>()
    private val inactiveAccountEnd = android.os.Handler(android.os.Looper.getMainLooper())

    fun onInactiveAccountRinging(notificationKey: String, caller: AppCaller) {
        if (!inactiveAccountShown.add(notificationKey)) return
        // The notification of a call can still be there when the same person calls again.
        endInactiveAccountCall()
        if (repeatCalls.busy || !isCallStateIdle()) {
            val now = System.currentTimeMillis()
            val vip = AppCallPolicy.vip(caller, prefs.getContacts())
            EventLog.add(this, LogEvent(now, EventKind.CALL, "call:$now", who = vip?.name ?: caller.name, vip = vip != null,
                app = MessageApp.WHATSAPP, why = EventReason.IN_CALL), caller.numbers)
            return
        }
        Log.i(TAG, "WhatsApp call to the inactive account: number known=${caller.numbers.isNotEmpty()}, name known=${caller.name != null}")
        if (isOverriding && overrideKind == OverrideKind.MESSAGE) restoreAudio()
        inactiveAccountCall = notificationKey
        inactiveAccountEnd.postDelayed(::endInactiveAccountCall, AppCallPolicy.INACTIVE_ACCOUNT_MAX_MS)
        alertFor(null, caller)
    }

    fun onNotificationGone(notificationKey: String) {
        inactiveAccountShown.remove(notificationKey)
        if (notificationKey == inactiveAccountCall) endInactiveAccountCall()
    }

    /** Over, or another call takes its place. Whether it was answered is unknown. */
    private fun endInactiveAccountCall() {
        if (inactiveAccountCall == null) return
        inactiveAccountCall = null
        inactiveAccountEnd.removeCallbacksAndMessages(null)
        callEvent = null
        stopTemporaryCallVibration()
        repeatCalls.onNotifiedCallOver()
        if (isOverriding && overrideKind == OverrideKind.CALL) {
            Log.i(TAG, "Call to the inactive account over. Restoring audio.")
            restoreAudio()
        }
    }

    private val phoneReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
            // Android sends a second, numberless broadcast. Its delivery order is unspecified.
            if (!intent.hasExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)) return

            val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
            val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)

            val numberHash = number?.let {
                java.security.MessageDigest.getInstance("SHA-256")
                    .digest(it.toByteArray())
                    .joinToString("") { "%02x".format(it) }
                    .take(8)
            }
            Log.d(TAG, "Phone state: $state, hash: $numberHash")
            // A call Android announces goes first, and is a call of its own.
            if (state != TelephonyManager.EXTRA_STATE_IDLE) endInactiveAccountCall()

            when (state) {
                TelephonyManager.EXTRA_STATE_RINGING -> {
                    this@CallMonitorService.warnIfCriticalPermsMissing()
                    if (isOverriding && overrideKind == OverrideKind.MESSAGE) restoreAudio()
                    numberlessRing = number.isNullOrBlank()
                    val group = groupCall.takeIf { numberlessRing }
                    if (group != null) alertForGroup(group) else alertFor(number, appCaller.takeIf { numberlessRing })
                    callerWait.removeCallbacksAndMessages(null)
                    // Not once the caller is known: the notification can go just before Android's own signal.
                    if (numberlessRing && appCaller == null && group == null) callerWait.postDelayed(::onCallerUnknown, AppCallPolicy.WAIT_FOR_CALLER_MS)
                }
                TelephonyManager.EXTRA_STATE_IDLE -> {
                    logCallEnding(CallEnding.UNANSWERED)
                    callEvent = null
                    inCall = false
                    numberlessRing = false
                    appCaller = null
                    groupCall = null
                    callerWait.removeCallbacksAndMessages(null)
                    stopTemporaryCallVibration()
                    repeatCalls.onIdle()
                    if (isOverriding && overrideKind == OverrideKind.CALL) {
                        Log.i(TAG, "Call ended. Restoring audio.")
                        restoreAudio()
                    }
                }
                TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                    // Talking to the person is as good as reading the message.
                    callEvent?.takeIf { it.ending == null && !callWaiting && it.group == null }?.let {
                        TemporaryEscalation.onAnswered(this@CallMonitorService) { lastCaller ?: callNumber?.takeIf(String::isNotBlank)?.let(::personAt) }
                    }
                    logCallEnding(CallEnding.ANSWERED)
                    inCall = true
                    numberlessRing = false
                    callerWait.removeCallbacksAndMessages(null)
                    stopTemporaryCallVibration()
                    repeatCalls.onAnswered()
                    if (isOverriding && overrideKind == OverrideKind.MESSAGE) restoreAudio()
                    // Call answered — stop ringtone/vibration, restore audio on IDLE
                    if (isOverriding && overrideKind == OverrideKind.CALL) {
                        Log.i(TAG, "Call answered. Stopping ringtone.")
                        stopRingtoneAndVibration()
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = PrefsManager(this)
        // Settings saved before this version have no locked-boot copy yet; also refresh the
        // ringtone copies (this runs at each start, including the first unlock after a reboot).
        DirectBootSnapshot.save(this, prefs)
        RingtoneCache.refreshAsync(this, prefs)
        contentResolver.registerContentObserver(
            android.provider.Settings.System.getUriFor(android.provider.Settings.System.RINGTONE), false, ringtoneObserver
        )
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        repeatCalls = RepeatCallStore(this, prefs, !isCallStateIdle())
        prefs.registerChangeListener(callPreferencesListener)

        restoreStaleOverrideState()

        createNotificationChannels(this)
        notificationManager.cancel(STOPPED_NOTIFICATION_ID)
        startForeground(NOTIFICATION_ID, MonitoringNotification.build(this, CHANNEL_ID),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)

        val filter = IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
        registerReceiver(phoneReceiver, filter)

        // A call can end between the initial state snapshot and receiver registration.
        if (repeatCalls.busy && isCallStateIdle()) repeatCalls.onIdle()

        if (isOverriding && isCallStateIdle()) {
            Log.i(TAG, "Call went idle before receiver registration; restoring audio.")
            restoreAudio()
        }

        refreshNotification()   // plans the next change

        EventLog.add(this, LogEvent(System.currentTimeMillis(), EventKind.MONITORING_STARTED))
        Log.i(TAG, "Service started. Monitoring ${prefs.getVipNumbers().size} VIP numbers.")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_MESSAGE_ALERT ->
                intent.getStringExtra(EXTRA_VIP_NUMBER)?.let(::overrideMessageAlert)
            ACTION_TOGGLE_OVERRIDE_SILENCE -> toggleOverrideSilence()
            ACTION_TEMPORARY_MESSAGE_ALERT -> overrideTemporaryMessageAlert(
                intent.getIntExtra(EXTRA_VOLUME_PERCENT, EscalationPlan.FIRST_VOLUME_PERCENT),
                TemporaryMessageAlert.parse(intent.getStringExtra(EXTRA_ALERT)),
                intent.getBooleanExtra(EXTRA_REMINDER, false)
            )
        }
        return START_STICKY
    }

    override fun onDestroy() {
        prefs.unregisterChangeListener(callPreferencesListener)
        contentResolver.unregisterContentObserver(ringtoneObserver)
        overrideHandler.removeCallbacksAndMessages(null)
        callerWait.removeCallbacksAndMessages(null)
        inactiveAccountEnd.removeCallbacksAndMessages(null)
        actionsTimer.removeCallbacksAndMessages(null)
        stopRingtoneAndVibration()
        if (isOverriding) restoreAudio()
        unregisterReceiver(phoneReceiver)
        EventLog.add(this, LogEvent(System.currentTimeMillis(), EventKind.MONITORING_STOPPED))
        Log.i(TAG, "Service stopped.")
        instance = null
        currentRingingNumber = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun restoreStaleOverrideState() {
        val persistedOverriding = prefs.overrideActive
        if (!persistedOverriding) return

        savedAlarmVolume = prefs.savedAlarmVolume
        savedDndFilter = prefs.savedDndFilter
        isOverriding = true
        overrideKind = OverrideKind.CALL

        if (OverrideStatePolicy.shouldRestoreOnStart(persistedOverriding, isCallStateIdle())) {
            Log.i(TAG, "Self-healing stale override state after process restart.")
            restoreAudio()
        } else {
            Log.i(TAG, "Call still active after process restart; deferring restore of stale override state.")
        }
    }

    @Suppress("DEPRECATION")
    private fun isCallStateIdle(): Boolean {
        return try {
            val telephonyManager = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
            telephonyManager.callState == TelephonyManager.CALL_STATE_IDLE
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot read call state: ${e.message}")
            false
        }
    }

    private fun warnIfCriticalPermsMissing() {
        val callLogOk = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
        val phoneStateOk = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        val dndOk = notificationManager.isNotificationPolicyAccessGranted
        val missing = PermissionHealth.criticalMissing(callLogOk, phoneStateOk, dndOk)
        if (missing.isEmpty()) return
        val now = System.currentTimeMillis()
        if (!WarnThrottle.shouldWarn(prefs.lastPermWarningMs, now)) return
        prefs.lastPermWarningMs = now
        EventLog.add(this, LogEvent(now, EventKind.PERMISSION_MISSING))
        val openIntent = PendingIntent.getActivity(
            this, PERM_WARNING_NOTIFICATION_ID,
            Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, OVERRIDE_CHANNEL_ID)
            .setContentTitle(getString(R.string.perm_revoked_notif_title))
            .setContentText(getString(R.string.perm_revoked_notif_text))
            .setSmallIcon(R.drawable.ic_notification_sos)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        try {
            notificationManager.notify(PERM_WARNING_NOTIFICATION_ID, notif)
        } catch (e: SecurityException) {
            Log.e(TAG, "Cannot post permission warning: ${e.message}")
        }
    }

    private fun findVipContact(incoming: String): VipContact? {
        return prefs.findVipContact(incoming)
    }

    @Suppress("DEPRECATION")
    private fun overrideAudio(number: String, decision: CallAlertDecision): AlertOutcome {
        val ramp = prefs.callRamp.takeIf { prefs.callRampEnabled }
        beginAudioOverride(number, OverrideKind.CALL, ramp?.endPercent ?: decision.volumePercent)?.let { return AlertOutcome(why = it) }

        startOverrideSound(ramp?.let(::buildRampCurve))
        startOverrideVolumeMonitor()

        // Start vibration
        startVibration()
        restartVibration = { startVibration() }
        notificationManager.notify(OVERRIDE_NOTIFICATION_ID, buildOverrideNotification())
        return AlertOutcome(rang = true, vibrated = true)
    }

    private var temporaryCallVibration = false
    /** When the user brings back the sound of an alert they had silenced. */
    private var restartVibration: () -> Unit = {}

    /** Ring and vibrate normally, or vibrate only, for a call covered by a temporary authorization. */
    private fun startTemporaryCallAlert(number: String?, caller: AppCaller?): AlertOutcome {
        val store = TemporaryAuthorizationStore(this)
        val now = System.currentTimeMillis()
        val list = store.all()
        val covers: (TemporaryAuthorization) -> Boolean =
            (caller ?: number?.takeIf { it.isNotBlank() }?.let(::personAt))?.let { AppCallPolicy.covers(it, list, now, store.nightHours) }
                ?: { a -> a.covers(number) }
        val access = TemporaryAuthorizationPolicy.callAccess(list, now, store.nightHours, covers = covers)
            ?: return AlertOutcome(why = EventLogPolicy.whyNoCall(list, now, covers))
        return startTemporaryCallAlert(access, number ?: caller?.numbers?.firstOrNull().orEmpty())
    }

    private fun startTemporaryCallAlert(access: TemporaryAuthorization, number: String): AlertOutcome {
        val mode = access.callMode
        if (!PausePolicy.allowsAlert(fromVip = false, paused = prefs.isPaused)) return AlertOutcome(why = EventReason.PAUSED, access = access)
        when (mode) {
            TemporaryCallMode.RING_AND_VIBRATE, TemporaryCallMode.RING_ONLY -> {
                beginAudioOverride(number, OverrideKind.CALL, TEMPORARY_CALL_VOLUME_PERCENT, fromVip = false)
                    ?.let { return AlertOutcome(why = it, access = access) }
                startOverrideSound(null)
                startOverrideVolumeMonitor()
                if (mode.vibrates) startVibration(strong = false)
                restartVibration = { if (mode.vibrates) startVibration(strong = false) }
                notificationManager.notify(OVERRIDE_NOTIFICATION_ID, buildOverrideNotification())
                Log.i(TAG, "Temporary authorization call: $mode at $TEMPORARY_CALL_VOLUME_PERCENT%")
            }
            TemporaryCallMode.VIBRATE_ONLY -> {
                startVibration(strong = false)
                temporaryCallVibration = true
                Log.i(TAG, "Temporary authorization call: vibrate only")
            }
            TemporaryCallMode.NONE -> Unit
        }
        return AlertOutcome(mode.rings, mode.vibrates, access = access)
    }

    private fun stopTemporaryCallVibration() {
        if (!temporaryCallVibration) return
        temporaryCallVibration = false
        stopVibrationOnly()
    }

    private fun overrideTemporaryMessageAlert(volumePercent: Int, alert: TemporaryMessageAlert, reminder: Boolean): AlertOutcome {
        if (repeatCalls.busy || !isCallStateIdle()) return AlertOutcome(why = EventReason.IN_CALL)
        if (!PausePolicy.allowsAlert(fromVip = false, paused = prefs.isPaused)) return AlertOutcome(why = EventReason.PAUSED)
        if (alert.vibrates) vibrateBriefly()
        if (!alert.rings) return AlertOutcome(vibrated = alert.vibrates)
        beginAudioOverride("", OverrideKind.MESSAGE, volumePercent.coerceIn(5, 100), fromVip = false, reminder = reminder)
            ?.let { return AlertOutcome(vibrated = alert.vibrates, why = it) }
        val candidates = listOfNotNull(
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.let { it to "default notification" },
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let { it to "alarm" }
        )
        val finish = { if (isOverriding && overrideKind == OverrideKind.MESSAGE) restoreAudio() }
        playCandidate(candidates, 0, looping = false, onCompletion = finish, onAllFailed = finish)
        overrideHandler.postDelayed(finish, MESSAGE_ALERT_TIMEOUT_MS)
        Log.i(TAG, "Temporary authorization message alert at $volumePercent%")
        return AlertOutcome(rang = true, vibrated = alert.vibrates)
    }

    /** A short, normal-strength vibration that still works in silent mode (alarm usage). */
    private fun vibrateBriefly() {
        try {
            val v = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION") getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            val effect = VibrationEffect.createWaveform(longArrayOf(0, 300, 200, 300), -1)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                v.vibrate(effect, android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_ALARM))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(effect, android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).build())
            }
        } catch (e: Exception) {
            Log.w(TAG, "Brief vibration failed: ${e.message}")
        }
    }

    private fun overrideMessageAlert(number: String) {
        if (repeatCalls.busy || !isCallStateIdle()) return
        if (!prefs.messageSoundEnabled) return
        if (beginAudioOverride(number, OverrideKind.MESSAGE, prefs.messageVolumePercent) != null) return

        val customUri = if (prefs.messageSoundType == PrefsManager.MESSAGE_SOUND_CONTACT) {
            ContactRingtoneHelper.getRingtoneUri(this, number)
        } else {
            null
        }
        val defaultUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val candidates = listOfNotNull(
            customUri?.let { it to "VIP contact sound" },
            defaultUri?.let { it to "default notification" },
            alarmUri?.let { it to "alarm" }
        )
        val finish = {
            if (isOverriding && overrideKind == OverrideKind.MESSAGE) restoreAudio()
        }
        playCandidate(candidates, 0, looping = false, onCompletion = finish, onAllFailed = finish)
        overrideHandler.postDelayed(finish, MESSAGE_ALERT_TIMEOUT_MS)
    }

    /** Null once ready to play, else why not. */
    @Suppress("DEPRECATION")
    private fun beginAudioOverride(number: String, kind: OverrideKind, volumePercent: Int, fromVip: Boolean = true, reminder: Boolean = false): EventReason? {
        if (isOverriding) return EventReason.ALREADY_ALERTING
        if (!AudioOverridePolicy.shouldOverride(
                audioManager.ringerMode,
                audioManager.getStreamVolume(AudioManager.STREAM_RING),
                notificationManager.currentInterruptionFilter,
                reminder
            )) {
            Log.i(TAG, "System already audible; ${kind.name.lowercase()} override skipped.")
            return EventReason.PHONE_AUDIBLE
        }

        currentRingingNumber = number
        savedAlarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        savedDndFilter = notificationManager.currentInterruptionFilter
        isOverriding = true
        overrideKind = kind
        overrideFromVip = fromVip
        overrideSilenced = false
        overrideGain = 1f
        prefs.savedAlarmVolume = savedAlarmVolume
        prefs.savedDndFilter = savedDndFilter
        prefs.overrideActive = true

        return try {
            Log.d(TAG, "Saved state: alarmVol=$savedAlarmVolume, dnd=$savedDndFilter")
            if (notificationManager.isNotificationPolicyAccessGranted) {
                notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                Log.d(TAG, "DND overridden to FILTER_ALL")
            } else {
                Log.w(TAG, "DND permission NOT granted!")
                notificationManager.notify(
                    OVERRIDE_NOTIFICATION_ID + 1,
                    NotificationCompat.Builder(this, OVERRIDE_CHANNEL_ID)
                        .setContentTitle(getString(R.string.notif_override_title))
                        .setContentText(getString(R.string.dnd_revoked_warning))
                        .setSmallIcon(R.drawable.ic_notification_sos)
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setAutoCancel(true)
                        .build()
                )
            }

            val alarmMax = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val alarmFinal = AlertVolumePolicy.targetStreamVolume(alarmMax, volumePercent)
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, alarmFinal, 0)
            Log.d(TAG, "Override playback: alarm volume=$alarmFinal (app=$volumePercent%, system=$savedAlarmVolume)")
            scheduleAlertGateCheck()
            null
        } catch (e: Exception) {
            Log.e(TAG, "Error during audio override: ${e.message}", e)
            restoreAudio()
            EventReason.FAILED
        }
    }

    /** The pause started: stop what a temporary access is playing, never a VIP. */
    private fun suspendTemporaryAlert() {
        stopTemporaryCallVibration()
        if (isOverriding && !overrideFromVip) restoreAudio()
    }

    fun suspendMessageAlert() {
        if (isOverriding && overrideKind == OverrideKind.MESSAGE) restoreAudio()
    }

    private fun startOverrideVolumeMonitor() {
        if (overrideKind != OverrideKind.CALL) return
        val baseline = OverrideAudioSnapshot(
            ringerMode = audioManager.ringerMode,
            ringVolume = audioManager.getStreamVolume(AudioManager.STREAM_RING),
            ringMuted = audioManager.isStreamMute(AudioManager.STREAM_RING),
            alarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        )
        val monitor = object : Runnable {
            override fun run() {
                if (!isOverriding || overrideKind != OverrideKind.CALL || mediaPlayer == null) {
                    overrideVolumeMonitor = null
                    return
                }
                val current = OverrideAudioSnapshot(
                    ringerMode = audioManager.ringerMode,
                    ringVolume = audioManager.getStreamVolume(AudioManager.STREAM_RING),
                    ringMuted = audioManager.isStreamMute(AudioManager.STREAM_RING),
                    alarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
                )
                when (OverrideVolumePolicy.decide(baseline, current, overrideSilenced)) {
                    OverrideVolumeAction.SILENCE -> {
                        silenceOverride()
                        refreshOverrideNotification()
                    }
                    OverrideVolumeAction.RESTORE -> {
                        restoreOverrideSound()
                        refreshOverrideNotification()
                    }
                    OverrideVolumeAction.NONE -> Unit
                }
                overrideHandler.postDelayed(this, OVERRIDE_VOLUME_POLL_MS)
            }
        }
        overrideVolumeMonitor = monitor
        overrideHandler.postDelayed(monitor, OVERRIDE_VOLUME_POLL_MS)
    }

    private fun stopOverrideVolumeMonitor() {
        overrideVolumeMonitor?.let { overrideHandler.removeCallbacks(it) }
        overrideVolumeMonitor = null
    }

    private fun toggleOverrideSilence() {
        if (!isOverriding || overrideKind != OverrideKind.CALL || mediaPlayer == null) return
        if (overrideSilenced) restoreOverrideSound() else silenceOverride()
        refreshOverrideNotification()
    }

    private fun refreshOverrideNotification() {
        if (isOverriding && overrideKind == OverrideKind.CALL) {
            notificationManager.notify(OVERRIDE_NOTIFICATION_ID, buildOverrideNotification())
        }
    }

    private fun silenceOverride() {
        if (overrideSilenced) return
        overrideSilenced = true
        try {
            mediaPlayer?.setVolume(0f, 0f)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Cannot mute override player: ${e.message}")
        }
        stopVibrationOnly()
        Log.i(TAG, "VIP override silenced")
        callEvent?.let { logCall(it.copy(silenced = true)) }
    }

    private fun restoreOverrideSound() {
        if (!overrideSilenced) return
        overrideSilenced = false
        try {
            mediaPlayer?.setVolume(overrideGain, overrideGain)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Cannot restore override player: ${e.message}")
        }
        restartVibration()
        Log.i(TAG, "VIP override sound restored")
    }

    private fun scheduleAlertGateCheck() {
        overrideHandler.postDelayed(object : Runnable {
            override fun run() {
                if (!isOverriding) return
                val allowed = PausePolicy.allowsAlert(overrideFromVip, prefs.isPaused) &&
                    (overrideKind != OverrideKind.MESSAGE || !overrideFromVip || prefs.messageSoundEnabled)
                if (!allowed) {
                    Log.i(TAG, "Active alert stopped: paused.")
                    restoreAudio()
                    return
                }
                overrideHandler.postDelayed(this, ALERT_GATE_CHECK_MS)
            }
        }, ALERT_GATE_CHECK_MS)
    }

    private fun buildRampCurve(ramp: CallVolumeRamp): CallVolumeRampCurve =
        CallVolumeRampPolicy.curve(
            ramp.startPercent,
            audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM),
            audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        ) { index ->
            runCatching {
                audioManager.getStreamVolumeDb(AudioManager.STREAM_ALARM, index, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
            }.getOrNull()
        }

    private fun startVolumeRamp(player: MediaPlayer, curve: CallVolumeRampCurve) {
        val startedAt = SystemClock.elapsedRealtime()
        Log.d(TAG, "Override volume ramp: initial gain=${curve.gainAt(0)}, ramps=${curve.ramps}")
        overrideHandler.post(object : Runnable {
            override fun run() {
                if (mediaPlayer !== player) return
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                val gain = curve.gainAt(elapsed)
                overrideGain = gain
                if (!overrideSilenced) {
                    try {
                        player.setVolume(gain, gain)
                    } catch (e: IllegalStateException) {
                        return
                    }
                }
                if (elapsed < CallVolumeRampPolicy.DURATION_MS) overrideHandler.postDelayed(this, CallVolumeRampPolicy.TICK_MS)
            }
        })
    }

    private fun startOverrideSound(ramp: CallVolumeRampCurve?) {
        val customUri = currentRingingNumber?.let {
            ContactRingtoneHelper.getRingtoneUri(this, it)
        }

        val useNotificationSound = prefs.overrideSoundType == PrefsManager.SOUND_TYPE_NOTIFICATION
        val defaultUri = RingtoneManager.getDefaultUri(
            if (useNotificationSound) RingtoneManager.TYPE_NOTIFICATION else RingtoneManager.TYPE_RINGTONE
        )
        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)

        val candidates = listOfNotNull(
            customUri?.let { it to "custom" },
            defaultUri?.let { it to "default ringtone" },
            alarmUri?.let { it to "alarm" }
        )
        playCandidate(candidates, 0, looping = prefs.overrideSoundType != PrefsManager.SOUND_TYPE_NOTIFICATION, ramp = ramp)
    }

    private fun playCandidate(
        candidates: List<Pair<Uri, String>>,
        index: Int,
        looping: Boolean,
        onCompletion: (() -> Unit)? = null,
        onAllFailed: (() -> Unit)? = null,
        ramp: CallVolumeRampCurve? = null
    ) {
        if (index >= candidates.size) {
            Log.e(TAG, "Failed to play override sound: all URIs failed")
            onAllFailed?.invoke()
            return
        }

        val (uri, label) = candidates[index]
        Log.d(TAG, "Override sound URI: $uri ($label)")

        val vol = ramp?.gainAt(0) ?: 1f
        overrideGain = vol
        val initialVolume = if (overrideSilenced) 0f else vol
        val mp = MediaPlayer()
        try {
            mp.setDataSource(this, uri)
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mp.isLooping = looping
            mp.setVolume(initialVolume, initialVolume)
            mp.setOnPreparedListener { player ->
                if (mediaPlayer !== player) return@setOnPreparedListener
                try {
                    player.start()
                    ramp?.let { startVolumeRamp(player, it) }
                    Log.i(TAG, "Override sound playing on ALARM stream.")
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to start prepared override sound: ${e.message}")
                }
            }
            mp.setOnCompletionListener { player ->
                if (mediaPlayer === player) onCompletion?.invoke()
            }
            mp.setOnErrorListener { player, what, extra ->
                Log.e(TAG, "MediaPlayer error preparing override sound: what=$what extra=$extra")
                if (mediaPlayer === player) {
                    mediaPlayer = null
                    try { player.release() } catch (_: Exception) {}
                    Log.w(TAG, "Override sound ($label) failed asynchronously, advancing fallback chain.")
                    playCandidate(candidates, index + 1, looping, onCompletion, onAllFailed, ramp)
                } else {
                    try { player.release() } catch (_: Exception) {}
                }
                true
            }
            mp.prepareAsync()
            mediaPlayer = mp
        } catch (e: Exception) {
            Log.w(TAG, "Failed to play URI: ${e.message}")
            try { mp.release() } catch (_: Exception) {}
            playCandidate(candidates, index + 1, looping, onCompletion, onAllFailed, ramp)
        }
    }

    private fun startVibration(strong: Boolean = true) {
        try {
            vibrator = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }

            // Strongest amplitude when the motor supports it, with the alarm usage so the system
            // treats it like an alarm (not media, which Samsung settings can attenuate or mute).
            val v = vibrator ?: return
            val effect = if (!strong) {
                // Normal strength for temporary authorizations: default amplitude, plain rhythm.
                VibrationEffect.createWaveform(longArrayOf(0, 500, 500), 0)
            } else if (v.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(
                    AlertVibrationPolicy.timings, AlertVibrationPolicy.amplitudes, AlertVibrationPolicy.REPEAT_FROM
                )
            } else {
                VibrationEffect.createWaveform(AlertVibrationPolicy.timings, AlertVibrationPolicy.REPEAT_FROM)
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                v.vibrate(effect, android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_ALARM))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(effect, android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM).build())
            }
            Log.i(TAG, "Vibration started (amplitude control=${v.hasAmplitudeControl()}, usage=alarm).")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start vibration: ${e.message}")
        }
    }

    private fun stopVibrationOnly() {
        vibrator?.cancel()
        vibrator = null
    }

    private fun stopRingtoneAndVibration() {
        mediaPlayer?.let {
            try {
                if (it.isPlaying) it.stop()
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping ringtone: ${e.message}")
            } finally {
                try {
                    it.release()
                } catch (e: Exception) {
                    Log.e(TAG, "Error releasing ringtone: ${e.message}")
                }
            }
        }
        mediaPlayer = null

        stopOverrideVolumeMonitor()
        stopVibrationOnly()
    }

    @Suppress("DEPRECATION")
    private fun restoreAudio() {
        if (!isOverriding) return

        overrideHandler.removeCallbacksAndMessages(null)

        Log.d(TAG, "Restoring state: alarmVol=$savedAlarmVolume, dnd=$savedDndFilter")

        // 1. Stop our sound and vibration
        stopRingtoneAndVibration()

        try {
            // 2. Restore the only stream modified by SOS Ring playback.
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, savedAlarmVolume, 0)
            Log.d(TAG, "Alarm volume restored to $savedAlarmVolume")

            // Restore DND synchronously (no ringer-mode change happens anymore), unless the user
            // changed it during the alert: their choice wins (prudent restore).
            if (notificationManager.isNotificationPolicyAccessGranted) {
                val current = notificationManager.currentInterruptionFilter
                if (DndRestorePolicy.shouldRestore(current)) {
                    notificationManager.setInterruptionFilter(savedDndFilter)
                    Log.d(TAG, "DND restored to $savedDndFilter")
                } else {
                    Log.i(TAG, "DND changed during the alert (now $current): kept, not restored to $savedDndFilter")
                    notificationManager.notify(
                        OVERRIDE_NOTIFICATION_ID + 2,
                        NotificationCompat.Builder(this, OVERRIDE_CHANNEL_ID)
                            .setContentTitle(getString(R.string.notif_override_title))
                            .setContentText(getString(R.string.dnd_kept_after_alert))
                            .setSmallIcon(R.drawable.ic_notification_sos)
                            .setAutoCancel(true)
                            .build()
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error restoring audio state: ${e.message}", e)
        }

        isOverriding = false
        overrideKind = null
        overrideSilenced = false
        overrideGain = 1f
        prefs.overrideActive = false
        notificationManager.cancel(OVERRIDE_NOTIFICATION_ID)
        currentRingingNumber = null
    }

    private enum class OverrideKind {
        CALL,
        MESSAGE
    }

    private var swiped: SwipedNotice? = null
    private var shownActions: ShownActions? = null
    private val actionsTimer = android.os.Handler(android.os.Looper.getMainLooper())

    /** "⋯" was touched on a line of the notification: its buttons, for a while, instead of those of another line. */
    fun showActions(accessId: String) {
        shownActions = ShownActions(accessId, System.currentTimeMillis())
        actionsTimer.removeCallbacksAndMessages(null)
        actionsTimer.postDelayed(::hideActions, MonitoringNoticePolicy.ACTIONS_MS)
        refreshNotification()
    }

    private fun hideActions() {
        shownActions = null
        refreshNotification()
    }

    /** One of the buttons was touched: they hide again. False if the touch has to be ignored. */
    fun takeActions(accessId: String?): Boolean {
        if (MonitoringNoticePolicy.isDoubleTouch(shownActions, accessId, System.currentTimeMillis())) return false
        actionsTimer.removeCallbacksAndMessages(null)
        shownActions = null // The change that follows redraws the notification.
        return true
    }

    /** Called at each change of the VIPs, the accesses or the pause, and when one of them starts or ends. */
    fun refreshNotification() {
        if (!::notificationManager.isInitialized) return
        val now = System.currentTimeMillis()
        val accesses = TemporaryAuthorizationStore(this).all()
        EventLog.addPassed(this, accesses, prefs.pauseUntil, now)
        val running = MonitoringNoticePolicy.running(accesses, now).map { it.id }.toSet()
        swiped = MonitoringNoticePolicy.stillSwiped(swiped, running, now)
        MonitoringNotification.scheduleRefresh(this, MonitoringNoticePolicy.nextChange(accesses, prefs.pauseUntil, swiped, now))
        if (swiped != null) return
        try {
            notificationManager.notify(NOTIFICATION_ID, MonitoringNotification.build(this, CHANNEL_ID,
                MonitoringNoticePolicy.actionsFor(shownActions, now)))
        } catch (e: SecurityException) {
            Log.e(TAG, "Cannot refresh notification: ${e.message}")
        }
    }

    /** Android lets the user swipe a permanent notification away; the monitoring goes on. */
    fun onNotificationSwiped() {
        val now = System.currentTimeMillis()
        swiped = SwipedNotice(now, MonitoringNoticePolicy.running(TemporaryAuthorizationStore(this).all(), now).map { it.id }.toSet())
        refreshNotification()
    }

    private fun buildOverrideNotification(): Notification {
        val builder = NotificationCompat.Builder(this, OVERRIDE_CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_override_title))
            .setContentText(
                getString(
                    if (overrideSilenced) R.string.notif_override_silenced else R.string.notif_override_text
                )
            )
            .setSmallIcon(R.drawable.ic_notification_sos)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)

        if (overrideKind == OverrideKind.CALL) {
            val toggleIntent = PendingIntent.getService(
                this,
                OVERRIDE_NOTIFICATION_ID,
                Intent(this, CallMonitorService::class.java).setAction(ACTION_TOGGLE_OVERRIDE_SILENCE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                0,
                getString(
                    if (overrideSilenced) R.string.notif_override_restore else R.string.notif_override_silence
                ),
                toggleIntent
            )
        }
        return builder.build()
    }
}
