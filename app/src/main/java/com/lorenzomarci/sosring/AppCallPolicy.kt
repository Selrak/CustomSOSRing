package com.lorenzomarci.sosring

/** Who calls from a messaging app: the displayed name if it is one, and the numbers known for it. */
data class AppCaller(val name: String?, val numbers: Set<String>)

/**
 * WhatsApp calls. Android announces them like a call with a hidden number; only WhatsApp's own
 * notification tells who is calling, about 0.3 s later (31/12/2026, S25).
 */
object AppCallPolicy {
    private const val WHATSAPP = "com.whatsapp"
    private const val CATEGORY_CALL = "call"
    /** Notification.CallStyle.CALL_TYPE_INCOMING, 2 being a call in progress. */
    private const val INCOMING = 1

    fun isIncomingCall(packageName: String, category: String?, callType: Int, isGroupCall: Boolean): Boolean =
        packageName == WHATSAPP && category == CATEGORY_CALL && callType == INCOMING && !isGroupCall

    /** Not seen on a phone yet (01/01/2027): its title is taken for the name of the group. */
    fun isIncomingGroupCall(packageName: String, category: String?, callType: Int, isGroupCall: Boolean): Boolean =
        isGroupCall && isIncomingCall(packageName, category, callType, isGroupCall = false)

    /** [title] is the contact's name, or the number of someone who is not in the contacts. */
    fun caller(title: CharSequence?, contactNumbers: (String) -> Set<String>): AppCaller? {
        VipMessageNotificationPolicy.phoneNumberIn(title)?.let { return AppCaller(null, setOf(it)) }
        val name = title?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return AppCaller(name, contactNumbers(name))
    }

    /**
     * A call to the WhatsApp account that is not the active one (31/12/2026, S25): Android announces
     * nothing, and the notification is a plain one, without a call type, recognised by its tag.
     */
    fun isInactiveAccountCall(packageName: String, category: String?, callType: Int, tag: String?): Boolean =
        packageName == WHATSAPP && category == CATEGORY_CALL && callType == 0 && tag?.contains("ringing_call") == true

    /**
     * The caller named in that notification's text, "Appel vocal de …"; its title is the account called.
     * With another wording, the longest end of the text that is a contact or one of [knownNames].
     */
    fun callerIn(text: CharSequence?, knownNames: Collection<String>, contactNumbers: (String) -> Set<String>): AppCaller {
        VipMessageNotificationPolicy.phoneNumberInside(text)?.let { return AppCaller(null, setOf(it)) }
        val plain = text?.let(VipMessageNotificationPolicy::plain).orEmpty()
        FRENCH_CALL.find(plain)?.let { val name = plain.substring(it.range.last + 1).trim(); return AppCaller(name, contactNumbers(name)) }
        val words = plain.split(" ").filter { it.isNotEmpty() }.takeLast(MAX_NAME_WORDS)
        for (i in words.indices) {
            val name = words.drop(i).joinToString(" ")
            val numbers = contactNumbers(name)
            if (numbers.isNotEmpty() || knownNames.any { sameName(name, it) }) return AppCaller(name, numbers)
        }
        return AppCaller(null, emptySet())
    }

    private val FRENCH_CALL = Regex("^appel (?:vocal|vidéo) (?:entrant )?(?:de |d['’])(?=.)", RegexOption.IGNORE_CASE)
    private const val MAX_NAME_WORDS = 8

    /** Nothing but WhatsApp's notification tells the end of such a call: never ring longer. About 30 s measured. */
    const val INACTIVE_ACCOUNT_MAX_MS = 60_000L

    /** By number first; else by name, a VIP list may hold an old number of the same person. */
    fun vip(caller: AppCaller, vips: List<VipContact>): VipContact? =
        vips.firstOrNull { vip -> caller.numbers.any { PhoneUtils.matches(it, vip.number) } }
            ?: vips.firstOrNull { sameName(caller.name, it.name) }

    /** How the call alerts under the temporary accesses; same order of priority as an ordinary call. */
    fun callMode(caller: AppCaller, list: List<TemporaryAuthorization>, now: Long, night: NightHours): TemporaryCallMode =
        TemporaryAuthorizationPolicy.callMode(list, now, night, covers = covers(caller, list, now, night))

    /** Whether an access is for this caller. */
    fun covers(caller: AppCaller, list: List<TemporaryAuthorization>, now: Long, night: NightHours): (TemporaryAuthorization) -> Boolean {
        // A known number decides; the name is only used when no access has that number.
        val byNumber = list.any { a -> TemporaryAuthorizationPolicy.isAvailable(a, now, night) && caller.numbers.any(a::covers) }
        return { a -> if (byNumber) caller.numbers.any(a::covers) else a.people.any { sameName(caller.name, it.name) } }
    }

    /** How long WhatsApp's notification may take before the caller counts as unknown (0.3 s measured). */
    const val WAIT_FOR_CALLER_MS = 2_000L
    private const val DAY_MS = 24 * 60 * 60_000L

    /**
     * Back-up when nothing says who calls (WhatsApp's notifications blocked): the call alerts like
     * the last activated access of a day at most that lets calls through, whoever it is for.
     */
    fun unknownCallMode(list: List<TemporaryAuthorization>, now: Long, night: NightHours): TemporaryCallMode =
        unknownCallAccess(list, now, night)?.callMode ?: TemporaryCallMode.NONE

    fun unknownCallAccess(list: List<TemporaryAuthorization>, now: Long, night: NightHours): TemporaryAuthorization? =
        TemporaryAuthorizationPolicy.callAccess(
            list.filter { a -> a.endMillis != null && a.endMillis - a.startMillis <= DAY_MS }, now, night) { true }

    private fun sameName(a: String?, b: String): Boolean {
        val wanted = TemporaryAuthorizationPolicy.normalizeName(a)
        return wanted.isNotEmpty() && wanted == TemporaryAuthorizationPolicy.normalizeName(b)
    }
}
