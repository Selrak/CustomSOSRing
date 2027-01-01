package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Test

class PeopleGroupsTest {
    private val sam = AccessPerson("Sam", listOf("+33612345678"))
    private val lea = AccessPerson("Léa", emptyList())
    private val bob = AccessPerson("Bob", emptyList())
    private val duo = listOf(sam, lea)
    private val trio = listOf(sam, lea, bob)
    private val none = emptyList<AccessPerson>()

    private fun name(groups: List<PeopleGroup>, vararg people: AccessPerson) = PeopleGroups.nameOf(groups, people.toList())

    @Test fun theNameFollowsExactlyThesePeople() {
        val g = PeopleGroups.named(emptyList(), duo, none, " Foot ", emptyList())
        assertEquals("Foot", name(g, sam, lea))
        assertEquals("another order, another way to write", "Foot", name(g, lea.copy(name = "lea"), AccessPerson("Samuel", listOf("06 12 34 56 78"))))
        assertEquals(null, name(g, sam, lea, bob))
        assertEquals(null, name(g, sam))
        assertEquals("one person has no group name", emptyList<PeopleGroup>(), PeopleGroups.named(emptyList(), listOf(sam), none, "Foot", emptyList()))
    }

    @Test fun someoneAddedKeepsTheNameOnBothSides() {
        val g = PeopleGroups.named(emptyList(), duo, none, "Foot", emptyList())
        val more = PeopleGroups.named(g, trio, duo, "Foot", listOf(duo))
        assertEquals("Foot" to "Foot", name(more, sam, lea) to name(more, sam, lea, bob))
        val renamed = PeopleGroups.named(more, trio, trio, "Foot du jeudi", listOf(duo, trio))
        assertEquals("renamed everywhere", listOf("Foot du jeudi", "Foot du jeudi"), listOf(name(renamed, sam, lea), name(renamed, sam, lea, bob)))
        assertEquals("people no longer together anywhere are forgotten", null, name(PeopleGroups.named(g, trio, duo, "Foot", emptyList()), sam, lea))
    }

    @Test fun otherPeopleWithAnotherNameAreAnotherGroup() {
        val g = PeopleGroups.named(emptyList(), duo, none, "Foot", emptyList())
        val two = PeopleGroups.named(g, trio, duo, "Famille", listOf(duo))
        assertEquals("Foot" to "Famille", name(two, sam, lea) to name(two, sam, lea, bob))
        assertEquals("a new access by the same name is not linked", 2, PeopleGroups.named(g, trio, none, "Autre", listOf(duo)).size)
    }

    @Test fun aBlankNameRemovesIt() {
        val g = PeopleGroups.named(emptyList(), duo, none, "Foot", emptyList())
        assertEquals(emptyList<PeopleGroup>(), PeopleGroups.named(g, duo, duo, " ", listOf(duo)))
        assertEquals("the former people keep theirs", g, PeopleGroups.named(g, trio, duo, "", listOf(duo)))
    }

    @Test fun codec() {
        val g = listOf(PeopleGroup("Foot", listOf(trio, duo)), PeopleGroup("Famille", listOf(listOf(lea, bob))))
        assertEquals(g, PeopleGroups.decode(PeopleGroups.encode(g)))
        assertEquals(emptyList<PeopleGroup>(), PeopleGroups.decode(null))
        assertEquals(emptyList<PeopleGroup>(), PeopleGroups.decode("{"))
    }

    @Test fun theLogHasTheNameOfTheGroup() {
        val a = TemporaryAuthorization("a", duo, setOf(MessageApp.WHATSAPP), 0, null)
        assertEquals(listOf("Sam", "Léa"), EventLogPolicy.people(a))
        assertEquals(listOf("Foot"), EventLogPolicy.people(a.copy(groupName = "Foot")))
    }
}
