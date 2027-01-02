package com.lorenzomarci.sosring

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.NotificationListenerService.RankingMap
import android.service.notification.StatusBarNotification
import android.util.Log
import android.widget.Toast

class VipMessageNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected = true
        EventLog.listener(this, connected = true)
        Log.i(TAG, "Notification listener connected")
        // Android sometimes drops the "app updated" broadcast (31/12/2026) but reconnects this listener.
        CallMonitorService.restore(this, "listener connected")
        noteShownDiscussions()
        // The message may have been read (or the phone restarted) while the listener was unbound.
        TemporaryAuthorizationStore(this).pendingEscalation?.let { pending ->
            val keys = runCatching { activeNotifications.map { it.key }.toSet() }.getOrNull() ?: return@let
            if (pending.notificationKey !in keys) TemporaryEscalation.cancel(this, "message no longer shown", EventReason.READ)
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        connected = false
        EventLog.listener(this, connected = false)
        Log.w(TAG, "Notification listener disconnected, asking for a rebind")
        requestRebind(this)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap, reason: Int) {
        if (isIncomingAppCall(sbn) || isIncomingGroupCall(sbn)) CallMonitorService.getInstance()?.onAppCallStoppedRinging()
        CallMonitorService.getInstance()?.onNotificationGone(sbn.key)
        // Opening the conversation stops the escalating reminder; a swipe only if the text was visible.
        // Only the notification carrying the reminder matters (not WhatsApp's group summary, etc.).
        if (TemporaryAuthorizationStore(this).pendingEscalation?.notificationKey != sbn.key) return
        val ranking = Ranking()
        val override = if (rankingMap.getRanking(sbn.key, ranking)) ranking.lockscreenVisibilityOverride
            else NotificationListenerService.Ranking.VISIBILITY_NO_OVERRIDE
        val visibility = if (override != NotificationListenerService.Ranking.VISIBILITY_NO_OVERRIDE) override
            else sbn.notification.visibility
        val read = SwipeReadPolicy.countsAsRead(
            reason = reason,
            swipeCountsAsRead = TemporaryAuthorizationStore(this).swipeCountsAsRead,
            keyguardLocked = (getSystemService(KEYGUARD_SERVICE) as android.app.KeyguardManager).isKeyguardLocked,
            // Hidden setting: if it cannot be read, assume the text was hidden (the reminder goes on).
            lockScreenShowsContent = runCatching { android.provider.Settings.Secure.getInt(
                contentResolver, "lock_screen_allow_private_notifications", 1) == 1 }.getOrDefault(false),
            notificationVisibility = visibility
        )
        if (read) TemporaryEscalation.stopFor(this, sbn.key)
        else Log.i(TAG, "Notification swiped while its text was hidden: the reminder goes on")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        handleNotification(sbn, "legacy")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
        handleNotification(sbn, "ranking")
    }

    @Suppress("DEPRECATION")
    private fun handleNotification(sbn: StatusBarNotification, callback: String) {
        if (sbn.packageName == packageName) return
        if (isInactiveAccountCall(sbn)) {
            val names = PrefsManager(this).getContacts().map { it.name } + TemporaryAuthorizationStore(this).all().flatMap { a -> a.people.map { it.name } }
            val caller = AppCallPolicy.callerIn(sbn.notification.extras.getCharSequence(Notification.EXTRA_TEXT), names) {
                SmsVipResolver.numbersForContactName(this, it)
            }
            CallMonitorService.getInstance()?.onInactiveAccountRinging(sbn.key, caller)
            return
        }
        if (isIncomingGroupCall(sbn)) {
            val name = DiscussionPolicy.cleanName(sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE))
            CallMonitorService.getInstance()?.onGroupCallRinging(Discussion(MessageApp.WHATSAPP, name))
            return
        }
        // The phone app shows its calls too, but those are told apart by Android itself.
        if (sbn.notification?.category == Notification.CATEGORY_CALL && !isIncomingAppCall(sbn)) CallMonitorService.getInstance()?.onOtherAppCall()
        val app = VipMessageNotificationPolicy.appForPackage(sbn.packageName, defaultSmsPackage()) ?: return
        val notification = sbn.notification ?: return
        if (isIncomingAppCall(sbn)) {
            AppCallPolicy.caller(notification.extras.getCharSequence(Notification.EXTRA_TITLE)) {
                SmsVipResolver.numbersForContactName(this, it)
            }?.let { caller ->
                CallMonitorService.getInstance()?.onAppCallRinging(caller)
                ContactPhotos.keepFromWhatsApp(this, notification, null, caller.name, caller.numbers)
            }
            return
        }
        val rawMessages = notification.extras
            .getParcelableArray(Notification.EXTRA_MESSAGES)
            .orEmpty()
        val bundles = rawMessages.mapNotNull { it as? Bundle }
        val conversationId = VipMessageNotificationPolicy.conversationId(
            app = app,
            packageName = sbn.packageName,
            shortcutId = notification.shortcutId,
            tag = sbn.tag,
            notificationId = sbn.id
        )
        val isGroupSummary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0
        val isOngoing = notification.flags and Notification.FLAG_ONGOING_EVENT != 0
        val isGroupConversation = notification.extras.getBoolean(
            Notification.EXTRA_IS_GROUP_CONVERSATION,
            false
        )

        val diagnosticsEnabled = BuildConfig.DEBUG || Log.isLoggable(TAG, Log.DEBUG)
        if (diagnosticsEnabled) {
            Log.i(
                TAG,
                "Message callback=$callback app=${app.storageId} summary=$isGroupSummary " +
                    "category=${notification.category} shortcut=${notification.shortcutId != null} " +
                    "tag=${sbn.tag != null} messages=${rawMessages.size} bundles=${bundles.size} " +
                    "group=$isGroupConversation ongoing=$isOngoing"
            )
        }

        if (!VipMessageNotificationPolicy.shouldInspect(
                app = app,
                isGroupSummary = isGroupSummary,
                isGroupConversation = false,
                category = notification.category,
                conversationId = conversationId,
                messageCount = rawMessages.size,
                isOngoing = isOngoing
            )
        ) return

        val sentAt = bundles.maxOfOrNull { it.getLong(MESSAGE_TIME_KEY, 0L) }?.takeIf { it > 0L }
        val latestMessageTime = sentAt
            ?: notification.`when`.takeIf { it > 0L }
            ?: sbn.postTime
        // Google Messages posts an SMS, then again with one more on the counter: its time is enough, if given.
        val messageCount = if (sentAt != null) 0 else maxOf(rawMessages.size, notification.number)
        val conversationHash = VipMessageNotificationPolicy.conversationHash(conversationId!!)
        val eventFingerprint = VipMessageNotificationPolicy.eventFingerprint(
            conversationId = conversationId,
            latestMessageTime = latestMessageTime,
            messageCount = messageCount
        )

        if (isGroupConversation) {
            handleDiscussion(sbn, notification, bundles, app, conversationHash, eventFingerprint, latestMessageTime)
            return
        }

        val store = VipMessageBindingStore(this)
        val prefs = PrefsManager(this)
        val contacts = prefs.getContacts()
        val smsNumbers = if (app == MessageApp.SMS) {
            SmsVipResolver.candidateNumbers(this, notification, rawMessages)
        } else {
            emptySet()
        }
        if (diagnosticsEnabled && app == MessageApp.SMS) {
            Log.i(TAG, "SMS candidate phone numbers=${smsNumbers.size}")
        }

        if (app == MessageApp.WHATSAPP) {
            val last = bundles.lastOrNull()
            @Suppress("DEPRECATION")
            val person = last?.getParcelable<android.app.Person>("sender_person")
            val name = MessageSender.name(last?.getCharSequence("sender"), person?.name,
                notification.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE), notification.extras.getCharSequence(Notification.EXTRA_TITLE))
            ContactPhotos.keepFromWhatsApp(this, notification, person, name, setOfNotNull(VipMessageNotificationPolicy.phoneNumberIn(name)))
        }
        handleTemporaryAuthorization(sbn, notification, bundles, app, smsNumbers, conversationHash, eventFingerprint, latestMessageTime, contacts)

        val pending = store.pending
        if (pending?.app == app) {
            val contact = contacts.firstOrNull { PhoneUtils.normalize(it.number) == pending.number }
            if (contact == null) {
                store.cancelPairing()
                return
            }
            if (smsNumbers.isNotEmpty() && smsNumbers.none { PhoneUtils.matches(it, contact.number) }) {
                Log.i(TAG, "Ignoring SMS conversation that does not match pending VIP")
                return
            }
            store.bind(contact.number, app, conversationHash, eventFingerprint)
            Toast.makeText(
                this,
                getString(R.string.message_pair_success, appName(app), contact.name),
                Toast.LENGTH_LONG
            ).show()
            Log.i(TAG, "Message conversation paired with VIP; app=${app.storageId}")
            return
        }

        val pairedContact = store.contactForConversation(app, conversationHash, contacts)
        if (pairedContact != null) {
            // Some SMS apps reuse one notification for every sender: trust the number when shown.
            if (smsNumbers.isNotEmpty() && smsNumbers.none { PhoneUtils.matches(it, pairedContact.number) }) {
                Log.i(TAG, "Ignoring SMS notification whose sender is not the paired VIP")
                return
            }
            if (!store.isNewEvent(app, conversationHash, eventFingerprint)) return
            playAlertIfAllowed(prefs, pairedContact, app)
            return
        }

        if (app == MessageApp.SMS) {
            val autoMatched = SmsVipResolver.uniqueVip(smsNumbers, contacts) ?: return
            store.bind(autoMatched.number, app, conversationHash, eventFingerprint)
            Toast.makeText(
                this,
                getString(R.string.message_auto_paired, autoMatched.name),
                Toast.LENGTH_LONG
            ).show()
            Log.i(TAG, "SMS conversation auto-paired with VIP")
            playAlertIfAllowed(prefs, autoMatched, app)
        }
    }

    private fun isIncomingAppCall(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification ?: return false
        return AppCallPolicy.isIncomingCall(sbn.packageName, n.category,
            n.extras.getInt(EXTRA_CALL_TYPE, 0), n.extras.getBoolean(EXTRA_WHATSAPP_GROUP_CALL))
    }

    private fun isIncomingGroupCall(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification ?: return false
        return AppCallPolicy.isIncomingGroupCall(sbn.packageName, n.category,
            n.extras.getInt(EXTRA_CALL_TYPE, 0), n.extras.getBoolean(EXTRA_WHATSAPP_GROUP_CALL))
    }

    private fun isInactiveAccountCall(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification ?: return false
        return AppCallPolicy.isInactiveAccountCall(sbn.packageName, n.category, n.extras.getInt(EXTRA_CALL_TYPE, 0), sbn.tag)
    }

    /** The default SMS app, re-read at most once a minute: it changes only from the system settings. */
    private fun defaultSmsPackage(): String? {
        val now = SystemClock.elapsedRealtime()
        // No answer is not kept: just after a start or an update, Android may not know yet.
        if (cachedDefaultSms == null || now - defaultSmsCheckedAt > DEFAULT_SMS_CACHE_MS) {
            cachedDefaultSms = try {
                Telephony.Sms.getDefaultSmsPackage(this)
            } catch (_: Exception) {
                null
            }
            defaultSmsCheckedAt = now
        }
        return cachedDefaultSms
    }

    /**
     * Lot 4: a message from a contact with an active temporary authorization gets a moderate alert
     * (once per new message), and starts the escalating reminder when it is configured.
     */
    private fun handleTemporaryAuthorization(
        sbn: StatusBarNotification, notification: Notification, bundles: List<Bundle>, app: MessageApp,
        smsNumbers: Set<String>, conversationHash: String, eventFingerprint: String,
        latestMessageTime: Long, contacts: List<VipContact>
    ) {
        val tempStore = TemporaryAuthorizationStore(this)
        val authorizations = tempStore.all()
        val last = bundles.lastOrNull()
        @Suppress("DEPRECATION")
        val person = last?.getParcelable<android.app.Person>("sender_person")
        val senderName = MessageSender.name(
            last?.getCharSequence("sender"), person?.name,
            notification.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE),
            notification.extras.getCharSequence(Notification.EXTRA_TITLE)
        )
        val now = System.currentTimeMillis()
        // An SMS app may give all the numbers of the card: one of the person's own.
        val senderNumber = PersonNumbers.own(this, smsNumbers).firstOrNull()
        val nameNumbers = PersonNumbers.of(this, senderNumber) + SmsVipResolver.numbersForSender(this, app, senderName)
        fun find(list: List<TemporaryAuthorization>) = TemporaryAuthorizationPolicy.matchMessage(
            list, now, app, senderName, senderNumber, tempStore.boundAuthorization(conversationHash),
            tempStore.nightHours, latestMessageTime, nameNumbers = nameNumbers
        )
        // A number is never written: the name the access gives to that person is.
        val shownNumber = VipMessageNotificationPolicy.phoneNumberIn(senderName) != null
        fun log(isVip: Boolean, outcome: AlertOutcome, known: String? = null) = EventLog.addMessage(this,
            LogEvent(now, EventKind.MESSAGE, who = known?.takeIf { shownNumber && it.isNotBlank() } ?: senderName, vip = isVip, app = app).with(outcome), conversationHash, eventFingerprint)
        fun isVip(numbers: Collection<String>, name: String) =
            if (numbers.isNotEmpty()) contacts.any { c -> numbers.any(c::has) }
            else name.isNotEmpty() && contacts.any { TemporaryAuthorizationPolicy.normalizeName(it.name) == name }
        val match = find(authorizations)
        if (match !is TemporaryAuthorizationPolicy.Match.Found) {
            // WhatsApp also updates the notification with the user's own reply, which has no sender.
            val ownReply = app == MessageApp.WHATSAPP && last != null && person == null && last.getCharSequence("sender") == null
            if (ownReply) return
            // Posted again once an access has started, this message must not pass for a new one.
            tempStore.isNewEvent(conversationHash, eventFingerprint)
            val vip = isVip(smsNumbers, TemporaryAuthorizationPolicy.normalizeName(senderName)) || (nameNumbers.isNotEmpty() && isVip(nameNumbers, ""))
            log(vip, AlertOutcome(why = EventLogPolicy.whyNoMessage(vip, authorizations, app) { find(it) is TemporaryAuthorizationPolicy.Match.Found }))
            return
        }
        val auth = match.authorization
        // An "everyone" access recognises nobody in particular: nothing to remember.
        if (!auth.everyone) tempStore.bind(conversationHash, auth.id)
        if (!tempStore.isNewEvent(conversationHash, eventFingerprint)) return
        val numbers = match.person?.numbers?.takeIf { it.isNotEmpty() } ?: smsNumbers.toList()
        val name = TemporaryAuthorizationPolicy.normalizeName(match.person?.name ?: senderName)
        val contactIsVip = isVip(numbers, name)
        Log.i(TAG, "Message under a temporary authorization; app=${app.storageId}")
        val outcome = CallMonitorService.playTemporaryMessageAlert(
            this, EscalationPlan.FIRST_VOLUME_PERCENT, auth.messageAlert
        )
        log(contactIsVip, outcome.copy(access = auth), match.person?.name)
        auth.escalation?.let { settings ->
            TemporaryEscalation.start(this, PendingEscalation(sbn.key, auth.id, now, contactIsVip, app, senderName, senderNumber), settings)
        }
    }

    /** A message in a group: only for an access that lets that group through, or its sender in any group. */
    @Suppress("DEPRECATION")
    private fun handleDiscussion(
        sbn: StatusBarNotification, notification: Notification, bundles: List<Bundle>, app: MessageApp,
        conversationHash: String, eventFingerprint: String, latestMessageTime: Long
    ) {
        val name = DiscussionPolicy.cleanName(
            notification.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: notification.extras.getCharSequence(Notification.EXTRA_TITLE))
        if (name.isEmpty()) return
        val now = System.currentTimeMillis()
        val store = TemporaryAuthorizationStore(this)
        val group = Discussion(app, name, conversationHash)
        store.noteDiscussion(group, now)
        val last = bundles.lastOrNull()
        val person = last?.getParcelable<android.app.Person>("sender_person")
        // The user's own message in the group has no sender.
        val sender = (last?.getCharSequence("sender") ?: person?.name)?.toString()?.trim()?.ifEmpty { null } ?: return
        if (!store.isNewEvent(conversationHash, eventFingerprint)) return
        val match = DiscussionPolicy.matchMessage(store.resolved(), now, group, sender, SmsVipResolver.numbersForSender(this, app, sender),
            store.nightHours, latestMessageTime) ?: return
        val access = match.access
        val pace = match.paceKey(group)
        // No number is ever written, and a group shows that of the people who are not in the contacts.
        val who = match.person?.name?.ifBlank { null } ?: sender
        val event = LogEvent(now, EventKind.MESSAGE, who = who, app = app, group = name)
        if (!store.groupAlerts(pace, access.discussions, now)) {
            EventLog.add(this, event.with(AlertOutcome(why = EventReason.GROUP_PACE, access = access)))
            return
        }
        val outcome = CallMonitorService.playTemporaryMessageAlert(this, EscalationPlan.FIRST_VOLUME_PERCENT, access.messageAlert)
        // Kept silent by a pause or a call: the next message must not wait for its turn.
        if (outcome.rang || outcome.vibrated) store.groupAlerted(pace, now)
        EventLog.add(this, event.with(outcome.copy(access = access)))
        access.escalation?.let {
            TemporaryEscalation.start(this, PendingEscalation(sbn.key, access.id, now, false, app, sender, null, group), it)
        }
    }

    /** The groups already shown can be chosen without waiting for their next message. */
    private fun noteShownDiscussions() = runCatching {
        val store = TemporaryAuthorizationStore(this)
        activeNotifications.forEach { sbn ->
            val app = VipMessageNotificationPolicy.appForPackage(sbn.packageName, defaultSmsPackage()) ?: return@forEach
            val extras = sbn.notification.extras
            if (!extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return@forEach
            val id = VipMessageNotificationPolicy.conversationId(app, sbn.packageName, sbn.notification.shortcutId, sbn.tag, sbn.id) ?: return@forEach
            val name = DiscussionPolicy.cleanName(extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: extras.getCharSequence(Notification.EXTRA_TITLE))
            if (name.isNotEmpty()) store.noteDiscussion(Discussion(app, name, VipMessageNotificationPolicy.conversationHash(id)), System.currentTimeMillis())
        }
    }

    private fun playAlertIfAllowed(prefs: PrefsManager, contact: VipContact, app: MessageApp) {
        if (!prefs.messageSoundEnabled) {
            Log.i(TAG, "VIP message sound turned off; app=${app.storageId}")
            return
        }
        // Temporary authorizations arrive with lot 4; until then no message has one.
        if (!MessageAlertPolicy.shouldAlert(senderIsVip = true, hasActiveTemporaryAuthorization = false)) {
            Log.i(TAG, "Message from paired VIP: no alert (VIPs get through by calling); app=${app.storageId}")
            return
        }
        Log.i(TAG, "New message from paired VIP; app=${app.storageId}")
        CallMonitorService.playMessageAlert(this, contact.number)
    }

    private fun appName(app: MessageApp): String = getString(
        when (app) {
            MessageApp.WHATSAPP -> R.string.message_app_whatsapp
            MessageApp.SMS -> R.string.message_app_google_messages
            MessageApp.TELEGRAM -> R.string.message_app_telegram
        }
    )

    companion object {
        private const val TAG = "SOSRingMessages"
        private const val MESSAGE_TIME_KEY = "time"
        /** Notification.EXTRA_CALL_TYPE, public since Android 12 only. */
        private const val EXTRA_CALL_TYPE = "android.callType"
        private const val EXTRA_WHATSAPP_GROUP_CALL = "isGroupCall"
        private const val DEFAULT_SMS_CACHE_MS = 60_000L

        @Volatile
        private var cachedDefaultSms: String? = null

        @Volatile
        private var defaultSmsCheckedAt = 0L

        /** True while the system keeps the listener bound; false also when the process just started. */
        @Volatile
        var connected: Boolean = false
            private set

        /** Asks the system to bind the listener again (it can stay unbound after a crash or update). */
        fun requestRebind(context: Context) {
            try {
                NotificationListenerService.requestRebind(
                    ComponentName(context, VipMessageNotificationListener::class.java)
                )
            } catch (e: Exception) {
                Log.w(TAG, "Listener rebind failed: ${e.message}")
            }
        }
    }
}
