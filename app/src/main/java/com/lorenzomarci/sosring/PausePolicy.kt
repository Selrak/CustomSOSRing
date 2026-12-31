package com.lorenzomarci.sosring

import java.time.Instant
import java.time.ZoneId

/** The pause silences the temporary accesses only: a VIP always gets through. */
object PausePolicy {
    /** Until the user lifts it. */
    const val UNTIL_LIFTED = Long.MAX_VALUE

    fun isPaused(untilMs: Long, nowMs: Long): Boolean = nowMs < untilMs

    fun allowsAlert(fromVip: Boolean, paused: Boolean): Boolean = fromVip || !paused

    /** "Until tomorrow": when the night ends, tomorrow. */
    fun tomorrow(nowMs: Long, night: NightHours, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate().plusDays(1)
            .atTime(night.endMinute / 60, night.endMinute % 60).atZone(zone).toInstant().toEpochMilli()
}
