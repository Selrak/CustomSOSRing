package com.lorenzomarci.sosring

import org.junit.Assert.*
import org.junit.Test

class AppCallPolicyTest {
    private val noContact = { _: String -> emptySet<String>() }
    private val night = NightHours.DEFAULT
    private val camille = VipContact("Camille", "+33612345678")

    private fun access(id: String, name: String, number: String?, mode: TemporaryCallMode, activated: Long, end: Long? = null) =
        TemporaryAuthorization(id = id, people = listOf(AccessPerson(name, listOfNotNull(number))), apps = MessageApp.entries.toSet(),
            startMillis = activated, endMillis = end, callMode = mode, activatedMillis = activated)

    @Test fun onlyAnIncomingOneToOneWhatsAppCallCounts() {
        assertTrue(AppCallPolicy.isIncomingCall("com.whatsapp", "call", 1, false))
        assertFalse("in progress", AppCallPolicy.isIncomingCall("com.whatsapp", "call", 2, false))
        assertFalse("group", AppCallPolicy.isIncomingCall("com.whatsapp", "call", 1, true))
        assertFalse("missed", AppCallPolicy.isIncomingCall("com.whatsapp", "missed_call", 0, false))
        assertFalse("other app", AppCallPolicy.isIncomingCall("com.example", "call", 1, false))
    }

    @Test fun titleIsANumberOrAName() {
        assertEquals(AppCaller(null, setOf("+33 6 12 34 56 78")), AppCallPolicy.caller("+33 6 12 34 56 78", noContact))
        assertEquals(AppCaller("Camille D.", setOf("0612345678")), AppCallPolicy.caller(" Camille D. ") { setOf("0612345678") })
        assertNull(AppCallPolicy.caller("  ", noContact))
        assertNull(AppCallPolicy.caller(null, noContact))
    }

    @Test fun vipIsFoundByNumberThenByName() {
        val vips = listOf(VipContact("Sam", "+33600000001"), camille)
        assertEquals(camille, AppCallPolicy.vip(AppCaller(null, setOf("06 12 34 56 78")), vips))
        assertEquals("other name, same number", camille, AppCallPolicy.vip(AppCaller("Camille DURAND", setOf("0612345678")), vips))
        assertEquals("not in the contacts", camille, AppCallPolicy.vip(AppCaller("CAMILLE", emptySet()), vips))
        assertNull(AppCallPolicy.vip(AppCaller("Alex", setOf("+33699999999")), vips))
    }

    @Test fun aVipWithSeveralNumbersIsStillFound() {
        val two = listOf(camille, VipContact("Camille", "+33698765432"))
        assertNotNull(AppCallPolicy.vip(AppCaller("Camille", setOf("+33612345678", "+33698765432")), two))
    }

    @Test fun accessAppliesByNumberElseByName() {
        val list = listOf(access("a", "Cam", "+33612345678", TemporaryCallMode.VIBRATE_ONLY, 10))
        assertEquals(TemporaryCallMode.VIBRATE_ONLY, AppCallPolicy.callMode(AppCaller("Camille", setOf("0612345678")), list, 50, night))
        assertEquals(TemporaryCallMode.VIBRATE_ONLY, AppCallPolicy.callMode(AppCaller("cam", emptySet()), list, 50, night))
        assertEquals(TemporaryCallMode.NONE, AppCallPolicy.callMode(AppCaller("Alex", setOf("+33699999999")), list, 50, night))
    }

    @Test fun lastActivatedAccessWinsAndAnEndedOneIsIgnored() {
        val list = listOf(access("a", "Camille", null, TemporaryCallMode.RING_AND_VIBRATE, 10),
            access("b", "Camille", null, TemporaryCallMode.VIBRATE_ONLY, 20, end = 100))
        assertEquals(TemporaryCallMode.VIBRATE_ONLY, AppCallPolicy.callMode(AppCaller("Camille", emptySet()), list, 50, night))
        assertEquals(TemporaryCallMode.RING_AND_VIBRATE, AppCallPolicy.callMode(AppCaller("Camille", emptySet()), list, 150, night))
    }

    /** A WhatsApp call then an ordinary one: two calls. The first ring signal has no number. */
    @Test fun whatsAppCallCountsTowardsTheSecondCall() {
        val t = RepeatCallTracker()
        fun ring(key: String?, now: Long) = t.onRinging(key, true, now, 300_000, CallAlertMode.SECOND, 100, false)
        assertNull(ring(null, 0))
        assertFalse(ring("camille", 300)!!.shouldRing)
        t.onIdle(10_000)
        assertTrue(ring("camille", 60_000)!!.shouldRing)
    }

    @Test fun anUnknownCallerAlertsLikeAShortAccessOnly() {
        val hour = 3_600_000L; val now = 10 * hour
        fun mode(vararg a: TemporaryAuthorization) = AppCallPolicy.unknownCallMode(a.toList(), now, night)
        val short = access("a", "Camille", null, TemporaryCallMode.VIBRATE_ONLY, now - hour, now + hour)
        assertEquals(TemporaryCallMode.VIBRATE_ONLY, mode(short))
        assertEquals("a whole day", TemporaryCallMode.VIBRATE_ONLY, mode(short.copy(endMillis = short.startMillis + 24 * hour)))
        assertEquals("longer", TemporaryCallMode.NONE, mode(short.copy(endMillis = short.startMillis + 24 * hour + 1)))
        assertEquals("no end", TemporaryCallMode.NONE, mode(short.copy(endMillis = null)))
        assertEquals("over", TemporaryCallMode.NONE, mode(short.copy(endMillis = now - 1)))
        assertEquals("stopped", TemporaryCallMode.NONE, mode(short.copy(stoppedMillis = now - 1)))
        assertEquals("messages only", TemporaryCallMode.NONE, mode(short.copy(callMode = TemporaryCallMode.NONE)))
        assertEquals("the last activated", TemporaryCallMode.RING_AND_VIBRATE,
            mode(short, access("b", "Sam", null, TemporaryCallMode.RING_AND_VIBRATE, now - 1, now + hour)))
    }
}
