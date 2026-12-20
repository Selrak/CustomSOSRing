package com.lorenzomarci.sosring

import android.app.NotificationManager

/**
 * Prudent restore (spec §9): during an alert the app sets Do Not Disturb to "allow all". On
 * restore, it puts back the saved filter only if the phone is still in the state the app imposed;
 * a different filter means the user changed Do Not Disturb during the alert, and that choice wins.
 *
 * The alarm volume is always restored: the app uses the alarm stream for its own sound, and a
 * volume key pressed during an alert means "silence this alert", not "change my alarm clock".
 */
object DndRestorePolicy {
    const val IMPOSED_FILTER = NotificationManager.INTERRUPTION_FILTER_ALL

    fun shouldRestore(currentFilter: Int): Boolean = currentFilter == IMPOSED_FILTER
}
