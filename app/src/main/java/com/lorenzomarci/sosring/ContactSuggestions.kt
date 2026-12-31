package com.lorenzomarci.sosring

import android.content.Context
import android.provider.CallLog
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.util.Log

data class BookContact(val name: String, val numbers: List<String>, val starred: Boolean)

/** The people offered first in the panel. Read on the phone, never stored. */
object ContactSuggestions {
    const val LIMIT = 8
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

    private fun key(number: String) = PhoneUtils.normalize(number).takeLast(9)

    /** Slow: not on the main thread. */
    fun load(context: Context, used: List<AccessPerson>): List<AccessPerson> = try {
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
        context.contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.NUMBER), null, null,
            CallLog.Calls.DATE + " DESC")?.use { c ->
            while (called.size < CALLS_READ && c.moveToNext()) c.getString(0)?.takeIf { it.isNotBlank() }?.let { called += it }
        }
        rank(used, rows.values.toList(), called)
    } catch (e: SecurityException) {
        Log.w("SOSRing", "Contacts or call log not allowed: no suggestion")
        rank(used, emptyList(), emptyList())
    }
}
