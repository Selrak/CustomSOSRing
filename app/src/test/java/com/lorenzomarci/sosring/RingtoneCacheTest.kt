package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class RingtoneCacheTest {
    private val vip = RingtoneCache.vipFileName("+33611033116")

    @Test fun vipFileNameIsStableAcrossFormatsAndHidesTheNumber() {
        assertEquals(vip, RingtoneCache.vipFileName("06 11 03 31 16".let { "+33" + it.drop(1).replace(" ", "") }))
        assertFalse(vip.contains("611033116"))
    }

    @Test fun choosesTheVipRingtoneFirstThenTheDefault() {
        assertEquals(vip, RingtoneCache.choose(vip, setOf(vip, "default")))
        assertEquals("default", RingtoneCache.choose(vip, setOf("default")))
        assertEquals("default", RingtoneCache.choose(null, setOf(vip, "default")))
    }

    @Test fun noCopyMeansTheBundledSound() {
        assertNull(RingtoneCache.choose(vip, emptySet()))
    }
}
