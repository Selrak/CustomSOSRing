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

    @Test fun aCallToTheInactiveAccountIsRecognisedByItsTag() {
        val tag = "0123ABCDringing_call4567"
        assertTrue(AppCallPolicy.isInactiveAccountCall("com.whatsapp", "call", 0, tag))
        assertFalse("active account", AppCallPolicy.isInactiveAccountCall("com.whatsapp", "call", 1, tag))
        assertFalse("missed", AppCallPolicy.isInactiveAccountCall("com.whatsapp", null, 0, "missed_calls4567"))
        assertFalse("other call notification", AppCallPolicy.isInactiveAccountCall("com.whatsapp", "call", 0, null))
        assertFalse("other app", AppCallPolicy.isInactiveAccountCall("com.example", "call", 0, tag))
        assertFalse("not an active account's call", AppCallPolicy.isIncomingCall("com.whatsapp", "call", 0, false))
    }

    /** Every way of writing the number, in the notification and in the VIP list. */
    @Test fun aVipIsRecognisedInTheTextWhateverTheNumberFormat() {
        fun check(formats: List<String>, other: String) {
            for (shown in formats) for (saved in formats) {
                for (sentence in listOf("Appel vocal de $shown", "Appel vidéo de $shown", "Voice call from $shown", "$shown ruft an")) {
                    val caller = AppCallPolicy.callerIn(sentence, emptyList(), noContact)
                    val vip = VipContact("Camille", saved)
                    assertEquals("[$sentence] / [$saved]", vip, AppCallPolicy.vip(caller, listOf(VipContact("Sam", other), vip)))
                }
            }
        }
        check(listOf("+33612345678", "+33 6 12 34 56 78", "0033612345678", "0033 6 12 34 56 78", "0612345678", "06 12 34 56 78",
            "06.12.34.56.78", "06-12-34-56-78", "+33 (0)6 12 34 56 78", "+33\u00a06\u00a012\u00a034\u00a056\u00a078",
            "+33\u202f6\u202f12\u202f34\u202f56\u202f78", "\u202a+33 6 12 34 56 78\u202c", "\u2066+33\u00a06 12 34 56 78\u2069",
            "\u200e06 12 34 56 78\u200e", "06\u201112\u201134\u201156\u201178"), "+33612345679")
        check(listOf("+4915123456789", "+49 151 23456789", "+49 1512 3456789", "004915123456789", "0049 151 23456789", "015123456789",
            "0151 23456789", "\u202a+49\u00a0151\u00a023456789\u202c", "0151\u202f23456789"), "+4915123456780")
    }

    @Test fun theCallerInTheTextCanBeAName() {
        val contacts = { n: String -> if (n == "Anne Camille") setOf("0612345678") else emptySet() }
        assertEquals(AppCaller("Anne Camille", setOf("0612345678")), AppCallPolicy.callerIn("Appel vocal de Anne Camille", listOf("Camille"), contacts))
        assertEquals("not a contact", AppCaller("Zoé 2", emptySet()), AppCallPolicy.callerIn("Appel vocal de \u2068Zoé 2\u2069", emptyList(), noContact))
        assertEquals(AppCaller("Alex", emptySet()), AppCallPolicy.callerIn("Appel vidéo d’Alex", emptyList(), noContact))
        assertEquals("other wording, longest first", AppCaller("Anne Camille", setOf("0612345678")),
            AppCallPolicy.callerIn("Voice call from Anne Camille", listOf("Camille"), contacts))
        assertEquals("other wording, VIP only", AppCaller("camille", emptySet()), AppCallPolicy.callerIn("Voice call from camille", listOf("Camille"), noContact))
        for (text in listOf(null, "", "Voice call from Alex", "Appel vocal de "))
            assertEquals("[$text]", AppCaller(null, emptySet()), AppCallPolicy.callerIn(text, listOf("Camille"), noContact))
    }

    /** The notification outlives the call: a new call right after it goes is a second call. */
    @Test fun afterANotifiedCallTheNextOneAlwaysCounts() {
        val t = RepeatCallTracker()
        fun ring(now: Long) = t.onRinging("camille", true, now, 300_000, CallAlertMode.SECOND, 100, false)
        assertFalse(ring(0)!!.shouldRing)
        t.onIdle(null)
        assertTrue(ring(500)!!.shouldRing)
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
