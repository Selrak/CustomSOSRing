package com.lorenzomarci.sosring

import com.lorenzomarci.sosring.TemporaryAuthorizationPolicy.Match
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId

class TemporaryAccessRulesTest {
    private val paris = ZoneId.of("Europe/Paris")
    private val vibrate = TemporaryMessageAlert.VIBRATE_ONLY
    private val sound = TemporaryMessageAlert.SOUND_AND_VIBRATE
    private val samNumber = "+33612345678"
    private val min = 60_000L

    /** Thursday 31 December 2026 is day 31; days above are in January 2027. */
    private fun at(day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, 12, 1, hour, minute).plusDays(day - 1L).atZone(paris).toInstant().toEpochMilli()

    private fun access(id: String, name: String, alert: TemporaryMessageAlert, start: Long, end: Long?, number: String? = samNumber) =
        TemporaryAuthorization(id, listOf(AccessPerson(name, listOfNotNull(number))), setOf(MessageApp.WHATSAPP, MessageApp.SMS),
            start, end, alert, if (alert == vibrate) TemporaryCallMode.VIBRATE_ONLY else TemporaryCallMode.RING_AND_VIBRATE)

    private fun everyone(id: String, alert: TemporaryMessageAlert, start: Long, end: Long?) =
        access(id, "", alert, start, end, null).copy(people = emptyList(), everyone = true)

    private fun whatsapp(list: List<TemporaryAuthorization>, now: Long, name: String? = "Sam", bound: String? = null, sent: Long = now) =
        (TemporaryAuthorizationPolicy.matchMessage(list, now, MessageApp.WHATSAPP, name, null, bound, messageMillis = sent, zone = paris)
            as? Match.Found)?.authorization?.id

    private fun call(list: List<TemporaryAuthorization>, now: Long, number: String? = samNumber) =
        TemporaryAuthorizationPolicy.callMode(list, now, number, zone = paris)

    // --- several accesses for the same person
    @Test fun theLastActivatedAppliesThenTheOtherResumes() {
        val now = at(31, 18, 30)
        val long = access("long", "Sam", vibrate, now, at(34, 23))
        val short = access("short", "Sam", sound, now + min, now + 31 * min)
        for (list in listOf(listOf(long, short), listOf(short, long))) {
            assertEquals("short", whatsapp(list, now + 10 * min))
            assertEquals(TemporaryCallMode.RING_AND_VIBRATE, call(list, now + 10 * min))
            assertEquals("long", whatsapp(list, now + 40 * min))
            assertEquals(TemporaryCallMode.VIBRATE_ONLY, call(list, now + 40 * min))
        }
    }

    @Test fun aQuieterAccessAppliesWhenItIsTheLast() {
        val list = listOf(access("ring", "Sam", sound, 0, null), access("meeting", "Sam", vibrate, 10, null))
        assertEquals("meeting", whatsapp(list, 20))
        assertEquals(TemporaryCallMode.VIBRATE_ONLY, call(list, 20))
    }

    @Test fun aRememberedConversationDoesNotHideALaterAccess() {
        val list = listOf(access("old", "Sam", vibrate, 0, null), access("new", "Sam", sound, 10, null))
        assertEquals("new", whatsapp(list, 20, bound = "old"))
        assertEquals("a contact renamed in WhatsApp is still recognised", "old", whatsapp(list, 20, name = "Sammy", bound = "old"))
    }

    @Test fun sameInstantTheLastOfTheListWins() {
        assertEquals("b", whatsapp(listOf(access("a", "Sam", vibrate, 5, null), access("b", "Sam", sound, 5, null)), 6))
    }

    @Test fun anAccessOnlyCountsForWhatItLetsThrough() {
        val old = access("old", "Sam", sound, 0, null)
        val callsOnly = access("calls", "Sam", vibrate, 10, null).copy(apps = emptySet())
        val messagesOnly = access("messages", "Sam", vibrate, 10, null).copy(callMode = TemporaryCallMode.NONE)
        assertEquals("old", whatsapp(listOf(old, callsOnly), 20))
        assertEquals(TemporaryCallMode.VIBRATE_ONLY, call(listOf(old, callsOnly), 20))
        assertEquals("messages", whatsapp(listOf(old, messagesOnly), 20))
        assertEquals(TemporaryCallMode.RING_AND_VIBRATE, call(listOf(old, messagesOnly), 20))
    }

    @Test fun aPlannedAccessCountsAsActivatedWhenItStarts() {
        val planned = access("planned", "Sam", vibrate, 100, null).copy(activatedMillis = 0)
        val list = listOf(planned, access("now", "Sam", sound, 50, null))
        assertEquals("now", whatsapp(list, 60))
        assertEquals("planned", whatsapp(list, 110))
    }

    // --- everyone
    @Test fun everyoneFollowsTheSameOrder() {
        val sam = access("sam", "Sam", vibrate, 0, null)
        assertEquals("all", whatsapp(listOf(sam, everyone("all", sound, 10, 100)), 20))
        assertEquals("sam", whatsapp(listOf(sam, everyone("all", sound, 10, 100)), 200))
        assertEquals("sam", whatsapp(listOf(sam.copy(activatedMillis = 30), everyone("all", sound, 10, 100)), 40))
    }

    @Test fun everyoneCoversUnknownAndHiddenCallers() {
        val list = listOf(everyone("all", sound, 0, null))
        assertEquals("all", whatsapp(list, 10, name = "Inconnu"))
        assertEquals(TemporaryCallMode.RING_AND_VIBRATE, call(list, 10, "+33698765432"))
        assertEquals(TemporaryCallMode.RING_AND_VIBRATE, call(list, 10, null))
        assertEquals(TemporaryCallMode.NONE, call(listOf(access("sam", "Sam", sound, 0, null)), 10, null))
    }

    // --- several people
    @Test fun oneAccessCoversSeveralPeople() {
        val group = access("g", "Sam", sound, 0, null)
            .copy(people = listOf(AccessPerson("Sam", listOf(samNumber)), AccessPerson("Léa", listOf("+33698765432"))))
        assertEquals("g", whatsapp(listOf(group), 10, "lea"))
        assertEquals("g", whatsapp(listOf(group), 10, "Sam"))
        assertNull(whatsapp(listOf(group), 10, "Paul"))
        assertEquals(TemporaryCallMode.RING_AND_VIBRATE, call(listOf(group), 10, "06 98 76 54 32"))
    }

    // --- except at night
    @Test fun nightHoursAcrossMidnight() {
        val n = NightHours.DEFAULT
        assertFalse(n.contains(at(31, 22, 59), paris))
        assertTrue(n.contains(at(31, 23), paris))
        assertTrue(n.contains(at(32, 6, 59), paris))
        assertFalse(n.contains(at(32, 7), paris))
        assertFalse("same start and end: no night", NightHours(60, 60).contains(at(31, 1), paris))
    }

    @Test fun theNightBreakConcernsOnlyThatAccess() {
        val untilSunday = access("sunday", "Sam", vibrate, at(31, 18), at(34, 23)).copy(exceptNight = true)
        assertNull(whatsapp(listOf(untilSunday), at(31, 23, 30)))
        assertEquals(TemporaryCallMode.NONE, call(listOf(untilSunday), at(31, 23, 30)))
        assertEquals("sunday", whatsapp(listOf(untilSunday), at(32, 8)))
        val older = access("older", "Sam", sound, at(31, 10), null)
        assertEquals("the next one applies", "older", whatsapp(listOf(older, untilSunday), at(31, 23, 30)))
    }

    @Test fun aNightMessagePostedAgainInTheMorningStaysSilent() {
        val a = access("a", "Sam", sound, at(31, 18), at(34, 23)).copy(exceptNight = true)
        assertNull(whatsapp(listOf(a), at(32, 7, 5), sent = at(32, 3)))
        assertEquals("a", whatsapp(listOf(a), at(32, 7, 5), sent = at(32, 7, 4)))
    }

    // --- reminder under a later access
    @Test fun theReminderIsSilentWhileALaterAccessApplies() {
        val ring = access("ring", "Sam", sound, 0, null)
        val meeting = access("meeting", "Sam", vibrate, 10, 100)
        val p = PendingEscalation("key", "ring", 0, false, MessageApp.WHATSAPP, "Sam")
        fun overruled(now: Long) = EscalationPlan.isOverruled(p, listOf(ring, meeting), now, NightHours.DEFAULT, paris)
        assertFalse(overruled(5))
        assertTrue(overruled(50))
        assertFalse(overruled(150))
    }

    // --- extending
    @Test fun extendsByMinutesOrCalendarDaysWithoutChangingTheOrder() {
        val now = at(31, 18)
        val a = access("a", "Sam", sound, now, now + 30 * min)
        assertEquals(AccessExtension.Minutes(30), TemporaryAccessRules.defaultExtension(a))
        val longer = TemporaryAccessRules.extend(a, AccessExtension.Minutes(30), now, paris)
        assertEquals(now + 60 * min, longer.endMillis)
        assertEquals(a.rank, longer.rank)
        val day = a.copy(endMillis = at(34, 23), untilDay = true)
        assertEquals(AccessExtension.Days(1), TemporaryAccessRules.defaultExtension(day))
        assertEquals(at(35, 23), TemporaryAccessRules.extend(day, AccessExtension.Days(1), now, paris).endMillis)
    }

    @Test fun aDayKeepsTheClockTimeWhenTheClocksChange() {
        val eve = LocalDateTime.of(2027, 3, 27, 23, 0).atZone(paris).toInstant().toEpochMilli()
        val next = LocalDateTime.of(2027, 3, 28, 23, 0).atZone(paris).toInstant().toEpochMilli()
        val a = access("a", "Sam", sound, eve - min, eve)
        assertEquals(next, TemporaryAccessRules.extend(a, AccessExtension.Days(1), eve - 1, paris).endMillis)
    }

    @Test fun endlessEndedAndRevokedAreNotExtended() {
        val a = access("a", "Sam", sound, 0, 100)
        for (x in listOf(a.copy(endMillis = null), a.copy(revoked = true)))
            assertEquals(x, TemporaryAccessRules.extend(x, AccessExtension.Minutes(30), 50, paris))
        assertEquals(a, TemporaryAccessRules.extend(a, AccessExtension.Minutes(30), 200, paris))
    }

    // --- shortcuts
    private fun shortcut(id: String, alert: TemporaryMessageAlert, end: ShortcutEnd) = AccessShortcut(
        id, listOf(AccessPerson("Sam", listOf(samNumber))), false, setOf(MessageApp.WHATSAPP), alert, TemporaryCallMode.VIBRATE_ONLY, null, end)

    @Test fun oneTapStartsThenExtendsAndTakesTheFirstPlace() {
        val now = at(31, 18)
        val s = shortcut("s", vibrate, ShortcutEnd.After(60))
        val first = TemporaryAccessRules.tap(emptyList(), s, now, "1", paris)
        assertEquals(now + 60 * min, first.single().endMillis)
        val withOther = first + access("other", "Sam", sound, now + min, null)
        assertEquals("other", whatsapp(withOther, now + 2 * min))
        val again = TemporaryAccessRules.tap(withOther, s, now + 5 * min, "2", paris)
        assertEquals(2, again.size)
        assertEquals("1", whatsapp(again, now + 6 * min))
        assertEquals(now + 120 * min, again.first { it.id == "1" }.endMillis)
    }

    @Test fun afterItsEndTheShortcutStartsANewAccess() {
        val s = shortcut("s", vibrate, ShortcutEnd.After(60))
        val first = TemporaryAccessRules.tap(emptyList(), s, 0, "1", paris)
        val later = TemporaryAccessRules.tap(first, s, 90 * min, "2", paris)
        assertEquals(listOf("1", "2"), later.map { it.id })
        assertEquals(150 * min, later.last().endMillis)
    }

    @Test fun untilSundayAlwaysAimsAtTheNextSunday() {
        val s = shortcut("s", vibrate, ShortcutEnd.OnDay(DayOfWeek.SUNDAY, TemporaryAccessRules.DEFAULT_END_MINUTE, true))
        val a = TemporaryAccessRules.tap(emptyList(), s, at(31, 18), "1", paris).single()
        assertEquals(at(34, 23), a.endMillis)
        assertTrue(a.untilDay && a.exceptNight)
        assertEquals("Sunday 23:30 aims at the following one", at(41, 23),
            TemporaryAccessRules.tap(emptyList(), s, at(34, 23, 30), "2", paris).single().endMillis)
    }

    @Test fun aShortcutEditedWhileRunningForgetsItsFormerPeople() {
        val s = shortcut("s", vibrate, ShortcutEnd.After(60))
        val before = TemporaryAccessRules.tap(emptyList(), s, 0, "1", paris)
        val lea = s.copy(people = listOf(AccessPerson("Léa", emptyList())))
        assertEquals(setOf("1"), TemporaryAuthorizationPolicy.withOtherPeople(before, TemporaryAccessRules.tap(before, lea, 5, "2", paris)))
        assertEquals(emptySet<String>(), TemporaryAuthorizationPolicy.withOtherPeople(before, TemporaryAccessRules.tap(before, s, 5, "2", paris)))
    }

    // --- storage
    @Test fun codecKeepsPeopleOptionsAndShortcuts() {
        val a = access("a", "Sam", sound, 5, 10).copy(
            people = listOf(AccessPerson("Sam", listOf(samNumber)), AccessPerson("Léa", emptyList())),
            activatedMillis = 7, untilDay = true, exceptNight = true, shortcutId = "s")
        val list = listOf(a, everyone("all", vibrate, 0, null))
        assertEquals(list, TemporaryAuthorizationCodec.decode(TemporaryAuthorizationCodec.encode(list)))
        val shortcuts = listOf(shortcut("1", sound, ShortcutEnd.After(60)), shortcut("2", vibrate, ShortcutEnd.Never),
            shortcut("3", vibrate, ShortcutEnd.OnDay(DayOfWeek.SUNDAY, 1380, true)).copy(escalation = EscalationSettings(30, 5, AfterMaximum.STOP)))
        assertEquals(shortcuts, TemporaryAuthorizationCodec.decodeShortcuts(TemporaryAuthorizationCodec.encodeShortcuts(shortcuts)))
    }

    @Test fun accessesSavedByThePreviousVersionAreRead() {
        val a = TemporaryAuthorizationCodec.decode("""[{"id":"x","name":"Sam","numbers":["$samNumber"],"apps":["whatsapp"],"start":5}]""").single()
        assertEquals(listOf(AccessPerson("Sam", listOf(samNumber))), a.people)
        assertEquals(5, a.rank)
        assertFalse(a.everyone || a.exceptNight || a.untilDay)
    }
}
