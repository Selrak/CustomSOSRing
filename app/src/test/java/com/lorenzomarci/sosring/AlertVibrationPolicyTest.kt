package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertVibrationPolicyTest {
    @Test fun timingsAndAmplitudesHaveTheSameLength() {
        assertEquals(AlertVibrationPolicy.timings.size, AlertVibrationPolicy.amplitudes.size)
    }

    @Test fun everyVibratingSegmentUsesMaximumAmplitude() {
        AlertVibrationPolicy.timings.indices.forEach { i ->
            val a = AlertVibrationPolicy.amplitudes[i]
            assertTrue(a == 0 || a == AlertVibrationPolicy.MAX_AMPLITUDE)
        }
        assertEquals(1400L, AlertVibrationPolicy.timings.indices
            .filter { AlertVibrationPolicy.amplitudes[it] > 0 }.sumOf { AlertVibrationPolicy.timings[it] })
    }

    @Test fun patternRepeatsWholly() {
        assertEquals(0, AlertVibrationPolicy.REPEAT_FROM)
        assertEquals(2200L, AlertVibrationPolicy.timings.sum())
    }
}
