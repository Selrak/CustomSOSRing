package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId

class AccessFormTest {
    private val paris = ZoneId.of("Europe/Paris")
    private val night = NightHours.DEFAULT
    private val sam = AccessPerson("Sam", listOf("+33612345678"))
    private val min = 60_000L
    private fun at(day: Int, hour: Int, minute: Int = 0) =
        LocalDateTime.of(2026, 12, 1, hour, minute).plusDays(day - 1L).atZone(paris).toInstant().toEpochMilli()
    private val now = at(31, 18)
    private val draft = AccessDraft(people = listOf(sam))

    private fun build(d: AccessDraft, existing: TemporaryAuthorization? = null, t: Long = now) =
        AccessForm.build(d, t, night, "new", existing, paris)
    private fun error(d: AccessDraft) = AccessForm.validate(d, build(d), now)

    @Test fun byDefaultCallsAndMessagesVibrateForOneHour() {
        val a = build(draft)
        assertEquals(now + 60 * min, a.endMillis)
        assertEquals(MessageApp.entries.toSet(), a.apps)
        assertEquals(TemporaryCallMode.VIBRATE_ONLY, a.callMode)
        assertEquals(TemporaryMessageAlert.VIBRATE_ONLY, a.messageAlert)
        assertNull(error(draft))
        assertEquals(TemporaryCallMode.RING_AND_VIBRATE, build(draft.copy(rings = true)).callMode)
    }

    @Test fun mistakesAreReported() {
        assertEquals(DraftError.NOBODY, error(draft.copy(people = emptyList())))
        assertNull(error(draft.copy(people = emptyList(), everyone = true)))
        assertEquals(DraftError.NOTHING_ALLOWED, error(draft.copy(calls = false, messages = false)))
        val noNumber = draft.copy(people = listOf(AccessPerson("Sam", emptyList())))
        assertNull("WhatsApp only needs the name", error(noNumber))
        assertEquals(DraftError.NUMBER_FOR_CALLS, error(noNumber.copy(messages = false)))
        assertEquals(DraftError.REMINDER, error(draft.copy(reminder = true, reminderDuration = 4)))
        assertEquals(DraftError.DATES, error(draft.copy(end = DraftEnd.Until(now - 1, true))))
        assertEquals(DraftError.DATES, error(draft.copy(end = DraftEnd.Until(at(31, 20), true), startMillis = at(31, 21))))
    }

    @Test fun aPlannedAccessLastsFromItsStart() {
        val a = build(draft.copy(startMillis = at(31, 20)))
        assertEquals(at(31, 21), a.endMillis)
        assertEquals(at(32, 23), build(draft.copy(startMillis = at(31, 23, 30), end = DraftEnd.Tonight)).endMillis)
    }

    @Test fun editingARunningAccessKeepsItsEndAndItsPlace() {
        val a = build(draft.copy(end = DraftEnd.Tonight)).copy(shortcutId = "s")
        val later = now + 10 * min
        val edited = build(AccessForm.draftOf(a, later, paris).copy(rings = true), a, later)
        assertEquals(a.copy(messageAlert = TemporaryMessageAlert.SOUND_AND_VIBRATE, callMode = TemporaryCallMode.RING_AND_VIBRATE), edited)
        val shorter = build(AccessForm.draftOf(a, later, paris).copy(end = DraftEnd.After(30)), a, later)
        assertEquals(later + 30 * min, shorter.endMillis)
        assertFalse(shorter.untilNight)
        assertEquals(a.rank, shorter.rank)
    }

    @Test fun savingAnEndedAccessStartsItAgain() {
        val a = build(draft.copy(end = DraftEnd.After(30)))
        val later = now + 40 * min
        val d = AccessForm.draftOf(a, later, paris)
        assertEquals(DraftEnd.After(30), d.end)
        val again = build(d, a, later)
        assertEquals(a.id, again.id)
        assertEquals(later, again.startMillis)
        assertEquals(later + 30 * min, again.endMillis)
        val stopped = a.copy(endMillis = null, stoppedMillis = now)
        assertNull(build(AccessForm.draftOf(stopped, later, paris), stopped, later).let { it.stoppedMillis ?: it.endMillis })
    }

    @Test fun anAccessAndItsShortcutHaveTheSameSettings() {
        fun end(e: DraftEnd) = AccessForm.shortcutFrom(build(draft.copy(end = e)), "s", paris).end
        assertEquals(ShortcutEnd.After(120), end(DraftEnd.After(120)))
        assertEquals(ShortcutEnd.Never, end(DraftEnd.Never))
        assertEquals(ShortcutEnd.Tonight, end(DraftEnd.Tonight))
        assertEquals(ShortcutEnd.Weekday(DayOfWeek.SUNDAY, 23 * 60, true), end(DraftEnd.Until(at(34, 23), true)))
        val d = draft.copy(rings = true, calls = false, reminder = true, end = DraftEnd.Days(3, 23 * 60, true))
        assertEquals(d, AccessForm.draftOf(AccessForm.shortcut(d, build(d), "s")))
        val sunday = d.copy(end = DraftEnd.Weekday(DayOfWeek.SUNDAY, 23 * 60, true))
        assertEquals(sunday, AccessForm.draftOf(AccessForm.shortcut(sunday, build(sunday), "s")))
        val sameDay = d.copy(end = DraftEnd.Days(0, 1, false))
        assertEquals("already past today, still the same day", sameDay, AccessForm.draftOf(AccessForm.shortcut(sameDay, build(sameDay), "s")))
    }

    @Test fun aDateAWeekAwayBecomesDays() {
        val a = build(draft.copy(end = DraftEnd.Until(at(41, 23), true)))
        assertEquals(ShortcutEnd.Days(TemporaryAccessRules.daysBetween(now, at(41, 23), paris), 23 * 60, true), AccessForm.shortcutFrom(a, "s", paris).end)
        val today = a.copy(startMillis = at(31, 10), endMillis = at(31, 22))
        assertEquals(ShortcutEnd.Days(0, 22 * 60, true), AccessForm.shortcutFrom(today, "s", paris).end)
    }

    @Test fun suggestionsPutKnownPeopleThenTheMostCalled() {
        val book = listOf(
            BookContact("Rare", listOf("+33611111111"), false), BookContact("Souvent", listOf("+33622222222"), false),
            BookContact("Favori", listOf("+33633333333"), true), BookContact("Jamais", listOf("+33644444444"), false), BookContact("Sam", sam.numbers, false))
        val calls = List(7) { "06 22 22 22 22" } + "0611111111" + List(20) { sam.numbers.first() }
        assertEquals(listOf("Sam", "Souvent", "Favori", "Rare"), ContactSuggestions.rank(listOf(sam), book, calls).map { it.name })
        assertTrue(ContactSuggestions.rank(emptyList(), emptyList(), calls).isEmpty())
        assertEquals(2, ContactSuggestions.rank(listOf(sam), book, calls, 2).size)
    }

    @Test fun vibratesRingsOrBoth() {
        fun check(vibrates: Boolean, rings: Boolean, calls: TemporaryCallMode, messages: TemporaryMessageAlert) {
            val a = build(draft.copy(vibrates = vibrates, rings = rings))
            assertEquals(calls, a.callMode)
            assertEquals(messages, a.messageAlert)
            val again = TemporaryAuthorizationCodec.decode(TemporaryAuthorizationCodec.encode(listOf(a))).single()
            val back = AccessForm.draftOf(again, now, paris)
            assertEquals(vibrates to rings, back.vibrates to back.rings)
        }
        check(true, false, TemporaryCallMode.VIBRATE_ONLY, TemporaryMessageAlert.VIBRATE_ONLY)
        check(false, true, TemporaryCallMode.RING_ONLY, TemporaryMessageAlert.SOUND_ONLY)
        check(true, true, TemporaryCallMode.RING_AND_VIBRATE, TemporaryMessageAlert.SOUND_AND_VIBRATE)
        val messagesOnly = build(draft.copy(vibrates = false, rings = true, calls = false))
        assertEquals("calls turned off do not count", false to true, AccessForm.draftOf(messagesOnly, now, paris).let { it.vibrates to it.rings })
    }
}
