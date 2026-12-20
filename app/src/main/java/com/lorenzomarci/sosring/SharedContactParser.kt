package com.lorenzomarci.sosring

/** Name and number found in something shared to the app (lot 4: create an authorization from WhatsApp). */
data class SharedContact(val name: String?, val number: String?)

/** One phone number of a phone-book contact whose name matched a shared name. */
data class PhoneBookEntry(val contactId: Long, val number: String, val isMobile: Boolean)

object SharedContactParser {

    /** A vCard as shared by WhatsApp or the Contacts app: FN (or N) and the first TEL. */
    fun fromVCard(text: String?): SharedContact? {
        if (text.isNullOrBlank() || !text.contains("BEGIN:VCARD", ignoreCase = true)) return null
        // Unfold continuation lines (RFC 6350 §3.2).
        val lines = text.replace("\r\n", "\n").replace(Regex("\n[ \t]"), "").lines()
        fun value(prop: String) = lines.firstOrNull { it.substringBefore(':').substringBefore(';').equals(prop, true) }
            ?.substringAfter(':')?.trim()?.takeIf { it.isNotEmpty() }
        val name = value("FN") ?: value("N")?.split(';')?.filter { it.isNotBlank() }?.reversed()?.joinToString(" ")
        val number = value("TEL")?.removePrefix("tel:")
        return if (name == null && number == null) null else SharedContact(unescape(name), number)
    }

    private val subjectPatterns = listOf(
        Regex("^Discussion WhatsApp avec (.+)$", RegexOption.IGNORE_CASE),
        Regex("^WhatsApp Chat with (.+)$", RegexOption.IGNORE_CASE),
        Regex("^Chat WhatsApp con (.+)$", RegexOption.IGNORE_CASE)
    )

    /**
     * The contact in the subject of an exported WhatsApp chat. WhatsApp shows the phone-book name of
     * a saved contact, and the number of an unsaved one: then it is both the name and the number.
     */
    fun fromSubject(subject: String?): SharedContact? {
        val s = subject?.trim() ?: return null
        val shown = subjectPatterns.firstNotNullOfOrNull { it.find(s)?.groupValues?.get(1)?.trim() }
            ?.takeIf { it.isNotEmpty() } ?: return null
        return SharedContact(shown, VipMessageNotificationPolicy.phoneNumberIn(shown))
    }

    /**
     * The number to prefill from the phone-book entries named like the shared contact: none when
     * several contacts share the name; the only number, or the only mobile among several.
     */
    fun chooseNumber(entries: List<PhoneBookEntry>): String? {
        if (entries.map { it.contactId }.distinct().size != 1) return null
        // The same number stored in two formats (06… and +336…) is one number.
        val distinct = entries.fold(emptyList<PhoneBookEntry>()) { acc, e ->
            if (acc.any { PhoneUtils.matches(it.number, e.number) }) acc else acc + e
        }
        if (distinct.size == 1) return distinct[0].number
        return distinct.filter { it.isMobile }.singleOrNull()?.number
    }

    /** Shared plain text that is just a phone number. */
    fun fromText(text: String?): SharedContact? {
        val t = text?.trim() ?: return null
        return VipMessageNotificationPolicy.phoneNumberIn(t)?.let { SharedContact(null, it) }
    }

    private fun unescape(s: String?) = s?.replace("\\,", ",")?.replace("\\;", ";")?.replace("\\\\", "\\")
}
