package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupsTest {
    private val sam = AccessPerson("Sam", listOf("+33612345678"))
    private val lea = AccessPerson("Léa", emptyList())
    private val bob = AccessPerson("Bob", emptyList())
    private val foot = Discussion(MessageApp.WHATSAPP, "Foot", "f")
    private val choir = Discussion(MessageApp.WHATSAPP, "Chorale", "c")
    private val family = Group("g", "Famille", listOf(sam, lea), listOf(foot))
    private val duo = Group("d", "Duo", listOf(sam, lea))

    private fun access(own: List<AccessPerson>, vararg groups: Group, chosen: List<Discussion> = emptyList()) =
        Groups.expand(own, DiscussionScope(chosen), groups.toList()).let {
            TemporaryAuthorization("a", it.people, setOf(MessageApp.WHATSAPP), 0, null, discussions = it.discussions, groups = it.groups) }

    private fun reread(a: TemporaryAuthorization, groups: List<Group>) =
        TemporaryAuthorizationCodec.decode(TemporaryAuthorizationCodec.encode(listOf(a)), groups).single()

    @Test fun anAccessLetsTheMembersThrough() {
        val a = access(listOf(bob), family, chosen = listOf(choir))
        assertEquals(setOf(bob, sam, lea), a.people.toSet())
        assertTrue(a.covers("0612345678") && a.discussions.covers(foot) && a.discussions.covers(choir))
        assertEquals(listOf(bob) to listOf(choir), a.ownPeople to a.ownDiscussions)
        assertEquals(a, reread(a, listOf(family)))
    }

    @Test fun anAccessFollowsItsGroup() {
        val a = reread(access(listOf(bob), family), listOf(family.copy(people = listOf(lea), discussions = listOf(choir))))
        assertEquals(setOf(bob, lea), a.people.toSet())
        assertFalse(a.covers("0612345678") || a.discussions.covers(foot))
        assertTrue(a.discussions.covers(choir))
        val edited = Groups.follow(access(listOf(bob), family), listOf(family.copy(name = "Nous", people = listOf(lea, sam, AccessPerson("Zoé", emptyList())))))
        assertEquals("Nous" to 4, edited.groups.single().name to edited.people.size)
    }

    @Test fun aDeletedGroupLeavesItsMembers() {
        val a = Groups.follow(access(listOf(bob), family, duo), listOf(duo))
        assertEquals(listOf(duo), a.groups)
        assertEquals(setOf(bob, sam, lea), a.people.toSet())
        val alone = reread(Groups.follow(access(listOf(bob), family), emptyList()), emptyList())
        assertEquals(setOf(bob, sam, lea), alone.ownPeople.toSet())
        assertEquals(listOf(foot), alone.ownDiscussions)
    }

    @Test fun nobodyIsLostWhenTwoPeopleHaveTheSameName() {
        val other = AccessPerson("Sam", listOf("+33699999999"))
        val a = access(listOf(other), duo)
        assertTrue(a.covers("0699999999") && a.covers("0612345678"))
        assertEquals(listOf(other), reread(a, listOf(duo)).ownPeople)
    }

    @Test fun namingInThePanel() {
        val new = Groups.named(emptyList(), listOf(sam, lea), null, " Duo ", "d")
        assertEquals(duo, new.own)
        assertEquals("renamed", "Nous", Groups.named(new.groups, listOf(lea, sam), duo, "Nous", "x").groups.single().name)
        assertEquals("the group takes the one added", listOf(duo.copy(people = listOf(sam, lea, bob))), Groups.named(new.groups, listOf(sam, lea, bob), duo, "Duo", "x").groups)
        assertEquals("another name, another group", listOf(duo, Group("x", "Trio", listOf(sam, lea, bob))), Groups.named(new.groups, listOf(sam, lea, bob), duo, "Trio", "x").groups)
        assertEquals("blank: deleted", Groups.Named(emptyList(), null), Groups.named(new.groups, listOf(sam, lea), duo, " ", "x"))
        assertEquals("one person has no group", Groups.Named(new.groups, null), Groups.named(new.groups, listOf(sam), duo, "Duo", "x"))
    }

    @Test fun onlyExactlyTheSamePeopleJoinANewGroup() {
        assertTrue(Groups.isFor(duo, listOf(lea, sam), emptyList()))
        assertFalse(Groups.isFor(duo, listOf(lea, sam, bob), emptyList()))
        assertFalse(Groups.isFor(duo, listOf(lea, sam), listOf(family)))
        assertFalse("a number would be lost", Groups.isFor(duo, listOf(lea, sam.copy(numbers = sam.numbers + "+33699999999")), emptyList()))
    }

    @Test fun codecAndOldNames() {
        assertEquals(listOf(family, duo), Groups.decode(Groups.encode(listOf(family, duo))))
        assertEquals(emptyList<Group>(), Groups.decode("{"))
        val people = TemporaryAuthorizationCodec.people(listOf(sam, lea)).toString()
        val old = """[{"name":"Duo","sets":[$people,${TemporaryAuthorizationCodec.people(listOf(sam, bob))}]}]"""
        assertTrue(Groups.isOld(old))
        assertFalse(Groups.isOld(Groups.encode(listOf(duo))) || Groups.isOld(null))
        assertEquals(listOf(duo), Groups.fromOld(old) { "d" })
    }

    @Test fun theLogHasTheNameOfTheGroup() {
        assertEquals(listOf("Famille", "Bob"), EventLogPolicy.people(access(listOf(bob), family)))
    }

    @Test fun theReminderOfSomeoneRemovedEnds() {
        fun pending(name: String, d: Discussion? = null) = PendingEscalation("k", "a", 0, false, MessageApp.WHATSAPP, name, null, d)
        val before = access(emptyList(), family)
        val after = Groups.follow(before, listOf(family.copy(people = listOf(sam), discussions = emptyList())))
        assertTrue(ReminderPolicy.isOut(pending("lea"), before, after, emptySet()))
        assertFalse(ReminderPolicy.isOut(pending("Sam"), before, after, emptySet()))
        assertTrue(ReminderPolicy.isOut(pending("Zoé", foot), before, after, emptySet()))
        assertFalse("known by its conversation only", ReminderPolicy.isOut(pending("Autre"), before, after, emptySet()))
    }

    @Test fun aShortcutStartsAnAccessForItsGroup() {
        val m = Groups.expand(listOf(bob), DiscussionScope(), listOf(family))
        val s = AccessShortcut("s", m.people, apps = setOf(MessageApp.WHATSAPP), messageAlert = TemporaryMessageAlert.VIBRATE_ONLY,
            callMode = TemporaryCallMode.VIBRATE_ONLY, end = ShortcutEnd.Never, discussions = m.discussions, groups = m.groups)
        assertEquals(s, TemporaryAuthorizationCodec.decodeShortcuts(TemporaryAuthorizationCodec.encodeShortcuts(listOf(s)), groups = listOf(family)).single())
        val a = TemporaryAccessRules.tap(emptyList(), s, 1000, "a", NightHours.DEFAULT).single()
        assertEquals(listOf(family), a.groups)
        assertEquals(listOf(family), AccessForm.shortcutFrom(a, "t").groups)
        assertNull(a.stoppedMillis)
    }
}
