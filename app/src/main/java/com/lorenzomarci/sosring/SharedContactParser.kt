package com.lorenzomarci.sosring

/** Name and number found in something shared to the app (lot 4: create an authorization from WhatsApp). */
data class SharedContact(val name: String?, val number: String?)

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

    /** The contact name in the subject of an exported WhatsApp chat. */
    fun fromSubject(subject: String?): SharedContact? {
        val s = subject?.trim() ?: return null
        return subjectPatterns.firstNotNullOfOrNull { it.find(s)?.groupValues?.get(1)?.trim() }
            ?.takeIf { it.isNotEmpty() }?.let { SharedContact(it, null) }
    }

    /** Shared plain text that is just a phone number. */
    fun fromText(text: String?): SharedContact? {
        val t = text?.trim() ?: return null
        return VipMessageNotificationPolicy.phoneNumberIn(t)?.let { SharedContact(null, it) }
    }

    private fun unescape(s: String?) = s?.replace("\\,", ",")?.replace("\\;", ";")?.replace("\\\\", "\\")
}
