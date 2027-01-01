package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentCallersTest {
    private val book = listOf("Camille" to "+33600000001", "Sam" to "+33600000002", "Alix" to "+33600000003", "Lou" to "+33600000004")
        .map { (name, number) -> BookContact(name, listOf(number), false) }

    private fun offered(vararg calls: RecentCall, ranked: List<AccessPerson> = emptyList()) =
        ContactSuggestions.withRecent(ranked, book, calls.toList()).map { it.name.ifEmpty { it.numbers.first() } }

    @Test fun theLastThreePeopleLatestFirst() = assertEquals(listOf("Lou", "Alix", "Sam"), offered(
        RecentCall(1, "0600000001"), RecentCall(2, "0600000002"), RecentCall(3, "0600000003"), RecentCall(4, "0600000004")))

    @Test fun severalCallsOfOnePersonCountOnce() = assertEquals(listOf("Lou", "Sam", "Camille"), offered(
        RecentCall(1, "0600000001"), RecentCall(2, "0600000002"), RecentCall(3, "0600000004"), RecentCall(4, null, "lou"), RecentCall(5, "+33600000004")))

    @Test fun aWhatsAppCallCountsByName() {
        assertEquals(listOf("Camille"), offered(RecentCall(1, null, "CAMILLE")))
        assertEquals("nobody to offer", emptyList<String>(), offered(RecentCall(1, null, "Inconnu"), RecentCall(2, null), RecentCall(3, "")))
    }

    @Test fun anUnknownNumberIsOffered() = assertEquals(listOf("+33600000009"), offered(RecentCall(1, "+33600000009")))

    @Test fun someoneAlreadyOfferedIsNotRepeated() {
        val ranked = listOf(AccessPerson("Cam", listOf("0600000001")), AccessPerson("Sam", emptyList()))
        assertEquals(listOf("Cam", "Sam", "Alix"), offered(RecentCall(1, "0600000004"), RecentCall(2, "0600000003"),
            RecentCall(3, "0600000002"), RecentCall(4, "0600000001"), ranked = ranked))
    }

    @Test fun theyAreAddedToTheEight() {
        val ranked = (1..ContactSuggestions.LIMIT).map { AccessPerson("Ami$it", emptyList()) }
        assertEquals(ContactSuggestions.LIMIT + 1, offered(RecentCall(1, "0600000004"), ranked = ranked).size)
    }
}
