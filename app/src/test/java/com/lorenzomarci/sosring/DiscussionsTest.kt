package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscussionsTest {
    private val minute = 60_000L
    private val noNight = NightHours(0, 0)
    private val foot = Discussion(MessageApp.WHATSAPP, "Foot", "id1")
    private val other = Discussion(MessageApp.WHATSAPP, "Famille", "id2")
    private val sam = AccessPerson("Sam", listOf("+33612345678"))

    private fun access(id: String, scope: DiscussionScope = DiscussionScope(), people: List<AccessPerson> = emptyList(), everyone: Boolean = false,
                       start: Long = 0, calls: TemporaryCallMode = TemporaryCallMode.VIBRATE_ONLY, apps: Set<MessageApp> = MessageApp.entries.toSet()) =
        TemporaryAuthorization(id, people, apps, start, null, TemporaryMessageAlert.VIBRATE_ONLY, calls, everyone = everyone, discussions = scope)

    private fun find(list: List<TemporaryAuthorization>, d: Discussion = foot, sender: String = "Zoé", vararg numbers: String) =
        DiscussionPolicy.matchMessage(list, 100, d, sender, numbers.toSet(), noNight)?.access?.id

    @Test fun aGroupIsFoundByIdThenByName() {
        assertTrue(foot.isSame(foot.copy(name = "Foot du jeudi")))
        assertFalse("two groups of the same name", foot.isSame(foot.copy(id = "id3")))
        assertTrue("typed by hand", foot.isSame(Discussion(null, " foot ")))
        assertFalse("another app", foot.isSame(Discussion(MessageApp.TELEGRAM, "Foot")))
        assertEquals("Foot", DiscussionPolicy.cleanName("Foot (3 messages)"))
    }

    @Test fun onlyTheChosenGroups() {
        val list = listOf(access("a", DiscussionScope(listOf(foot))))
        assertEquals("a", find(list))
        assertEquals(null, find(list, other))
        assertEquals("everyone is not for the groups", null, find(listOf(access("e", everyone = true))))
        assertEquals("unless asked", "e", find(listOf(access("e", DiscussionScope(all = true), everyone = true))))
        assertEquals("without the messages", null, find(listOf(access("a", DiscussionScope(listOf(foot)), apps = emptySet()))))
        assertEquals("the last activated applies", "b", find(list + access("b", DiscussionScope(all = true), start = 50)))
    }

    @Test fun someoneWhoWritesInAGroup() {
        assertEquals(null, find(listOf(access("s", people = listOf(sam))), sender = "Sam"))
        val s = listOf(access("s", DiscussionScope(people = true), listOf(sam)))
        assertEquals("s", find(s, sender = "sam"))
        assertEquals("s", find(s, sender = "Samuel D", numbers = arrayOf("06 12 34 56 78")))
        assertEquals(null, find(s, sender = "Zoé"))
    }

    @Test fun aDirectMessageIsNotForAGroupAccess() {
        assertEquals(TemporaryAuthorizationPolicy.Match.None, TemporaryAuthorizationPolicy.matchMessage(
            listOf(access("a", DiscussionScope(all = true))), 100, MessageApp.WHATSAPP, "Foot", null, null, noNight))
    }

    @Test fun groupCalls() {
        fun call(vararg list: TemporaryAuthorization) = DiscussionPolicy.callAccess(list.toList(), 100, Discussion(MessageApp.WHATSAPP, "foot"), noNight)?.id
        assertEquals("a", call(access("a", DiscussionScope(listOf(foot)))))
        assertEquals("messages only", null, call(access("a", DiscussionScope(listOf(foot)), calls = TemporaryCallMode.NONE)))
        assertEquals(null, call(access("e", everyone = true)))
        assertEquals("the option is for messages", null, call(access("s", DiscussionScope(people = true), listOf(sam))))
    }

    private fun alerts(scope: DiscussionScope, times: List<Long>): List<Int> {
        var state: DiscussionPace.State? = null
        return times.mapIndexedNotNull { i, t ->
            if (DiscussionPace.alerts(state, t, scope)) { state = DiscussionPace.State(t, 0); i + 1 }
            else { state = state!!.copy(silent = state!!.silent + 1); null }
        }
    }

    @Test fun theFirstOfTheTwoLimitsApplies() {
        val quick = List(25) { it * 1_000L }
        assertEquals("the 10th after each alert", listOf(1, 11, 21), alerts(DiscussionScope(), quick))
        assertEquals("five minutes", listOf(1, 3, 4), alerts(DiscussionScope(), listOf(0, 4 * minute, 5 * minute, 20 * minute)))
        assertEquals(listOf(1), alerts(DiscussionScope(everyMessages = null), quick))
        assertEquals(listOf(1, 3), alerts(DiscussionScope(everyMinutes = null, everyMessages = 2), listOf(0, 9 * minute, 10 * minute)))
        assertEquals("no limit", 25, alerts(DiscussionScope(everyMinutes = null, everyMessages = null), quick).size)
        assertTrue("the clock went back", DiscussionPace.alerts(DiscussionPace.State(10 * minute, 0), minute, DiscussionScope()))
    }

    @Test fun codec() {
        val scope = DiscussionScope(listOf(foot, Discussion(null, "Chorale")), people = true, everyMinutes = null, everyMessages = 3)
        val a = access("a", scope, listOf(sam))
        assertEquals(listOf(a), TemporaryAuthorizationCodec.decode(TemporaryAuthorizationCodec.encode(listOf(a))))
        val s = AccessForm.shortcutFrom(a, "s")
        assertEquals(scope, TemporaryAuthorizationCodec.decodeShortcuts(TemporaryAuthorizationCodec.encodeShortcuts(listOf(s))).single().discussions)
        assertEquals(scope, TemporaryAccessRules.tap(emptyList(), s, 5, "n", noNight).single().discussions)
        assertEquals("the panel keeps them", scope, AccessForm.build(AccessForm.draftOf(a, 5), 5, noNight, "x", a).discussions)
        assertFalse("nothing new without groups", TemporaryAuthorizationCodec.encode(listOf(access("b"))).contains("discussions"))
        assertEquals(foot, DiscussionCodec.decodeOne(DiscussionCodec.encodeOne(foot)))
    }

    @Test fun seenGroupsStayAYear() {
        val day = 24 * 60 * minute
        val one = SeenDiscussions.seen(emptyList(), foot, 0)
        assertSame("nothing to write", one, SeenDiscussions.seen(one, foot, minute))
        assertEquals(listOf(other, foot), SeenDiscussions.seen(one, other, 300 * day).map { it.discussion })
        assertEquals(listOf(other), SeenDiscussions.seen(one, other, 366 * day).map { it.discussion })
        assertEquals("renamed", listOf("Foot 2"), SeenDiscussions.seen(one, foot.copy(name = "Foot 2"), minute).map { it.discussion.name })
        assertEquals(one, DiscussionCodec.decodeSeen(DiscussionCodec.encodeSeen(one)))
    }

    @Test fun aReminderYieldsToALaterAccessForTheSameGroup() {
        val p = PendingEscalation("k", "a", 0, false, MessageApp.WHATSAPP, "Zoé", null, foot)
        val a = access("a", DiscussionScope(listOf(foot)))
        assertFalse(EscalationPlan.isOverruled(p, listOf(a), 100, noNight))
        assertFalse(EscalationPlan.isOverruled(p, listOf(a, access("b", everyone = true, start = 50)), 100, noNight))
        assertTrue(EscalationPlan.isOverruled(p, listOf(a, access("b", DiscussionScope(all = true), start = 50)), 100, noNight))
    }

    @Test fun aTypedNameForgivesSmallDifferences() {
        fun found(typed: String, vararg seen: String) = TypedNames.resolve(Discussion(null, typed),
            seen.mapIndexed { i, n -> Discussion(MessageApp.WHATSAPP, n, "id$i") }).id?.removePrefix("id")?.toInt()?.let { seen[it] }
        assertEquals("⚽ Foot du jeudi !", found("foot du jeudi", "⚽ Foot du jeudi !", "Famille"))
        assertEquals("Équipe-projet", found("equipe projet", "Équipe-projet"))
        for (typo in listOf("Famile", "Famillle", "Fanille", "Famlile")) assertEquals(typo, "Famille", found(typo, "Famille", "Foot"))
        assertEquals("two errors", null, found("Fanile", "Famille"))
        assertEquals("digits count", null, found("Classe 6A", "Classe 6B"))
        assertEquals(null, found("Promotion2024", "Promotion2025"))
        assertEquals("short words count", null, found("Famille D", "Famille B"))
        assertEquals("as close to both", null, found("Marine", "Marina", "Marino"))
        assertEquals("the same letters win over an error", "Marine !", found("Marine", "Marina", "Marine !"))
        assertEquals("only symbols", null, found("⚽", "🎵"))
    }

    @Test fun aTypedNameIsResolvedToDecide() {
        val seen = listOf(foot, Discussion(MessageApp.WHATSAPP, "Famille", "id2"))
        val a = access("a", DiscussionScope(listOf(Discussion(null, "famile"))))
        assertEquals("a", find(TypedNames.resolve(listOf(a), seen), other))
        assertEquals(null, find(TypedNames.resolve(listOf(a), seen)))
    }

    @Test fun aTypedNameIsOfferedElsewhereOnlyOnceSeen() {
        val typed = Discussion(null, "famile")
        assertEquals(emptyList<Discussion>(), TypedNames.offered(listOf(typed), listOf(foot)))
        assertEquals("by its real name, once", listOf(other, foot), TypedNames.offered(listOf(typed, Discussion(null, "famille"), other, foot), listOf(foot, other)))
        assertEquals("seen more than a year ago", listOf(foot), TypedNames.offered(listOf(foot), emptyList()))
    }

    @Test fun inGroupsNeedsSomeone() {
        fun people(d: AccessDraft) = AccessForm.build(d.copy(discussions = d.discussions.copy(people = true)), 5, noNight, "x").discussions.people
        assertTrue(people(AccessDraft(listOf(sam))))
        assertFalse(people(AccessDraft(everyone = true)))
        assertFalse(people(AccessDraft(listOf(sam), discussions = DiscussionScope(all = true))))
        val groupOnly = AccessDraft(discussions = DiscussionScope(listOf(foot)))
        assertEquals(null, AccessForm.validate(groupOnly, AccessForm.build(groupOnly, 5, noNight, "x"), 5))
    }

    @Test fun logAndConflicts() {
        val a = access("a", DiscussionScope(listOf(foot)), listOf(sam))
        assertEquals(listOf("Sam", "Foot"), EventLogPolicy.people(a))
        val e = LogEvent(1, EventKind.MESSAGE, who = "Zoé", group = "Foot", why = EventReason.GROUP_PACE, access = listOf("Foot"))
        assertEquals(e, EventLogCodec.decode(EventLogCodec.encode(e)))
        assertFalse(EventLogPolicy.isEssential(e))
        val rings = access("r", DiscussionScope(all = true), calls = TemporaryCallMode.RING_ONLY)
        assertTrue(TemporaryAccessRules.inConflict(a, rings))
        assertFalse("everyone is not for the groups", TemporaryAccessRules.inConflict(rings, access("e", everyone = true)))
    }
}
