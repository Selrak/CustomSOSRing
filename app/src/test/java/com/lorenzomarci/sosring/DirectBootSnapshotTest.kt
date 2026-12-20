package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DirectBootSnapshotTest {
    private val config = LockedBootConfig(
        enabled = true, mode = CallAlertMode.SECOND, windowMinutes = 5, volumePercent = 80,
        vips = listOf(
            LockedBootVip("+33611033116", CallAlertMode.INHERIT),
            LockedBootVip("+4915888620339", CallAlertMode.FIRST)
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
        assertEquals(CallAlertMode.SECOND, DirectBootSnapshot.match(config, "06 11 03 31 16")!!.second)
        assertEquals(CallAlertMode.FIRST, DirectBootSnapshot.match(config, "+4915888620339")!!.second)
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
}
