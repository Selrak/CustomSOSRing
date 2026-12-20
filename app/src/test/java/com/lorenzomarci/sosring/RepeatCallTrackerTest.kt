package com.lorenzomarci.sosring

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RepeatCallTrackerTest {
    private val a = "a".repeat(64)
    private val b = "b".repeat(64)
    private val window = 300_000L
    private fun ring(t: RepeatCallTracker, time: Long, key: String? = a,
        allowed: Boolean = true, mode: CallAlertMode = CallAlertMode.SECOND) =
        t.onRinging(key, allowed, time, window, mode, 25, true)

    @Test fun secondDistinctMissedCallRingsAndDuplicatesDoNotCount() {
        val t = RepeatCallTracker()
        assertFalse(ring(t, 0)!!.shouldRing)
        assertNull(ring(t, 1))
        assertNull(ring(t, 2, null))
        t.onIdle()
        t.onIdle()
        assertEquals(CallAlertDecision(true, 25), ring(t, 20_000))
        assertNull(ring(t, 20_001))
        t.onIdle()
        assertEquals(CallAlertDecision(true, 50), ring(t, 40_000))
        t.onIdle()
        assertEquals(CallAlertDecision(true, 100), ring(t, 60_000))
    }

    @Test fun numberlessEventCanBeFollowedByIdentifiedVipWithinSameRing() {
        val t = RepeatCallTracker()
        assertNull(ring(t, 0, null))
        assertTrue(t.busy)
        assertFalse(ring(t, 1)!!.shouldRing)
        t.onIdle()
        assertTrue(ring(t, 10_000)!!.shouldRing)
    }

    @Test fun windowIsAnchoredToFirstStartAndDoesNotSlide() {
        val t = RepeatCallTracker()
        ring(t, 0); t.onIdle()
        assertTrue(ring(t, 299_999)!!.shouldRing)
        t.onIdle()
        assertFalse(ring(t, 300_001)!!.shouldRing)
    }

    // Spec: a second call at 4:59 and at exactly 5:00 triggers; at 5:01 it does not.
    @Test fun windowBoundaryIsInclusive() {
        for ((at, expected) in listOf(299_000L to true, 300_000L to true, 301_000L to false)) {
            val t = RepeatCallTracker()
            ring(t, 0); t.onIdle()
            assertEquals("second call at $at ms", expected, ring(t, at)!!.shouldRing)
        }
    }

    @Test fun answeringResetsOnlyThatCallersHistory() {
        val t = RepeatCallTracker()
        ring(t, 0, b); t.onIdle()
        ring(t, 10_000); t.onAnswered(); t.onAnswered(); t.onIdle()
        assertFalse(ring(t, 20_000)!!.shouldRing)
        t.onIdle()
        assertTrue(ring(t, 30_000, b)!!.shouldRing)
    }

    @Test fun differentNumbersNeverCombine() {
        val t = RepeatCallTracker()
        ring(t, 0); t.onIdle()
        assertFalse(ring(t, 100, b)!!.shouldRing)
        t.onIdle()
        assertTrue(ring(t, 200)!!.shouldRing)
    }

    @Test fun outgoingCallDoesNotCountAndCallWaitingCannotBecomeARepeat() {
        val t = RepeatCallTracker()
        t.onAnswered()
        assertNull(ring(t, 100))
        t.onIdle()
        assertFalse(ring(t, 200)!!.shouldRing)
        assertNull(ring(t, 201, b))
        t.onIdle()
        assertFalse(ring(t, 300, b)!!.shouldRing)
    }

    @Test fun pauseClearsHistoryAndCannotRearmCurrentCall() {
        val t = RepeatCallTracker()
        ring(t, 0); t.onIdle()
        assertNull(ring(t, 100, allowed = false))
        assertNull(ring(t, 200, allowed = true))
        t.onIdle()
        assertFalse(ring(t, 300)!!.shouldRing)
    }

    @Test fun settingsOrQuietTransitionWhileRingingDiscardsPendingAttempt() {
        val t = RepeatCallTracker()
        ring(t, 0)
        t.resetHistory()
        assertNull(ring(t, 1))
        t.onIdle()
        assertFalse(ring(t, 100)!!.shouldRing)
    }

    @Test fun completedMissedCallSurvivesProcessRestart() {
        val t = RepeatCallTracker()
        ring(t, 0); t.onIdle()
        val restored = RepeatCallTracker()
        restored.restore(JSONObject(t.snapshot().toString()), 10_000, window, false)
        assertEquals(CallAlertDecision(true, 25), ring(restored, 20_000))
    }

    @Test fun unknownOutcomeAfterProcessDeathIsNotTreatedAsMissed() {
        val t = RepeatCallTracker()
        ring(t, 0); t.onIdle(); ring(t, 10_000)
        val restored = RepeatCallTracker()
        restored.restore(t.snapshot(), 20_000, window, false)
        assertFalse(ring(restored, 30_000)!!.shouldRing)
    }

    @Test fun processRestartDuringRingingDoesNotCountReplayAsSecondCall() {
        val t = RepeatCallTracker()
        ring(t, 0)
        val restored = RepeatCallTracker()
        restored.restore(t.snapshot(), 100, window, true)
        assertNull(ring(restored, 200))
        restored.onIdle()
        assertFalse(ring(restored, 300)!!.shouldRing)
    }

    @Test fun expiredOrFutureHistoryIsDiscardedOnRestore() {
        val t = RepeatCallTracker()
        ring(t, 100); t.onIdle()
        for (now in listOf(50L, 300_101L)) { // window is inclusive: expired 1 ms after it ends
            val restored = RepeatCallTracker()
            restored.restore(t.snapshot(), now, window, false)
            assertFalse(ring(restored, now)!!.shouldRing)
        }
    }

    @Test fun defaultModeStillRingsOnFirstAttempt() {
        assertEquals(CallAlertDecision(true, 25), ring(RepeatCallTracker(), 0, mode = CallAlertMode.FIRST))
    }

    @Test fun escalationUsesConfiguredBaseBelowFiftyAndCapsAtHundred() {
        assertEquals(listOf(25, 50, 100, 100), (1..4).map {
            RepeatCallPolicy.decide(CallAlertMode.FIRST, it, 25, true).volumePercent
        })
        assertEquals(listOf(45, 90, 100), (1..3).map {
            RepeatCallPolicy.decide(CallAlertMode.FIRST, it, 45, true).volumePercent
        })
        for (base in listOf(50, 75, 100)) {
            assertEquals(CallAlertDecision(true, base), RepeatCallPolicy.decide(CallAlertMode.FIRST, 4, base, true))
        }
        assertEquals(CallAlertDecision(true, 25), RepeatCallPolicy.decide(CallAlertMode.FIRST, 4, 25, false))
    }

    // Network re-delivery (O2 roaming): a ring from the same caller within 2 s of the end is the same call.
    @Test fun reDeliveredCallDoesNotCountAsSecondAttempt() {
        val t = RepeatCallTracker()
        assertFalse(ring(t, 0)!!.shouldRing)
        t.onIdle(46_000)
        assertFalse(ring(t, 47_000)!!.shouldRing)   // re-delivery 1 s later: still the 1st call
        t.onIdle(47_400)
        assertTrue(ring(t, 80_000)!!.shouldRing)    // a real redial is the 2nd call
    }

    @Test fun reDeliveryBoundaryIsTwoSeconds() {
        for ((gap, secondCountsAsNewCall) in listOf(500L to false, 1_900L to false, 2_000L to false, 2_100L to true)) {
            val t = RepeatCallTracker()
            ring(t, 0); t.onIdle(10_000)
            assertEquals("ring $gap ms after the end", secondCountsAsNewCall, ring(t, 10_000 + gap)!!.shouldRing)
        }
    }

    @Test fun reDeliveryOfAnAlertingCallAlertsAgainAtTheSameLevel() {
        val t = RepeatCallTracker()
        ring(t, 0); t.onIdle(5_000)
        val alert = ring(t, 30_000)!!
        assertEquals(CallAlertDecision(true, 25), alert)
        t.onIdle(70_000)
        assertEquals(alert, ring(t, 71_000))        // same call re-delivered: same alert, no escalation
        t.onIdle(72_000)
        assertEquals(CallAlertDecision(true, 50), ring(t, 90_000))
    }

    @Test fun reDeliveryGuardOnlyAppliesToTheSameCaller() {
        val t = RepeatCallTracker()
        ring(t, 0); t.onIdle(1_000)
        ring(t, 2_000, b); t.onIdle(3_000)          // other caller, 1 s later: its own 1st call
        assertTrue(ring(t, 3_500)!!.shouldRing)     // a's 2nd call (b ended last, so not a re-delivery)
    }

    @Test fun answeredCallIsNotTreatedAsReDelivered() {
        val t = RepeatCallTracker()
        ring(t, 0); t.onAnswered(); t.onIdle(20_000)
        assertFalse(ring(t, 20_500)!!.shouldRing)   // answering reset the sequence: a fresh 1st call
    }
}
