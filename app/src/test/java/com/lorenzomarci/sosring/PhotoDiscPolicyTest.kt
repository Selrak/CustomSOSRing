package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test fun aFlatSilhouetteIsNotAPhoto() {
        val dark = 0xFF24244A.toInt(); val violet = 0xFFA78BFA.toInt()
        assertTrue(PhotoDiscPolicy.isPlaceholder(IntArray(1000) { if (it % 6 == 0) violet else if (it % 50 == 0) 0xFF000000.toInt() + it else dark }))
        assertTrue("transparent", PhotoDiscPolicy.isPlaceholder(IntArray(100)))
        assertFalse(PhotoDiscPolicy.isPlaceholder(IntArray(4096) { (0xFF000000L or (it * 4099L and 0xFFFFFF)).toInt() }))
    }
}
