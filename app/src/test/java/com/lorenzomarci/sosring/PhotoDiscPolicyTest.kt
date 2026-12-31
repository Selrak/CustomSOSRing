package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoDiscPolicyTest {
    private fun kind(vararg photos: Boolean) = PhotoDiscPolicy.kind(false, photos.toList())

    @Test fun upToFourPeopleShareTheDisc() {
        assertEquals(DiscKind.PHOTOS, kind(true))
        assertEquals(DiscKind.PHOTOS, kind(true, true, true, true))
        assertEquals("one photo is enough", DiscKind.PHOTOS, kind(false, true))
        assertEquals("five: a group", DiscKind.GROUP, kind(true, true, true, true, true))
    }

    @Test fun withoutAnyPhoto() {
        assertEquals("nothing for one person", DiscKind.NONE, kind(false))
        assertEquals(DiscKind.GROUP, kind(false, false))
        assertEquals(DiscKind.EVERYONE, PhotoDiscPolicy.kind(true, emptyList()))
    }
}
