package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedContactParserTest {
    @Test fun whatsappVCard() {
        val v = "BEGIN:VCARD\r\nVERSION:3.0\r\nN:Dupont;Hélène;;;\r\nFN:Hélène Dupont\r\n" +
            "TEL;type=CELL;waid=33612345678:+33 6 12 34 56 78\r\nEND:VCARD"
        assertEquals(SharedContact("Hélène Dupont", "+33 6 12 34 56 78"), SharedContactParser.fromVCard(v))
    }

    @Test fun vCardWithoutFnUsesNAndUnfoldsLines() {
        val v = "BEGIN:VCARD\nVERSION:2.1\nN:Martin;Paul\nTEL;CELL:06 12\n 34 56 78\nEND:VCARD"
        assertEquals(SharedContact("Paul Martin", "06 1234 56 78"), SharedContactParser.fromVCard(v))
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
        assertEquals("+33 6 12 34 56 78", SharedContactParser.fromText(" +33 6 12 34 56 78 ")!!.number)
        assertNull(SharedContactParser.fromText("Rendez-vous à 18 h"))
    }

    @Test fun unsavedContactSubjectGivesTheNumberToo() {
        assertEquals(SharedContact("+49 1555 0000339", "+49 1555 0000339"),
            SharedContactParser.fromSubject("Discussion WhatsApp avec +49 1555 0000339"))
        assertNull(SharedContactParser.fromSubject("Discussion WhatsApp avec Marie")!!.number)
    }

    @Test fun phoneBookNumberIsChosenOnlyWhenUnambiguous() {
        val one = PhoneBookEntry(1, "06 12 34 56 78", true)
        assertEquals("06 12 34 56 78", SharedContactParser.chooseNumber(listOf(one)))
        // the same number stored twice in different formats is still one number
        assertEquals("06 12 34 56 78", SharedContactParser.chooseNumber(listOf(one, PhoneBookEntry(1, "+33612345678", true))))
        // a mobile and a landline: the mobile
        assertEquals("06 12 34 56 78", SharedContactParser.chooseNumber(listOf(one, PhoneBookEntry(1, "01 45 67 89 00", false))))
        // two mobiles: the user picks
        assertNull(SharedContactParser.chooseNumber(listOf(one, PhoneBookEntry(1, "07 81 22 33 44", true))))
        // two contacts with the same name: no guess
        assertNull(SharedContactParser.chooseNumber(listOf(one, PhoneBookEntry(2, "07 81 22 33 44", true))))
        assertNull(SharedContactParser.chooseNumber(emptyList()))
    }
}
