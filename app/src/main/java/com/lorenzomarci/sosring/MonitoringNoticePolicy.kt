package com.lorenzomarci.sosring

import java.time.Instant
import java.time.ZoneId

/** The monitoring notification was swiped away at [atMillis], while [accessIds] were running. */
data class SwipedNotice(val atMillis: Long, val accessIds: Set<String>)

/** The buttons of one line, shown at [atMillis] by touching its "⋯". */
data class ShownActions(val accessId: String, val atMillis: Long)

/** What the single permanent notification shows, and when it comes back after a swipe. */
object MonitoringNoticePolicy {
    const val RETURN_MS = 5 * 60_000L
    const val ACTIONS_MS = 10_000L
    private const val DOUBLE_TOUCH_MS = 600L

    /** The access whose buttons are shown. */
    fun actionsFor(shown: ShownActions?, now: Long): String? = shown?.takeIf { now - it.atMillis in 0 until ACTIONS_MS }?.accessId

    /** "Stop" appears under the finger that touched "⋯": a double touch must not stop the access. */
    fun isDoubleTouch(shown: ShownActions?, accessId: String?, now: Long): Boolean =
        shown != null && shown.accessId == accessId && now - shown.atMillis in 0 until DOUBLE_TOUCH_MS

    /** Those of the home screen, in the same order. */
    fun running(list: List<TemporaryAuthorization>, now: Long): List<TemporaryAuthorization> =
        TemporaryAccessRules.display(list, now).filter { it.state == AccessState.RUNNING }.map { it.access }

    /** Android limits the height of a notification: fewer lines with a large text. */
    fun maxLines(fontScale: Float): Int = if (fontScale <= 1.15f) 4 else if (fontScale <= 1.5f) 3 else 2

    /** How many lines are shown: the last one says how many others there are, when they do not all fit. */
    fun shownLines(count: Int, max: Int): Int = if (count <= max) count else max - 1

    /** Null once the notification may be shown again. An access started since the swipe brings it back at once. */
    fun stillSwiped(swiped: SwipedNotice?, runningIds: Set<String>, now: Long): SwipedNotice? = when {
        swiped == null || runningIds.any { it !in swiped.accessIds } -> null
        runningIds.isNotEmpty() && now >= swiped.atMillis + RETURN_MS -> null
        // One that ended meanwhile would be a new one if it started again.
        else -> swiped.copy(accessIds = runningIds)
    }

    /** When the notification has to be redrawn without anyone touching the app. */
    fun nextChange(
        list: List<TemporaryAuthorization>, pauseUntil: Long, swiped: SwipedNotice?, now: Long, zone: ZoneId = ZoneId.systemDefault()
    ): Long? {
        val current = list.filter { TemporaryAccessRules.isCurrent(it, now) }
        val running = current.any { it.startMillis <= now }
        // At midnight "Sun 23:00" becomes "23:00".
        val midnight = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return (current.flatMap { listOfNotNull(it.startMillis, it.endMillis) } + listOfNotNull(
            pauseUntil.takeIf { it != PausePolicy.UNTIL_LIFTED },
            midnight.takeIf { running || PausePolicy.isPaused(pauseUntil, now) },
            swiped?.takeIf { running }?.let { it.atMillis + RETURN_MS }
        )).filter { it > now }.minOrNull()
    }
}
