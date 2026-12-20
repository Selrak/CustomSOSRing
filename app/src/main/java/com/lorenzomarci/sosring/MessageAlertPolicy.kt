package com.lorenzomarci.sosring

/**
 * Fork decision (20/12/2026): a VIP only gets through by calling. A message alerts only when its
 * sender has an active temporary authorization (lot 4), whether or not the sender is also a VIP.
 */
object MessageAlertPolicy {
    fun shouldAlert(senderIsVip: Boolean, hasActiveTemporaryAuthorization: Boolean): Boolean =
        hasActiveTemporaryAuthorization
}
