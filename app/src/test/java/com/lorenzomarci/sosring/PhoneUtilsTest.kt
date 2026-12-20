package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneUtilsTest {

    @Test
    fun normalizeStripsSeparators() {
        assertEquals("+39393207780", PhoneUtils.normalize("+39 393 207 780"))
        assertEquals("+39393207780", PhoneUtils.normalize("+39-393-207-780"))
        assertEquals("+39393207780", PhoneUtils.normalize("+39(393)207.780"))
    }

    @Test
    fun normalizeConvertsDoubleZeroToPlus() {
        assertEquals("+39393207780", PhoneUtils.normalize("0039393207780"))
        assertEquals("+12125551234", PhoneUtils.normalize("0012125551234"))
    }

    @Test
    fun normalizeItalianLongNumberWithoutPrefix() {
        assertEquals("+393932077480", PhoneUtils.normalize("393932077480"))
    }

    @Test
    fun normalizeItalianLocalMobile() {
        // Italian mobile: 3XX XXX XXXX = 10 digits without prefix → +39 prefixed
        assertEquals("+393932077480", PhoneUtils.normalize("3932077480"))
        assertEquals("+393201234567", PhoneUtils.normalize("3201234567"))
    }

    @Test
    fun normalizePreservesAlreadyInternational() {
        assertEquals("+39393207780", PhoneUtils.normalize("+39393207780"))
        assertEquals("+12125551234", PhoneUtils.normalize("+12125551234"))
    }

    @Test
    fun normalizeDoesNotPrefixShortItalianNumber() {
        assertEquals("3934", PhoneUtils.normalize("3934"))
        assertEquals("39345", PhoneUtils.normalize("39345"))
        assertEquals("393456", PhoneUtils.normalize("393456"))
    }

    @Test
    fun normalizeIsIdempotent() {
        val input = "+39393207780"
        assertEquals(input, PhoneUtils.normalize(PhoneUtils.normalize(input)))
    }

    @Test
    fun normalizeHandlesEmptyAndWhitespace() {
        assertEquals("", PhoneUtils.normalize(""))
        assertEquals("+39", PhoneUtils.normalize("   +39   "))
    }

    @Test
    fun matches_sameNormalizedNumber_returnsTrue() {
        assertTrue(PhoneUtils.matches("3401234567", "+39 340 123 4567"))
    }

    @Test
    fun matches_differentNumbersSameSuffix_returnsFalse() {
        assertFalse(PhoneUtils.matches("+393401234567", "+393391234567"))
    }

    @Test
    fun matches_blankInput_returnsFalse() {
        assertFalse(PhoneUtils.matches("", "+393401234567"))
        assertFalse(PhoneUtils.matches("   ", "+393401234567"))
    }

    @Test
    fun matches_germanNationalVsInternational_returnsTrue() {
        assertTrue(PhoneUtils.matches("+491761234567", "01761234567"))
    }

    @Test
    fun matches_italianLandlineNationalVsInternational_returnsTrue() {
        assertTrue(PhoneUtils.matches("+390461234567", "0461234567"))
    }

    @Test
    fun matches_usNumberNotRewrittenToItaly_returnsTrue() {
        assertTrue(PhoneUtils.matches("3037551234", "+13037551234"))
    }

    @Test
    fun matches_italianMobileStillMatches_returnsTrue() {
        assertTrue(PhoneUtils.matches("+393358027893", "3358027893"))
    }

    @Test
    fun matches_differentInternationalNumbers_returnsFalse() {
        assertFalse(PhoneUtils.matches("+3912345678", "+3987654321"))
    }

    @Test
    fun matches_shortNumbersDoNotSuffixMatch_returnsFalse() {
        assertFalse(PhoneUtils.matches("123", "456123"))
    }

    @Test
    fun matches_trunkStripUnderfitsButUnstrippedSuffixFits_returnsTrue() {
        assertTrue(PhoneUtils.matches("01111111", "+901111111"))
    }

    // French formats (spec: 06…, 07…, +336…, +337…, 0033…, spaces, dots, dashes, parentheses).
    @Test
    fun matches_frenchMobileInEveryCommonFormat_returnsTrue() {
        val stored = "+33611033116"
        for (incoming in listOf(
            "0611033116", "06 11 03 31 16", "06.11.03.31.16", "06-11-03-31-16",
            "+33 6 11 03 31 16", "+33 (0)6 11 03 31 16", "0033611033116", "+33611033116"
        )) {
            assertTrue("$incoming should match $stored", PhoneUtils.matches(incoming, stored))
            assertTrue("$stored should match $incoming", PhoneUtils.matches(stored, incoming))
        }
    }

    @Test
    fun matches_french07Mobile_returnsTrue() {
        assertTrue(PhoneUtils.matches("07 81 22 33 44", "+33781223344"))
    }

    @Test
    fun matches_differentFrenchMobiles_returnsFalse() {
        assertFalse(PhoneUtils.matches("0611033116", "+33611033117"))
        assertFalse(PhoneUtils.matches("0611033116", "+33711033116"))
    }

    @Test
    fun matches_germanMobileFormats_returnsTrue() {
        assertTrue(PhoneUtils.matches("0176 78999881", "+4917678999881"))
        assertTrue(PhoneUtils.matches("004917678999881", "+4917678999881"))
    }
}
