package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class MonitoringNoticePolicyTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val now = ZonedDateTime.of(2027, 1, 5, 15, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val minute = 60_000L

    private fun access(id: String, start: Long, end: Long?) = TemporaryAuthorization(id = id, people = listOf(AccessPerson(id, emptyList())),
        apps = setOf(MessageApp.WHATSAPP), startMillis = start, endMillis = end, activatedMillis = start)

    @Test fun onlyTheRunningAccessesAreListed() {
        val list = listOf(access("ended", now - 20 * minute, now - minute), access("planned", now + minute, now + 9 * minute),
            access("old", now - 3 * minute, null), access("new", now - 2 * minute, now + minute))
        assertEquals(listOf("new", "old"), MonitoringNoticePolicy.running(list, now).map { it.id })
    }

    @Test fun theLastLineSaysHowManyOthers() {
        assertEquals(4, MonitoringNoticePolicy.shownLines(4, 4))
        assertEquals("3 and \"and 2 others\"", 3, MonitoringNoticePolicy.shownLines(5, 4))
    }

    @Test fun swipedWithAnAccess_comesBackAfterFiveMinutes() {
        val swiped = SwipedNotice(now, setOf("a"))
        assertNotNull(MonitoringNoticePolicy.stillSwiped(swiped, setOf("a"), now + 5 * minute - 1))
        assertNull(MonitoringNoticePolicy.stillSwiped(swiped, setOf("a"), now + 5 * minute))
    }

    @Test fun swipedWithVipsOnly_staysAway() {
        assertNotNull(MonitoringNoticePolicy.stillSwiped(SwipedNotice(now, emptySet()), emptySet(), now + 600 * minute))
    }

    @Test fun aNewAccessBringsItBackAtOnce() {
        assertNull(MonitoringNoticePolicy.stillSwiped(SwipedNotice(now, setOf("a")), setOf("a", "b"), now + 1))
        val stopped = MonitoringNoticePolicy.stillSwiped(SwipedNotice(now, setOf("a")), emptySet(), now + 1)
        assertNull("stopped, then started again", MonitoringNoticePolicy.stillSwiped(stopped, setOf("a"), now + 2))
    }

    @Test fun buttonsAreShownForTenSeconds() {
        val shown = ShownActions("a", now)
        assertEquals("a", MonitoringNoticePolicy.actionsFor(shown, now + 9_999))
        assertNull(MonitoringNoticePolicy.actionsFor(shown, now + 10_000))
        assertNull(MonitoringNoticePolicy.actionsFor(null, now))
    }

    @Test fun aDoubleTouchDoesNotStopTheAccess() {
        val shown = ShownActions("a", now)
        assertEquals(true, MonitoringNoticePolicy.isDoubleTouch(shown, "a", now + 300))
        assertEquals(false, MonitoringNoticePolicy.isDoubleTouch(shown, "a", now + 600))
        assertEquals(false, MonitoringNoticePolicy.isDoubleTouch(shown, "b", now + 300))
        assertEquals(false, MonitoringNoticePolicy.isDoubleTouch(null, "a", now))
    }

    @Test fun redrawnAtTheNextChange() {
        fun next(list: List<TemporaryAuthorization>, pause: Long = 0, swiped: SwipedNotice? = null) =
            MonitoringNoticePolicy.nextChange(list, pause, swiped, now, zone)
        val midnight = ZonedDateTime.of(2027, 1, 6, 0, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertNull("VIPs only", next(emptyList()))
        assertNull("swiped with VIPs only", next(emptyList(), swiped = SwipedNotice(now, emptySet())))
        assertEquals(now + 30 * minute, next(listOf(access("a", now, now + 30 * minute))))
        assertEquals("planned", now + minute, next(listOf(access("a", now + minute, null))))
        assertEquals("no end: the day changes", midnight, next(listOf(access("a", now, null))))
        assertEquals("swiped", now + 5 * minute, next(listOf(access("a", now, null)), swiped = SwipedNotice(now, setOf("a"))))
        assertEquals("end of the pause", now + 2 * minute, next(emptyList(), pause = now + 2 * minute))
        assertNull(next(emptyList(), pause = PausePolicy.UNTIL_LIFTED).takeIf { it != midnight })
    }
}
