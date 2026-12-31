package com.lorenzomarci.sosring

import com.lorenzomarci.sosring.TemporaryAuthorizationPolicy.Match
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TemporaryAuthorizationTest {
    private val wa = setOf(MessageApp.WHATSAPP)
    private fun auth(id: String, name: String, number: String? = null, start: Long = 0, end: Long? = 1_000,
                     apps: Set<MessageApp> = wa, calls: TemporaryCallMode = TemporaryCallMode.NONE, revoked: Boolean = false) =
        TemporaryAuthorization(id, name, listOfNotNull(number), apps, start, end, callMode = calls, stoppedMillis = if (revoked) 0L else null)

    private fun found(a: TemporaryAuthorization) = Match.Found(a, a.people.single())

    // --- activity window
    @Test fun windowIsStartInclusiveEndExclusive() {
        val a = auth("a", "Jean", start = 100, end = 200)
        assertFalse(TemporaryAuthorizationPolicy.isActive(a, 99))
        assertTrue(TemporaryAuthorizationPolicy.isActive(a, 100))
        assertTrue(TemporaryAuthorizationPolicy.isActive(a, 199))
        assertFalse(TemporaryAuthorizationPolicy.isActive(a, 200))
    }

    @Test fun endlessWindowLastsUntilRevoked() {
        assertTrue(TemporaryAuthorizationPolicy.isActive(auth("a", "Jean", end = null), Long.MAX_VALUE - 1))
        assertFalse(TemporaryAuthorizationPolicy.isActive(auth("a", "Jean", end = null, revoked = true), 10))
    }

    // --- recognising a message
    @Test fun nameMatchIgnoresCaseAccentsSpacesAndInvisibleMarks() {
        val list = listOf(auth("a", "Hélène  Dupont"))
        assertEquals(found(list[0]),
            TemporaryAuthorizationPolicy.matchMessage(list, 10, MessageApp.WHATSAPP, "\u2068helene dupont\u2069", null, null))
    }

    @Test fun unknownNameExpiredOrOtherAppDoesNotMatch() {
        val list = listOf(auth("a", "Paul", end = 5), auth("b", "Marie", apps = setOf(MessageApp.SMS)))
        assertEquals(Match.None, TemporaryAuthorizationPolicy.matchMessage(list, 10, MessageApp.WHATSAPP, "Paul", null, null))
        assertEquals(Match.None, TemporaryAuthorizationPolicy.matchMessage(list, 10, MessageApp.WHATSAPP, "Marie", null, null))
        assertEquals(Match.None, TemporaryAuthorizationPolicy.matchMessage(list, 10, MessageApp.WHATSAPP, "Inconnu", null, null))
    }

    @Test fun smsMatchesBySenderNumberInAnyFormat() {
        val list = listOf(auth("a", "Marie", number = "+33612345678", apps = setOf(MessageApp.SMS)))
        assertEquals(found(list[0]), TemporaryAuthorizationPolicy.matchMessage(list, 10, MessageApp.SMS, null, "06 12 34 56 78", null))
    }

    // --- calls during the window
    @Test fun callsPassOnlyWhenTheOptionIsOnAndTheWindowActive() {
        val list = listOf(auth("a", "Paul", number = "+33612345678", calls = TemporaryCallMode.VIBRATE_ONLY, end = 100))
        assertEquals(TemporaryCallMode.VIBRATE_ONLY, TemporaryAuthorizationPolicy.callMode(list, 50, "0612345678"))
        assertEquals(TemporaryCallMode.NONE, TemporaryAuthorizationPolicy.callMode(list, 150, "0612345678"))
        assertEquals(TemporaryCallMode.NONE, TemporaryAuthorizationPolicy.callMode(listOf(auth("b", "X", number = "+33612345678")), 50, "0612345678"))
    }

    // --- escalating reminder
    @Test fun alertCountIsDurationOverFrequencyPlusFirst() {
        assertEquals(4, EscalationPlan.alertCount(EscalationSettings(6, 2)))
        assertEquals(1, EscalationPlan.alertCount(EscalationSettings(0, 2)))
    }

    @Test fun volumesRiseFromNormalTo100() {
        val steps = EscalationPlan.steps(EscalationSettings(6, 2))
        assertEquals(listOf(0, 2, 4, 6), steps.map { it.afterMinutes })
        assertEquals(EscalationPlan.FIRST_VOLUME_PERCENT, steps.first().volumePercent)
        assertEquals(100, steps.last().volumePercent)
        assertTrue(steps.zipWithNext().all { (a, b) -> b.volumePercent > a.volumePercent })
    }

    @Test fun afterMaximumDefaultsDependOnVipStatus() {
        val s = EscalationSettings(6, 2)
        assertEquals(EscalationStep(8, 100), EscalationPlan.next(s, contactIsVip = true, elapsedMinutes = 6))
        assertNull(EscalationPlan.next(s, contactIsVip = false, elapsedMinutes = 6))
        assertEquals(EscalationStep(4, 80), EscalationPlan.next(s, contactIsVip = false, elapsedMinutes = 2))
    }

    @Test fun explicitAfterMaximumOverridesTheDefault() {
        assertNull(EscalationPlan.next(EscalationSettings(6, 2, AfterMaximum.STOP), true, 6))
        assertEquals(EscalationStep(10, 100), EscalationPlan.next(EscalationSettings(6, 2, AfterMaximum.CONTINUE), false, 8))
    }

    // --- storage
    @Test fun codecRoundTrip() {
        val list = listOf(
            auth("a", "Hélène", number = "+33612345678", end = null, apps = setOf(MessageApp.WHATSAPP, MessageApp.SMS),
                calls = TemporaryCallMode.RING_AND_VIBRATE).copy(escalation = EscalationSettings(30, 5, AfterMaximum.STOP)),
            auth("b", "Paul", revoked = true)
        )
        assertEquals(list, TemporaryAuthorizationCodec.decode(TemporaryAuthorizationCodec.encode(list)))
        assertEquals(emptyList<TemporaryAuthorization>(), TemporaryAuthorizationCodec.decode("broken"))
    }

    @Test fun volumeAtFollowsTheStepsThenContinuesOrStops() {
        val s = EscalationSettings(6, 2)
        assertEquals(EscalationPlan.FIRST_VOLUME_PERCENT, EscalationPlan.volumeAt(s, false, 0))
        assertEquals(80, EscalationPlan.volumeAt(s, false, 4))
        assertEquals(100, EscalationPlan.volumeAt(s, false, 6))
        assertEquals(100, EscalationPlan.volumeAt(s, false, 7))
        assertNull(EscalationPlan.volumeAt(s, false, 8))
        assertEquals(100, EscalationPlan.volumeAt(s, true, 8))
    }

    @Test fun oneAuthorizationCoversSeveralNumbers() {
        val a = auth("a", "Marie").copy(people = listOf(AccessPerson("Marie", listOf("+33612345678", "+4915123456789"))),
            apps = setOf(MessageApp.SMS), callMode = TemporaryCallMode.VIBRATE_ONLY)
        assertEquals(TemporaryCallMode.VIBRATE_ONLY, TemporaryAuthorizationPolicy.callMode(listOf(a), 10, "0151 23456789"))
        assertEquals(found(a), TemporaryAuthorizationPolicy.matchMessage(listOf(a), 10, MessageApp.SMS, null, "06 12 34 56 78", null))
    }

    @Test fun legacySingleNumberIsRead() {
        val list = TemporaryAuthorizationCodec.decode("""[{"id":"x","name":"M","number":"+33612345678","apps":["whatsapp"],"start":0}]""")
        assertEquals(listOf("+33612345678"), list.single().numbers)
    }
}
