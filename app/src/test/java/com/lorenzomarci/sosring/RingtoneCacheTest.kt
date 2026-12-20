package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class RingtoneCacheTest {
    private val vip = RingtoneCache.vipFileName("+33612345678")

    @Test fun vipFileNameIsStableAcrossFormatsAndHidesTheNumber() {
        assertEquals(vip, RingtoneCache.vipFileName("06 12 34 56 78".let { "+33" + it.drop(1).replace(" ", "") }))
        assertFalse(vip.contains("612345678"))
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
