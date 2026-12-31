package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Test

class NoticeTextTest {
    private fun names(max: Int, vararg names: String) = NoticeText.names(names.toList(), "Several contacts") { it.length <= max }

    @Test fun severalPeople_shorterAndShorter() {
        assertEquals("Camille DURAND, Zoe, Tom", names(30, "Camille DURAND", "Zoe", "Tom"))
        assertEquals("Camille DURAND, +2", names(20, "Camille DURAND", "Zoe", "Tom"))
        assertEquals("C. DURAND, +2", names(15, "Camille DURAND", "Zoe", "Tom"))
        assertEquals("Several contacts", names(10, "Camille DURAND", "Zoe", "Tom"))
    }

    @Test fun onePerson_initialThenCutByTheView() {
        assertEquals("Camille DURAND", names(14, "Camille DURAND"))
        assertEquals("C. DURAND", names(13, "Camille DURAND"))
        assertEquals("C. DURAND", names(3, "Camille DURAND"))
    }

    @Test fun initial_leavesSingleWordsAndNumbers() {
        assertEquals("Maximilien", NoticeText.initial("Maximilien"))
        assertEquals("+33 1 00 00 00 00", NoticeText.initial("+33 1 00 00 00 00"))
        assertEquals("J. de la Tour", NoticeText.initial("jean de la Tour"))
    }
}
