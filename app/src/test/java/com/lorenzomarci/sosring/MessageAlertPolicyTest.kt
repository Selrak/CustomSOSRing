package com.lorenzomarci.sosring

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageAlertPolicyTest {
    @Test fun vipMessageAloneDoesNotAlert() {
        assertFalse(MessageAlertPolicy.shouldAlert(senderIsVip = true, hasActiveTemporaryAuthorization = false))
    }

    @Test fun temporaryAuthorizationAlertsForVipAndNonVip() {
        assertTrue(MessageAlertPolicy.shouldAlert(senderIsVip = true, hasActiveTemporaryAuthorization = true))
        assertTrue(MessageAlertPolicy.shouldAlert(senderIsVip = false, hasActiveTemporaryAuthorization = true))
    }

    @Test fun unknownSenderDoesNotAlert() {
        assertFalse(MessageAlertPolicy.shouldAlert(senderIsVip = false, hasActiveTemporaryAuthorization = false))
    }
}
