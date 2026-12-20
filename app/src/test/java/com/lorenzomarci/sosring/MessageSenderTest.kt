package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MessageSenderTest {
    @Test fun prefersTheMessageSenderThenPersonThenTitles() {
        assertEquals("Paul", MessageSender.name("Paul", "P. Martin", "Conv", "Title"))
        assertEquals("P. Martin", MessageSender.name(" ", "P. Martin", "Conv", "Title"))
        assertEquals("Title", MessageSender.name(null, null, "", " Title "))
        assertNull(MessageSender.name(null, null, null, null))
    }
}
