package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContactImportPolicyTest {
    @Test fun uniqueOptionsDropsFormattingDuplicatesAndInvalidNumbers() {
        val result = ContactImportPolicy.uniqueOptions(
            listOf(
                ContactPhoneOption("+39 333 123 4567", "Mobile"),
                ContactPhoneOption("+393331234567", "Private"),
                ContactPhoneOption("12", "Invalid")
            )
        )
        assertEquals(listOf(ContactPhoneOption("+39 333 123 4567", "Mobile")), result)
    }

    private val first = "+393331234567"
    private val second = "+393339999999"

    @Test fun onePersonIsOneVipWithAllTheirNumbers() {
        assertEquals(listOf(VipContact("Sam", first, moreNumbers = listOf(second))), ContactImportPolicy.addVip("Sam", listOf(first, second), emptyList()))
    }

    @Test fun aNumberAlreadyThereIsNotAddedTwice() {
        val list = listOf(VipContact("Existing", "333 123 4567"))
        assertNull(ContactImportPolicy.addVip("Other", listOf(first), list))
    }

    @Test fun aNewNumberJoinsTheVipOfTheSamePerson() {
        val list = listOf(VipContact("Sam", first, callAlertMode = CallAlertMode.FIRST))
        assertEquals(listOf(list[0].copy(moreNumbers = listOf(second))), ContactImportPolicy.addVip("Sam", listOf(first, second), list))
    }

    @Test fun someoneElseWithTheSameNumberStaysApart() {
        val list = listOf(VipContact("Home", first))
        assertEquals(list + VipContact("Sam", second), ContactImportPolicy.addVip("Sam", listOf(first, second), list))
    }
}
