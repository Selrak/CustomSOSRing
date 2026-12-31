package com.lorenzomarci.sosring

import android.app.NotificationManager
import android.media.AudioManager

object AudioOverridePolicy {
    /** A [reminder] always plays: nothing else sounds then, unlike a call or a message that just arrived. */
    fun shouldOverride(ringerMode: Int, ringStreamVolume: Int, interruptionFilter: Int, reminder: Boolean = false): Boolean {
        val ringerAudible = ringerMode == AudioManager.RINGER_MODE_NORMAL && ringStreamVolume > 0
        val dndAllowsAll = interruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
        return reminder || !ringerAudible || !dndAllowsAll
    }
}
