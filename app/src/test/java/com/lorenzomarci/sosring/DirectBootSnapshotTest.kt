package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class DirectBootSnapshotTest {
    private val config = LockedBootConfig(
        enabled = true, mode = CallAlertMode.SECOND, windowMinutes = 5, volumePercent = 80,
        vips = listOf(
            LockedBootVip("+33612345678", CallAlertMode.INHERIT),
            LockedBootVip("+4915550000339", CallAlertMode.FIRST)
        )
    )

    @Test fun roundTrip() {
        assertEquals(config, DirectBootSnapshot.decode(DirectBootSnapshot.encode(config)))
    }

    @Test fun missingOrBrokenSnapshotIsNull() {
        assertNull(DirectBootSnapshot.decode(null))
        assertNull(DirectBootSnapshot.decode("not json"))
    }

    @Test fun matchUsesPhoneFormatsAndPerVipMode() {
        assertEquals(CallAlertMode.SECOND, DirectBootSnapshot.match(config, "06 12 34 56 78")!!.second)
        assertEquals(CallAlertMode.FIRST, DirectBootSnapshot.match(config, "+4915550000339")!!.second)
        assertNull(DirectBootSnapshot.match(config, "+33100000000"))
        assertNull(DirectBootSnapshot.match(config, null))
    }

    @Test fun decodedValuesAreSanitised() {
        val c = DirectBootSnapshot.decode("""{"enabled":true,"mode":"INHERIT","window":7,"volume":5,"vips":[{"number":""}]}""")!!
        assertEquals(CallAlertMode.FIRST, c.mode)
        assertEquals(5, c.windowMinutes)
        assertEquals(25, c.volumePercent)
        assertEquals(0, c.vips.size)
    }

    @Test fun aSnapshotSavedWithAPauseAndQuietHoursIsStillRead() {
        val c = DirectBootSnapshot.decode("""{"enabled":true,"mode":"SECOND","window":5,"volume":80,"muteUntil":9,"quiet":[],"vips":[]}""")!!
        assertTrue(c.enabled)
    }
}
