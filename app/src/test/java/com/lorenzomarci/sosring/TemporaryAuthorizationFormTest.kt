package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TemporaryAuthorizationFormTest {
    private val base = TemporaryAuthorizationDraft(
        name = "Marie", number = "", apps = setOf(MessageApp.WHATSAPP), duration = TemporaryDuration.M30,
        messageAlert = TemporaryMessageAlert.SOUND_AND_VIBRATE, callMode = TemporaryCallMode.NONE,
        escalationOn = false, escalationDurationMinutes = null, escalationFrequencyMinutes = null, afterMaximum = null
    )

    @Test fun whatsappByNameAloneIsValid() = assertTrue(TemporaryAuthorizationForm.validate(base).isEmpty())

    @Test fun nameOrNumberIsRequired() =
        assertEquals(listOf(DraftError.NAME_OR_NUMBER), TemporaryAuthorizationForm.validate(base.copy(name = " ")))

    @Test fun smsAndCallsNeedANumber() {
        assertEquals(listOf(DraftError.NUMBER_FOR_SMS_OR_CALLS),
            TemporaryAuthorizationForm.validate(base.copy(apps = setOf(MessageApp.SMS))))
        assertEquals(listOf(DraftError.NUMBER_FOR_SMS_OR_CALLS),
            TemporaryAuthorizationForm.validate(base.copy(callMode = TemporaryCallMode.VIBRATE_ONLY)))
    }

    @Test fun somethingMustBeLetThrough() =
        assertEquals(listOf(DraftError.NO_APP), TemporaryAuthorizationForm.validate(base.copy(apps = emptySet())))

    @Test fun escalationNeedsSensibleValues() {
        val on = base.copy(escalationOn = true)
        assertEquals(listOf(DraftError.ESCALATION_VALUES), TemporaryAuthorizationForm.validate(on))
        assertEquals(listOf(DraftError.ESCALATION_VALUES),
            TemporaryAuthorizationForm.validate(on.copy(escalationDurationMinutes = 4, escalationFrequencyMinutes = 5)))
        assertTrue(TemporaryAuthorizationForm.validate(on.copy(escalationDurationMinutes = 30, escalationFrequencyMinutes = 5)).isEmpty())
    }

    @Test fun buildComputesTheEndOrNone() {
        val a = TemporaryAuthorizationForm.build(base.copy(duration = TemporaryDuration.H2), 1_000, "x")
        assertEquals(1_000 + 120 * 60_000L, a.endMillis)
        assertNull(TemporaryAuthorizationForm.build(base.copy(duration = TemporaryDuration.ENDLESS), 1_000, "x").endMillis)
        assertEquals(emptyList<String>(), a.numbers)
    }

    @Test fun buildKeepsEscalationOnlyWhenOn() {
        val on = base.copy(escalationOn = true, escalationDurationMinutes = 30, escalationFrequencyMinutes = 5,
            afterMaximum = AfterMaximum.STOP)
        assertEquals(EscalationSettings(30, 5, AfterMaximum.STOP), TemporaryAuthorizationForm.build(on, 0, "x").escalation)
        assertNull(TemporaryAuthorizationForm.build(base, 0, "x").escalation)
    }

    @Test fun alertCountShownInTheForm() {
        assertEquals(7, TemporaryAuthorizationForm.alertCount(30, 5))
        assertNull(TemporaryAuthorizationForm.alertCount(30, null))
        assertNull(TemporaryAuthorizationForm.alertCount(4, 5))
    }

    @Test fun activeFirstSoonestEndFirst() {
        val list = listOf(
            TemporaryAuthorization("ended", "A", emptyList(), setOf(MessageApp.WHATSAPP), 0, 10),
            TemporaryAuthorization("endless", "B", emptyList(), setOf(MessageApp.WHATSAPP), 0, null),
            TemporaryAuthorization("soon", "C", emptyList(), setOf(MessageApp.WHATSAPP), 0, 200)
        )
        assertEquals(listOf("soon", "endless", "ended"), TemporaryAuthorizationForm.sortForDisplay(list, 100).map { it.id })
    }

    @Test fun severalNumbersSeparatedByCommas() {
        val a = TemporaryAuthorizationForm.build(base.copy(number = "06 12 34 56 78, +49 151 23456789 ;"), 0, "x")
        assertEquals(listOf("06 12 34 56 78", "+49 151 23456789"), a.numbers)
    }

    @Test fun customDatesMustEndAfterTheStartAndInTheFuture() {
        val custom = base.copy(duration = TemporaryDuration.CUSTOM)
        assertEquals(listOf(DraftError.DATES), TemporaryAuthorizationForm.validate(custom, now = 1_000))
        assertEquals(listOf(DraftError.DATES), TemporaryAuthorizationForm.validate(custom.copy(customEndMillis = 900), now = 1_000))
        assertEquals(listOf(DraftError.DATES),
            TemporaryAuthorizationForm.validate(custom.copy(customStartMillis = 5_000, customEndMillis = 4_000), now = 1_000))
        assertTrue(TemporaryAuthorizationForm.validate(custom.copy(customEndMillis = 2_000), now = 1_000).isEmpty())
    }

    @Test fun customDatesBuildAFutureWindow() {
        val a = TemporaryAuthorizationForm.build(
            base.copy(duration = TemporaryDuration.CUSTOM, customStartMillis = 5_000, customEndMillis = 9_000), 1_000, "x")
        assertEquals(5_000, a.startMillis)
        assertEquals(9_000L, a.endMillis)
        assertTrue(!TemporaryAuthorizationPolicy.isActive(a, 1_000) && TemporaryAuthorizationPolicy.isActive(a, 6_000))
    }

    @Test fun upcomingAuthorizationIsListedWithTheCurrentOnes() {
        val upcoming = TemporaryAuthorization("up", "U", emptyList(), setOf(MessageApp.WHATSAPP), 500, 900)
        val ended = TemporaryAuthorization("old", "O", emptyList(), setOf(MessageApp.WHATSAPP), 0, 50)
        assertTrue(TemporaryAuthorizationForm.isCurrent(upcoming, 100))
        assertEquals(listOf("up", "old"), TemporaryAuthorizationForm.sortForDisplay(listOf(ended, upcoming), 100).map { it.id })
    }
}
