package com.lorenzomarci.sosring

import android.app.Notification
import android.service.notification.NotificationListenerService
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeReadPolicyTest {
    private val swipe = NotificationListenerService.REASON_CANCEL
    private val appCancel = NotificationListenerService.REASON_APP_CANCEL
    private val public = Notification.VISIBILITY_PUBLIC
    private val private = Notification.VISIBILITY_PRIVATE

    @Test fun openingTheConversationAlwaysCounts() =
        assertTrue(SwipeReadPolicy.countsAsRead(appCancel, false, true, false, private))

    @Test fun swipeOnAnUnlockedPhoneCounts() =
        assertTrue(SwipeReadPolicy.countsAsRead(swipe, true, false, false, private))

    @Test fun swipeOnALockScreenThatHidesTheTextDoesNotCount() {
        assertFalse(SwipeReadPolicy.countsAsRead(swipe, true, true, false, public))
        assertTrue(SwipeReadPolicy.countsAsRead(swipe, true, true, true, private))
        assertFalse(SwipeReadPolicy.countsAsRead(swipe, true, true, true, Notification.VISIBILITY_SECRET))
    }

    @Test fun swipeOnALockScreenShowingTheTextCounts() =
        assertTrue(SwipeReadPolicy.countsAsRead(swipe, true, true, true, public))

    @Test fun optionOffMeansASwipeNeverCounts() =
        assertFalse(SwipeReadPolicy.countsAsRead(swipe, false, false, true, public))
}
