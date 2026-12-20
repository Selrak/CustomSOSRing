package com.lorenzomarci.sosring

import android.app.Notification
import android.service.notification.NotificationListenerService

/**
 * Whether a message notification that disappeared means the message was read (lot 4): it stops the
 * escalating reminder. Opening the conversation (the app withdraws its notification) always counts.
 * A swipe by the user counts only if the message text was visible when swiped, i.e. the phone was
 * unlocked, or the lock screen shows notification contents and the app did not hide them.
 */
object SwipeReadPolicy {
    private val USER_DISMISSALS = setOf(
        NotificationListenerService.REASON_CANCEL,
        NotificationListenerService.REASON_CANCEL_ALL
    )

    fun countsAsRead(
        reason: Int,
        swipeCountsAsRead: Boolean,
        keyguardLocked: Boolean,
        lockScreenShowsContent: Boolean,
        notificationVisibility: Int
    ): Boolean {
        if (reason !in USER_DISMISSALS) return true
        if (!swipeCountsAsRead) return false
        if (!keyguardLocked) return true
        return lockScreenShowsContent && notificationVisibility == Notification.VISIBILITY_PUBLIC
    }
}
