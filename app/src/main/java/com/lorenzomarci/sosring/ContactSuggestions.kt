package com.lorenzomarci.sosring

import android.content.Context
import android.provider.CallLog
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.util.Log

data class BookContact(val name: String, val numbers: List<String>, val starred: Boolean)

/** A call, whatever its kind: from the phone's log with a number, or a WhatsApp call from ours with a name. */
data class RecentCall(val at: Long, val number: String?, val name: String? = null)

/** The people offered first in the panel. Read on the phone, never stored. */
object ContactSuggestions {
    const val LIMIT = 8
    const val RECENT = 3
    private const val CALLS_READ = 300
    private const val STAR_WEIGHT = 5

    /** Those already used in an access or shortcut, then the most called; a favourite counts as a few calls. */
    fun rank(used: List<AccessPerson>, book: List<BookContact>, calledNumbers: List<String>, limit: Int = LIMIT): List<AccessPerson> {
        val calls = calledNumbers.groupingBy(::key).eachCount()
        val called = book.map { c -> c to c.numbers.map(::key).distinct().sumOf { calls[it] ?: 0 } + if (c.starred) STAR_WEIGHT else 0 }
            .filter { it.second > 0 }.sortedByDescending { it.second }.map { AccessPerson(it.first.name, it.first.numbers) }
        return (used + called).filter { it.name.isNotBlank() || it.numbers.isNotEmpty() }
            .distinctBy { TemporaryAuthorizationPolicy.normalizeName(it.name).ifEmpty { it.numbers.first() } }.take(limit)
    }

    /** The [RECENT] last different people on the phone, after the others, if not already among them. Unknown numbers included. */
    fun withRecent(ranked: List<AccessPerson>, book: List<BookContact>, calls: List<RecentCall>): List<AccessPerson> {
        val recent = calls.sortedByDescending { it.at }.mapNotNull { c ->
            val number = c.number?.takeIf { n -> n.any(Char::isDigit) }
            val known = if (number != null) book.firstOrNull { b -> b.numbers.any { key(it) == key(number) } }
                else c.name?.let { n -> book.firstOrNull { same(it.name, n) } }
            known?.let { AccessPerson(it.name, it.numbers) } ?: number?.let { AccessPerson("", listOf(it)) }
        }
        return ranked + recent.fold(emptyList<AccessPerson>()) { kept, p -> if (kept.any { samePerson(it, p) }) kept else kept + p }
            .take(RECENT).filter { p -> ranked.none { samePerson(it, p) } }
    }

    private fun same(a: String, b: String) = TemporaryAuthorizationPolicy.normalizeName(a).let { it.isNotEmpty() && it == TemporaryAuthorizationPolicy.normalizeName(b) }

    private fun samePerson(a: AccessPerson, b: AccessPerson) =
        same(a.name, b.name) || a.numbers.any { n -> b.numbers.any { key(it) == key(n) } }

    private fun key(number: String) = PhoneUtils.normalize(number).takeLast(9)

    /**
     * Slow: not on the main thread. [log]: our event log. Android's has only some of the missed WhatsApp
     * calls; nothing tells of those made from WhatsApp.
     */
    fun load(context: Context, used: List<AccessPerson>, log: List<LogEvent>): List<AccessPerson> = try {
        val rows = mutableMapOf<Long, BookContact>()
        context.contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.STARRED),
            null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1) ?: continue
                val number = c.getString(2) ?: continue
                val known = rows[c.getLong(0)]
                val numbers = known?.numbers.orEmpty()
                rows[c.getLong(0)] = BookContact(name, if (numbers.any { PhoneUtils.matches(it, number) }) numbers else numbers + number, c.getInt(3) != 0)
            }
        }
        val called = mutableListOf<String>()
        val recent = log.filter { it.kind == EventKind.CALL && it.app != null && it.group == null && it.who != null }
            .mapTo(mutableListOf()) { RecentCall(it.at, null, it.who) }
        context.contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.TYPE), null, null,
            CallLog.Calls.DATE + " DESC")?.use { c ->
            while (called.size < CALLS_READ && c.moveToNext()) c.getString(0)?.takeIf { it.isNotBlank() }?.let {
                called += it
                if (c.getInt(2) != CallLog.Calls.BLOCKED_TYPE) recent += RecentCall(c.getLong(1), it)
            }
        }
        rows.values.toList().let { book -> withRecent(rank(used, book, called), book, recent) }
    } catch (e: SecurityException) {
        Log.w("SOSRing", "Contacts or call log not allowed: no suggestion")
        rank(used, emptyList(), emptyList())
    }
}
