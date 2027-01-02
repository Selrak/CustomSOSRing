package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EventLogPolicyTest {
    private val now = 1_000_000_000_000L
    private val minute = 60_000L

    private fun access(id: String = "a", name: String = "Camille", start: Long = now - minute, end: Long? = now + 60 * minute,
                       calls: TemporaryCallMode = TemporaryCallMode.VIBRATE_ONLY) = TemporaryAuthorization(
        id, listOf(AccessPerson(name, listOf("0600000001"))), setOf(MessageApp.WHATSAPP), start, end,
        TemporaryMessageAlert.VIBRATE_ONLY, calls, activatedMillis = now - 2 * minute)

    private fun kinds(before: List<TemporaryAuthorization>, after: List<TemporaryAuthorization>) =
        EventLogPolicy.accessChanges(before, after, now).map { it.kind }

    @Test fun aNumberIsNeverKept() {
        assertNull(EventLogPolicy.safeName("+33 6 00 00 00 01"))
        assertNull(EventLogPolicy.safeName("(06) 00.00-00 01"))
        assertNull(EventLogPolicy.safeName("36034"))
        assertNull(EventLogPolicy.safeName("  "))
        assertNull(EventLogPolicy.safeName(null))
        assertEquals("Paul …", EventLogPolicy.safeName("Paul 0600000001"))
        assertEquals("Foot 2026", EventLogPolicy.safeName("Foot 2026"))
        assertEquals("❤️", EventLogPolicy.safeName("❤️"))
        val nameless = access().copy(people = listOf(AccessPerson("", listOf("0600000001")), AccessPerson("Sam", emptyList())))
        assertEquals(listOf(EventLogPolicy.UNNAMED, "Sam"), EventLogPolicy.people(nameless))
        assertEquals(listOf(EventLogPolicy.EVERYONE), EventLogPolicy.people(nameless.copy(everyone = true)))
    }

    @Test fun everyFieldIsKept() {
        val e = LogEvent(now, EventKind.CALL, "call:1", "Camille", true, true, MessageApp.WHATSAPP, true, true, EventReason.NIGHT,
            listOf("Sam", EventLogPolicy.UNNAMED), 2, 40, now, now + 1, CallEnding.ANSWERED, true)
        assertEquals(e, EventLogCodec.decode(EventLogCodec.encode(e)))
        val small = LogEvent(now, EventKind.PAUSED)
        assertEquals(small, EventLogCodec.decode(EventLogCodec.encode(small)))
        assertNull(EventLogCodec.decode("{\"at\":12,\"ki"))
        assertNull(EventLogCodec.decode("{\"at\":12,\"kind\":\"LATER\"}"))
    }

    @Test fun theLastVersionOfAnEventStays() {
        val ringing = LogEvent(now, EventKind.CALL, "call:1")
        val other = LogEvent(now - minute, EventKind.PAUSED)
        val old = LogEvent(now - EventLogPolicy.KEEP_MS - 1, EventKind.PAUSED)
        val ended = ringing.copy(ending = CallEnding.UNANSWERED)
        assertEquals(listOf(other, ended), EventLogPolicy.merge(listOf(old, ringing, other, ended), now))
        assertEquals(2, EventLogPolicy.merge(listOf(other, other), now).size)
    }

    @Test fun essentialLeavesOutOtherPeoplesMessages() {
        val message = LogEvent(now, EventKind.MESSAGE, who = "Sam", why = EventReason.NO_ACCESS)
        assertFalse(EventLogPolicy.isEssential(message))
        assertTrue(EventLogPolicy.isEssential(message.copy(vip = true)))
        assertTrue(EventLogPolicy.isEssential(message.copy(vibrates = true, why = null)))
        assertTrue(EventLogPolicy.isEssential(message.copy(access = listOf("Sam"), why = EventReason.PAUSED)))
        assertTrue(EventLogPolicy.isEssential(message.copy(why = EventReason.NIGHT)))
        assertTrue(EventLogPolicy.isEssential(message.copy(kind = EventKind.CALL)))
    }

    @Test fun aRepeatedAnnouncementDoesNotHideTheAlert() {
        val rang = LogEvent(now, EventKind.CALL, "c", rings = true, access = listOf("Camille"))
        val again = LogEvent(now + 300, EventKind.CALL, "c", who = "Camille", why = EventReason.ALREADY_ALERTING)
        assertEquals(rang.copy(who = "Camille"), EventLogPolicy.sameCall(rang, again))
        val silent = rang.copy(rings = false, access = null, why = EventReason.NO_ACCESS)
        assertEquals(again.copy(at = now, vibrates = true), EventLogPolicy.sameCall(silent, again.copy(vibrates = true)))
    }

    @Test fun changesOfTheAccesses() {
        val a = access()
        assertEquals(listOf(EventKind.ACCESS_ADDED), kinds(emptyList(), listOf(a)))
        assertEquals(emptyList<EventKind>(), kinds(listOf(a), listOf(a)))
        assertEquals(listOf(EventKind.ACCESS_EXTENDED), kinds(listOf(a), listOf(TemporaryAccessRules.extend(a, AccessExtension.Minutes(30), now))))
        assertEquals(listOf(EventKind.ACCESS_STOPPED), kinds(listOf(a), listOf(TemporaryAccessRules.stop(a, now))))
        assertEquals(listOf(EventKind.ACCESS_CHANGED), kinds(listOf(a), listOf(a.copy(callMode = TemporaryCallMode.RING_ONLY))))
        assertEquals(listOf(EventKind.ACCESS_CHANGED), kinds(listOf(a), listOf(a.copy(endMillis = now + minute))))
        assertEquals(listOf(EventKind.ACCESS_DELETED), kinds(listOf(a), emptyList()))
        val over = access(end = now - 1)
        assertEquals("the list forgets it", emptyList<EventKind>(), kinds(listOf(over), emptyList()))
        assertEquals(listOf(EventKind.ACCESS_RESTARTED), kinds(listOf(over), listOf(TemporaryAccessRules.extend(over, AccessExtension.Minutes(30), now))))
        val planned = EventLogPolicy.accessChanges(emptyList(), listOf(a.copy(startMillis = now + minute)), now).single()
        assertEquals(now + minute, planned.from)
        assertTrue(planned.vibrates && !planned.rings)
    }

    @Test fun whatPassesByItself() {
        val ended = access("e", start = now - 90 * minute, end = now - minute).copy(activatedMillis = now - 90 * minute)
        val planned = access("p", start = now - minute)
        val events = EventLogPolicy.passed(listOf(ended, planned, ended.copy(id = "s", stoppedMillis = now - 5 * minute)), now - 3, now)
        assertEquals(listOf(EventKind.ACCESS_ENDED, EventKind.ACCESS_STARTED, EventKind.PAUSE_ENDED), events.map { it.kind })
        assertEquals(listOf(now - minute, now - minute, now - 3), events.map { it.at })
        assertEquals(0, EventLogPolicy.passed(emptyList(), 0, now).size)
        assertEquals(0, EventLogPolicy.passed(emptyList(), PausePolicy.UNTIL_LIFTED, now).size)
    }

    @Test fun whyACallStaysSilent() {
        fun why(vararg a: TemporaryAuthorization) = EventLogPolicy.whyNoCall(a.toList(), now) { it.covers("0600000001") }
        assertEquals(EventReason.NO_ACCESS, why())
        assertEquals(EventReason.CALLS_OFF, why(access(calls = TemporaryCallMode.NONE)))
        assertEquals(EventReason.NIGHT, why(access().copy(exceptNight = true)))
        assertEquals(EventReason.NO_ACCESS, why(access(end = now - 1)))
    }

    @Test fun whyAMessageStaysSilent() {
        fun why(vip: Boolean, a: TemporaryAuthorization, night: Boolean = false) =
            EventLogPolicy.whyNoMessage(vip, listOf(a), MessageApp.TELEGRAM) { l -> l.any { MessageApp.TELEGRAM in it.apps && !(night && it.exceptNight) && it.name == "Camille" } }
        assertEquals(EventReason.MESSAGES_OFF, why(false, access()))
        assertEquals(EventReason.NIGHT, why(false, access().copy(apps = setOf(MessageApp.TELEGRAM), exceptNight = true), night = true))
        assertEquals(EventReason.NO_ACCESS, why(false, access(name = "Sam")))
        assertEquals(EventReason.VIP_MESSAGE, why(true, access(name = "Sam")))
    }

    @Test fun vipsAddedAndRemoved() {
        val a = VipContact("Camille", "0600000001"); val b = VipContact("Sam", "0600000002")
        assertEquals(listOf(EventKind.VIP_ADDED to "Sam", EventKind.VIP_REMOVED to "Camille"),
            EventLogPolicy.vipChanges(listOf(a), listOf(b), now).map { it.kind to it.who })
        assertEquals(0, EventLogPolicy.vipChanges(listOf(a), listOf(a.copy(number = "+33600000001")), now).size)
    }

    @Test fun onePersonHasOneNameWhateverTheApp() {
        val n = "+33600000001"
        val vip = listOf(AccessPerson("Maman", listOf(n)))
        val access = listOf(AccessPerson("Sam", listOf(n)))
        fun name(vips: List<AccessPerson>, people: List<AccessPerson>, numbers: List<String>, card: String?, shown: String?) =
            EventLogPolicy.personName(vips, people, numbers, card, shown)
        assertEquals("Maman", name(vip, access, listOf("0600000001"), "Sam Longnom", "Sammy"))
        assertEquals("Sam", name(emptyList(), access, listOf(n), "Sam Longnom", "Sammy"))
        assertEquals("Sam", name(emptyList(), access, emptyList(), null, "SAM"))
        assertEquals("Sam Longnom", name(emptyList(), emptyList(), listOf(n), "Sam Longnom", "Sammy"))
        assertEquals("Sammy", name(vip, emptyList(), listOf("+33600000002"), null, "Sammy"))
        assertEquals("Sam Longnom", name(listOf(AccessPerson(n, listOf(n))), emptyList(), listOf(n), "Sam Longnom", null))
        assertNull(name(emptyList(), emptyList(), listOf(n), null, n))
    }
}
