package com.lorenzomarci.sosring

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.PhoneLookup
import android.util.Log

/**
 * One person, all their numbers: those of their contact card. A number on the cards of several people,
 * such as a family's landline, belongs to none of them: it never makes Sam's mobile pass for Camille's.
 */
object PersonPolicy {
    private fun has(numbers: Collection<String>, number: String) = numbers.any { PhoneUtils.matches(it, number) }

    /** On two cards that each hold a number the other lacks. One card within the other: the same person, twice. */
    fun isShared(owners: List<Set<String>>): Boolean = owners.indices.any { i ->
        (i + 1 until owners.size).any { j -> !owners[i].all { has(owners[j], it) } && !owners[j].all { has(owners[i], it) } }
    }

    /** The numbers that are this person's only; all of them if none is. [ownersOf]: the cards that hold a number. */
    fun own(numbers: Collection<String>, ownersOf: (String) -> List<Set<String>>): List<String> =
        if (numbers.size <= 1) numbers.toList() else numbers.filterNot { isShared(ownersOf(it)) }.ifEmpty { numbers.toList() }

    /** Who may be calling from [number]: that number, and the own numbers of each card that holds it. */
    fun numbersOf(number: String, ownersOf: (String) -> List<Set<String>>): Set<String> =
        setOf(number) + ownersOf(number).flatMap { card -> card.filterNot { has(listOf(number), it) || isShared(ownersOf(it)) } }
}

/** The same, read in the phone book. Without it, a number only stands for itself. */
object PersonNumbers {
    fun of(context: Context, number: String?): Set<String> =
        if (number.isNullOrBlank()) emptySet() else PersonPolicy.numbersOf(number, owners(context))

    fun own(context: Context, numbers: Collection<String>): List<String> = PersonPolicy.own(numbers, owners(context))

    /** Each number and each card is read once. */
    private fun owners(context: Context): (String) -> List<Set<String>> {
        val cards = HashMap<Long, Set<String>>()
        val known = HashMap<String, List<Set<String>>>()
        return { number ->
            known.getOrPut(number) {
                try {
                    val ids = rows(context, Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)), PhoneLookup.CONTACT_ID, null)
                    ids.mapNotNull(String::toLongOrNull).distinct().map { id ->
                        cards.getOrPut(id) { rows(context, Phone.CONTENT_URI, Phone.NUMBER, "${Phone.CONTACT_ID} = $id").toSet() }
                    }
                } catch (e: Exception) {
                    Log.w("SOSRing", "Contact card not readable: ${e.javaClass.simpleName}")
                    emptyList()
                }
            }
        }
    }

    private fun rows(context: Context, uri: Uri, column: String, where: String?): List<String> =
        context.contentResolver.query(uri, arrayOf(column), where, null, null)?.use { c ->
            generateSequence { if (c.moveToNext()) c else null }.mapNotNull { it.getString(0) }.filter { it.isNotBlank() }.toList()
        }.orEmpty()
}
