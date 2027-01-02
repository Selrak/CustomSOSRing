package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonPolicyTest {
    private val mobile = "+33600000001"
    private val work = "+33600000002"
    private val home = "+33100000003"
    private val other = "+33600000004"
    private val sam = setOf(mobile, work, home)
    private val camille = setOf(other, home)

    private fun book(vararg cards: Set<String>): (String) -> List<Set<String>> =
        { n -> cards.filter { card -> card.any { PhoneUtils.matches(it, n) } } }

    @Test fun anyNumberOfTheCardIsThePerson() {
        assertEquals(setOf("0600000002", mobile, home), PersonPolicy.numbersOf("0600000002", book(sam)))
    }

    @Test fun aNumberWithoutCardStandsForItself() {
        assertEquals(setOf(other), PersonPolicy.numbersOf(other, book(sam)))
    }

    @Test fun aFamilyLandlineDoesNotMixTwoPeople() {
        val cards = book(sam, camille)
        assertEquals(setOf(mobile, work), PersonPolicy.numbersOf(mobile, cards))
        assertEquals(setOf(other), PersonPolicy.numbersOf(other, cards))
        assertEquals(listOf(mobile, work), PersonPolicy.own(sam, cards))
    }

    @Test fun theSameCardTwiceIsOnePerson() {
        assertFalse(PersonPolicy.isShared(listOf(sam, setOf(home))))
        assertTrue(PersonPolicy.isShared(listOf(sam, camille)))
    }

    @Test fun anAnsweredCallFromTheSenderEndsTheReminder() {
        val p = PendingEscalation("k", "a", 0, false, MessageApp.WHATSAPP, "Samy")
        val people = listOf(AccessPerson("Samy", listOf(mobile)))
        fun sender(pending: PendingEscalation, name: String?, vararg n: String) =
            ReminderPolicy.isSender(pending, people, emptySet(), AppCaller(name, n.toSet()))
        assertTrue(sender(p, null, "0600000001"))
        assertTrue(sender(p, "SAMY"))
        assertFalse(sender(p, null, other))
        assertFalse(sender(p, null))
    }

    @Test fun beforeTheUnlockEveryNumberIsTheSameVip() {
        val config = LockedBootConfig(true, CallAlertMode.SECOND, 5, 100, listOf(LockedBootVip(mobile, CallAlertMode.INHERIT, listOf(work))))
        val read = DirectBootSnapshot.decode(DirectBootSnapshot.encode(config))
        assertEquals(config, read)
        assertEquals(mobile, DirectBootSnapshot.match(read!!, "0600000002")?.first?.number)
    }
}
