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

    @Test fun aNumberFoundFromTheNameLetsThroughToo() {
        val sam = access("sam", "Sam", vibrate, 0, null)
        fun find(list: List<TemporaryAuthorization>, name: String, vararg numbers: String) =
            (TemporaryAuthorizationPolicy.matchMessage(list, 10, MessageApp.WHATSAPP, name, null, null, zone = paris, nameNumbers = numbers.toSet())
                as? TemporaryAuthorizationPolicy.Match.Found)?.authorization?.id
        assertEquals("another name in the phone book", "sam", find(listOf(sam), "Samuel Durand", samNumber))
        assertEquals("a contact with several numbers", "sam", find(listOf(sam), "Samuel Durand", "+33687654321", samNumber))
        assertEquals(null, find(listOf(sam), "Samuel Durand", "+33687654321"))
        assertEquals(null, find(listOf(sam), "Samuel Durand"))
        // The number adds people, it never sets aside a later access to the same name without that number.
        assertEquals("later", find(listOf(sam, access("later", "Samuel Durand", sound, 5, null, null)), "Samuel Durand", samNumber))
        assertEquals("later", find(listOf(access("a", "Samuel Durand", sound, 0, null, null), access("later", "Sam", vibrate, 5, null)), "Samuel Durand", samNumber))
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

    @Test fun anEndlessAccessIsNotExtended() {
        val a = access("a", "Sam", sound, 0, null)
        assertEquals(a, TemporaryAccessRules.extend(a, AccessExtension.Minutes(30), 50, paris))
    }

    @Test fun anEndedOrStoppedAccessStartsAgainFromNow() {
        val a = access("a", "Sam", sound, at(31, 10), at(31, 10, 30))
        val now = at(31, 10, 40)
        for (x in listOf(a, a.copy(endMillis = at(31, 12), stoppedMillis = at(31, 10, 35)), a.copy(endMillis = null, stoppedMillis = at(31, 10, 35)))) {
            val again = TemporaryAccessRules.extend(x, AccessExtension.Minutes(30), now, paris)
            assertEquals(at(31, 11, 10), again.endMillis)
            assertTrue(TemporaryAuthorizationPolicy.isActive(again, now))
            assertEquals("it takes the first place, like an activation", now, again.rank)
        }
        val untilSunday = a.copy(endMillis = at(34, 23), untilDay = true)
        assertEquals("one more day keeps the chosen clock time", at(36, 23),
            TemporaryAccessRules.extend(untilSunday, AccessExtension.Days(1), at(35, 10), paris).endMillis)
    }

    // --- list
    @Test fun anEndedAccessStaysForHalfItsDuration() {
        fun visible(a: TemporaryAuthorization, now: Long) = TemporaryAccessRules.prune(listOf(a), now).isNotEmpty()
        val half = access("a", "Sam", sound, 0, 30 * min)
        assertTrue(visible(half, 44 * min))
        assertFalse(visible(half, 45 * min))
        val stopped = half.copy(stoppedMillis = 10 * min)
        assertTrue(visible(stopped, 24 * min))
        assertFalse(visible(stopped, 25 * min))
        val endless = access("a", "Sam", sound, 0, null).copy(stoppedMillis = 0)
        assertTrue(visible(endless, 24 * 60 * min - 1))
        assertFalse(visible(endless, 24 * 60 * min))
        assertTrue("a running access always stays", visible(access("a", "Sam", sound, 0, null), at(31, 0)))
    }

    @Test fun ofTwoEndedLookAlikesOnlyTheLastStays() {
        val a = access("a", "Sam", vibrate, 0, 60 * min).copy(stoppedMillis = min)
        val b = access("b", "Sam", vibrate, 5 * min, 65 * min).copy(stoppedMillis = 6 * min)
        fun kept(vararg list: TemporaryAuthorization) = TemporaryAccessRules.prune(list.toList(), 7 * min).map { it.id }
        assertEquals(listOf("b"), kept(a, b))
        assertEquals(listOf("b"), kept(b, a))
        assertEquals("same start: the last of the list", listOf("c"), kept(a, a.copy(id = "c")))
        assertEquals("same end, other duration", listOf("b"), kept(a, b.copy(endMillis = 60 * min)))
        assertEquals("both without an end", listOf("b"), kept(a.copy(endMillis = null), b.copy(endMillis = null)))
        assertEquals("other duration and end", listOf("a", "b"), kept(a, b.copy(endMillis = 95 * min)))
        assertEquals("more than 5 minutes apart", listOf("a", "b"), kept(a, b.copy(startMillis = 5 * min + 1, endMillis = 65 * min + 1)))
        assertEquals("other alert", listOf("a", "b"), kept(a, b.copy(messageAlert = sound)))
        assertEquals("other calls", listOf("a", "b"), kept(a, b.copy(callMode = TemporaryCallMode.RING_ONLY)))
        assertEquals("other people", listOf("a", "b"), kept(a, b.copy(people = b.people + AccessPerson("Léa", emptyList()))))
        assertEquals("a running one replaces nothing", listOf("a", "b"), kept(a, b.copy(stoppedMillis = null)))
    }

    @Test fun theListIsNumberedByPriorityThenPlannedThenEnded() {
        val now = 100 * min
        val list = listOf(
            access("ended", "Sam", sound, 0, 90 * min), access("first", "Sam", sound, 50 * min, null),
            access("second", "Sam", vibrate, 40 * min, null), access("planned", "Sam", sound, 200 * min, null),
            access("stopped", "Sam", sound, 0, 300 * min).copy(stoppedMillis = 95 * min))
        val lines = TemporaryAccessRules.display(list, now)
        assertEquals(listOf("first", "second", "planned", "stopped", "ended"), lines.map { it.access.id })
        assertEquals(listOf(1, 2, null, null, null), lines.map { it.number })
        assertEquals(listOf(AccessState.RUNNING, AccessState.RUNNING, AccessState.PLANNED, AccessState.STOPPED, AccessState.ENDED), lines.map { it.state })
    }

    // --- until tonight
    private val s23 = NightHours.DEFAULT
    private fun tonight(now: Long) = TemporaryAccessRules.tap(emptyList(), shortcut("s", vibrate, ShortcutEnd.Tonight), now, "1", s23, paris).single()

    @Test fun untilTonightEndsWhenTheNightStarts() {
        assertEquals(at(31, 23), tonight(at(31, 18)).endMillis)
        assertEquals("already night: the next evening", at(32, 23), tonight(at(31, 23, 30)).endMillis)
        assertTrue(tonight(at(31, 18)).untilNight)
    }

    @Test fun untilTonightFollowsTheNightSetting() {
        val now = at(31, 18)
        val a = tonight(now)
        fun follow(x: TemporaryAuthorization, start: Int, at: Long = now) =
            TemporaryAccessRules.followNight(listOf(x), NightHours(start, 7 * 60), at, paris).single().endMillis
        assertEquals(at(31, 22), follow(a, 22 * 60))
        assertEquals("after midnight is still that evening", at(32, 0, 30), follow(a, 30))
        assertEquals("and back", at(31, 22), follow(a.copy(endMillis = at(32, 0, 30)), 22 * 60))
        assertEquals("already past: it is over", at(31, 22), follow(a, 22 * 60, at(31, 22, 30)))
        val extended = TemporaryAccessRules.extend(a, AccessExtension.Minutes(30), now, paris)
        assertEquals("extended by hand: no longer follows", at(31, 23, 30), follow(extended, 22 * 60))
        assertEquals("a chosen hour does not move", at(31, 23), follow(a.copy(untilNight = false, untilDay = true), 22 * 60))
        assertEquals("nor an ended one", at(31, 23), follow(a, 22 * 60, at(31, 23, 30)))
    }

    // --- pause
    @Test fun thePauseSparesTheVips() {
        assertTrue(PausePolicy.allowsAlert(fromVip = true, paused = true))
        assertFalse(PausePolicy.allowsAlert(fromVip = false, paused = true))
        assertTrue(PausePolicy.allowsAlert(fromVip = false, paused = false))
        assertFalse(PausePolicy.isPaused(0, 5))
        assertTrue(PausePolicy.isPaused(6, 5))
        assertFalse(PausePolicy.isPaused(5, 5))
        assertTrue(PausePolicy.isPaused(PausePolicy.UNTIL_LIFTED, at(400, 0)))
        assertEquals(at(32, 7), PausePolicy.tomorrow(at(31, 18), s23, paris))
    }

    // --- shortcuts
    private fun shortcut(id: String, alert: TemporaryMessageAlert, end: ShortcutEnd) = AccessShortcut(
        id, listOf(AccessPerson("Sam", listOf(samNumber))), false, setOf(MessageApp.WHATSAPP), alert, TemporaryCallMode.VIBRATE_ONLY, null, end)

    @Test fun oneTapStartsTheNextOneStops() {
        val now = at(31, 18)
        val s = shortcut("s", vibrate, ShortcutEnd.After(60))
        fun tap(list: List<TemporaryAuthorization>, at: Long, id: String) = TemporaryAccessRules.tap(list, s, at, id, NightHours.DEFAULT, paris)
        val first = tap(emptyList(), now, "1")
        assertEquals(now + 60 * min, first.single().endMillis)
        val withOther = first + access("other", "Sam", sound, now + min, null)
        val stopped = tap(withOther, now + 5 * min, "2")
        assertEquals("stopped even when another one applies", listOf("1" to now + 5 * min, "other" to null), stopped.map { it.id to it.stoppedMillis })
        val again = tap(stopped, now + 6 * min, "3")
        assertEquals(listOf("other", "3"), again.map { it.id })
        assertEquals("started again, it is the first", "3", whatsapp(again, now + 7 * min))
    }

    @Test fun aDoubleTapCountsOnce() {
        val s = shortcut("s", vibrate, ShortcutEnd.After(60))
        fun tap(list: List<TemporaryAuthorization>, at: Long, id: String) = TemporaryAccessRules.tap(list, s, at, id, NightHours.DEFAULT, paris)
        val started = tap(emptyList(), 0, "1")
        assertEquals(started, tap(started, 999, "2"))
        val stopped = tap(started, 1_000, "2")
        assertEquals(1_000L, stopped.single().stoppedMillis)
        assertEquals(stopped, tap(stopped, 1_500, "3"))
        assertEquals("3", tap(stopped, 2_000, "3").single().id)
    }

    @Test fun afterItsEndTheShortcutStartsANewAccessInPlaceOfTheEndedOne() {
        val s = shortcut("s", vibrate, ShortcutEnd.After(60))
        val first = TemporaryAccessRules.tap(emptyList(), s, 0, "1", NightHours.DEFAULT, paris)
        val later = TemporaryAccessRules.tap(first, s, 90 * min, "2", NightHours.DEFAULT, paris)
        assertEquals(listOf("2"), later.map { it.id })
        assertEquals(150 * min, later.last().endMillis)
    }

    @Test fun aShortcutOfDaysKeepsItsClockTime() {
        val s = shortcut("s", vibrate, ShortcutEnd.Days(3, TemporaryAccessRules.DEFAULT_END_MINUTE, true))
        val first = TemporaryAccessRules.tap(emptyList(), s, at(31, 18), "1", NightHours.DEFAULT, paris)
        assertEquals(at(34, 23), first.single().endMillis)
        assertTrue(first.single().untilDay && first.single().exceptNight)
    }

    @Test fun aSameDayShortcutAimsAtTheNextSuchTime() {
        val s = shortcut("s", vibrate, ShortcutEnd.Days(0, 22 * 60, false))
        fun end(now: Long) = TemporaryAccessRules.tap(emptyList(), s, now, "1", NightHours.DEFAULT, paris)
        assertEquals(at(31, 22), end(at(31, 18)).single().endMillis)
        assertEquals(at(32, 22), end(at(31, 22, 30)).single().endMillis)
    }

    @Test fun untilSundayAimsAtTheNextSunday() {
        val s = shortcut("s", vibrate, ShortcutEnd.Weekday(DayOfWeek.SUNDAY, TemporaryAccessRules.DEFAULT_END_MINUTE, true))
        fun tap(list: List<TemporaryAuthorization>, now: Long) = TemporaryAccessRules.tap(list, s, now, "1", NightHours.DEFAULT, paris)
        val first = tap(emptyList(), at(31, 18))
        assertEquals(at(34, 23), first.single().endMillis)
        assertTrue(first.single().untilDay && first.single().exceptNight)
        assertEquals("on Sunday, the same day", at(34, 23), tap(emptyList(), at(34, 9)).single().endMillis)
        assertEquals("its time is past: a week later", at(41, 23), tap(emptyList(), at(34, 23, 30)).single().endMillis)
    }

    @Test fun onlyConflictsAreNumbered() {
        fun lea(id: String, alert: TemporaryMessageAlert, start: Long) = access(id, "Léa", alert, start, null, "+33687654321")
        fun lines(vararg list: TemporaryAuthorization) = TemporaryAccessRules.display(list.toList(), 100).map { Triple(it.access.id, it.number, it.group) }
        val list = arrayOf(access("sam1", "Sam", vibrate, 10, null), lea("lea1", sound, 20), access("alex", "Alex", vibrate, 50, null, "+33611111111"),
            lea("lea2", vibrate, 30), access("sam2", "Sam", sound, 40, null))
        assertEquals("one numbering, group by group, the others last", listOf(Triple("sam2", 1, 0), Triple("sam1", 2, 0),
            Triple("lea2", 3, 1), Triple("lea1", 4, 1), Triple("alex", null, null)), lines(*list))
        assertEquals("everyone links those it treats differently", listOf(Triple("all", 1, 0), Triple("lea1", 2, 0), Triple("sam1", null, null)),
            lines(access("sam1", "Sam", vibrate, 10, null), lea("lea1", sound, 20), everyone("all", vibrate, 60, null)))
    }

    @Test fun whatIsAConflict() {
        val a = access("a", "Sam", vibrate, 0, null)
        val b = access("b", "Sam", sound, 0, null)
        fun conflict(x: TemporaryAuthorization, y: TemporaryAuthorization) =
            TemporaryAccessRules.inConflict(x, y).also { assertEquals("same both ways", it, TemporaryAccessRules.inConflict(y, x)) }
        assertTrue(conflict(a, b))
        assertFalse("same treatment", conflict(a, a.copy(id = "c", exceptNight = true)))
        assertFalse("one for calls, the other for messages", conflict(a.copy(apps = emptySet()), b.copy(callMode = TemporaryCallMode.NONE)))
        assertTrue("a reminder is a difference", conflict(a, a.copy(id = "c", escalation = EscalationSettings(30, 5))))
        assertTrue("same name, no number", conflict(a, access("c", "SAM", sound, 0, null, null)))
        assertFalse("someone else", conflict(a, access("c", "Léa", sound, 0, null, "+33687654321")))
    }

    @Test fun aWeekdayShortcutBecomesDays() {
        val json = """[{"id":"s","people":[],"everyone":true,"apps":[],"message":"VIBRATE_ONLY","calls":"VIBRATE_ONLY","day":7,"at":1380,"exceptNight":true}]"""
        val end = TemporaryAuthorizationCodec.decodeShortcuts(json, at(31, 18), paris).single().end as ShortcutEnd.Days
        assertEquals(at(34, 23), TemporaryAccessRules.inDays(end.days, end.minuteOfDay, at(31, 18), paris))
        assertTrue(end.exceptNight)
    }

    @Test fun anAccessWhosePeopleChangeForgetsTheFormerOnes() {
        val before = listOf(access("1", "Sam", vibrate, 0, null))
        assertEquals(setOf("1"), TemporaryAuthorizationPolicy.withOtherPeople(before, before.map { it.copy(people = listOf(AccessPerson("Léa", emptyList()))) }))
        assertEquals(emptySet<String>(), TemporaryAuthorizationPolicy.withOtherPeople(before, before.map { it.copy(stoppedMillis = 5) }))
    }

    // --- storage
    @Test fun codecKeepsPeopleOptionsAndShortcuts() {
        val a = access("a", "Sam", sound, 5, 10).copy(
            people = listOf(AccessPerson("Sam", listOf(samNumber)), AccessPerson("Léa", emptyList())),
            activatedMillis = 7, untilDay = true, exceptNight = true, untilNight = true, stoppedMillis = 9, shortcutId = "s")
        val list = listOf(a, everyone("all", vibrate, 0, null))
        assertEquals(list, TemporaryAuthorizationCodec.decode(TemporaryAuthorizationCodec.encode(list)))
        val shortcuts = listOf(shortcut("1", sound, ShortcutEnd.After(60)), shortcut("2", vibrate, ShortcutEnd.Never), shortcut("4", vibrate, ShortcutEnd.Tonight),
            shortcut("5", vibrate, ShortcutEnd.Weekday(DayOfWeek.SUNDAY, 1380, true)),
            shortcut("3", vibrate, ShortcutEnd.Days(3, 1380, true)).copy(escalation = EscalationSettings(30, 5, AfterMaximum.STOP)))
        assertEquals(shortcuts, TemporaryAuthorizationCodec.decodeShortcuts(TemporaryAuthorizationCodec.encodeShortcuts(shortcuts)))
    }

    @Test fun accessesSavedByThePreviousVersionAreRead() {
        val a = TemporaryAuthorizationCodec.decode("""[{"id":"x","name":"Sam","numbers":["$samNumber"],"apps":["whatsapp"],"start":5}]""").single()
        assertEquals(listOf(AccessPerson("Sam", listOf(samNumber))), a.people)
        assertEquals(5, a.rank)
        assertFalse(a.everyone || a.exceptNight || a.untilDay)
    }
}
