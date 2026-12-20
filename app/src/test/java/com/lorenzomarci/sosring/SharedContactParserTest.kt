package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedContactParserTest {
    @Test fun whatsappVCard() {
        val v = "BEGIN:VCARD\r\nVERSION:3.0\r\nN:Dupont;Hélène;;;\r\nFN:Hélène Dupont\r\n" +
            "TEL;type=CELL;waid=33611033116:+33 6 11 03 31 16\r\nEND:VCARD"
        assertEquals(SharedContact("Hélène Dupont", "+33 6 11 03 31 16"), SharedContactParser.fromVCard(v))
    }

    @Test fun vCardWithoutFnUsesNAndUnfoldsLines() {
        val v = "BEGIN:VCARD\nVERSION:2.1\nN:Martin;Paul\nTEL;CELL:06 11\n 03 31 16\nEND:VCARD"
        assertEquals(SharedContact("Paul Martin", "06 1103 31 16"), SharedContactParser.fromVCard(v))
    }

    @Test fun escapedCommaInName() {
        assertEquals("Martin, Paul", SharedContactParser.fromVCard("BEGIN:VCARD\nFN:Martin\\, Paul\nEND:VCARD")!!.name)
    }

    @Test fun notAVCard() {
        assertNull(SharedContactParser.fromVCard("hello"))
        assertNull(SharedContactParser.fromVCard(null))
    }

    @Test fun exportedChatSubjects() {
        assertEquals("Marie", SharedContactParser.fromSubject("Discussion WhatsApp avec Marie")!!.name)
        assertEquals("Paul M.", SharedContactParser.fromSubject("WhatsApp Chat with Paul M.")!!.name)
        assertNull(SharedContactParser.fromSubject("Photo de vacances"))
    }

    @Test fun plainTextIsANumberOrNothing() {
        assertEquals("+33 6 11 03 31 16", SharedContactParser.fromText(" +33 6 11 03 31 16 ")!!.number)
        assertNull(SharedContactParser.fromText("Rendez-vous à 18 h"))
    }
}
