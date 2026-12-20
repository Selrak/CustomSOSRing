package com.lorenzomarci.sosring

import android.app.NotificationManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DndRestorePolicyTest {
    @Test fun restoresWhenPhoneIsStillInTheImposedState() {
        assertTrue(DndRestorePolicy.shouldRestore(NotificationManager.INTERRUPTION_FILTER_ALL))
    }

    @Test fun keepsAUserChangeMadeDuringTheAlert() {
        for (filter in listOf(
            NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            NotificationManager.INTERRUPTION_FILTER_ALARMS,
            NotificationManager.INTERRUPTION_FILTER_NONE
        )) assertFalse(DndRestorePolicy.shouldRestore(filter))
    }
}
