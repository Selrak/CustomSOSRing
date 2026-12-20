package com.lorenzomarci.sosring

/**
 * Emergency vibration (lot 3): strongest amplitude, a pattern that is hard to miss, repeated until
 * the alert ends. Pattern from the original spec (§10): 500 ms on, 400 ms off, 900 ms on, 400 ms off.
 */
object AlertVibrationPolicy {
    const val MAX_AMPLITUDE = 255

    val timings: LongArray = longArrayOf(0, 500, 400, 900, 400)
    val amplitudes: IntArray = intArrayOf(0, MAX_AMPLITUDE, 0, MAX_AMPLITUDE, 0)

    /** Index to loop back to: the whole pattern repeats. */
    const val REPEAT_FROM = 0
}
