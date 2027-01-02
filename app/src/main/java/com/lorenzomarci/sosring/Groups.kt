package com.lorenzomarci.sosring

import org.json.JSONArray
import org.json.JSONObject

/**
 * A group: a name and its members, people and group conversations. It exists by itself; the accesses
 * and shortcuts that use it follow its changes at once.
 */
data class Group(val id: String, val name: String, val people: List<AccessPerson> = emptyList(), val discussions: List<Discussion> = emptyList())

/**
 * In memory, an access holds everyone it lets through, those of its [Group]s included, so that no
 * decision needs to know about groups. Only what was chosen apart from the groups is saved with it.
 */
object Groups {
    const val MIN_PEOPLE = 2

    /** Whom an access or a shortcut lets through, and the groups they come from. */
    data class Members(val people: List<AccessPerson>, val discussions: DiscussionScope, val groups: List<Group>)

    /** Nothing would be lost by leaving [p] out of a list that has [others]. */
    private fun isIn(p: AccessPerson, others: List<AccessPerson>) = others.any { q ->
        TemporaryAuthorizationPolicy.normalizeName(p.name) == TemporaryAuthorizationPolicy.normalizeName(q.name) && p.numbers.all(q::covers)
    }

    fun ownPeople(people: List<AccessPerson>, groups: List<Group>): List<AccessPerson> =
        if (groups.isEmpty()) people else groups.flatMap { it.people }.let { members -> people.filterNot { isIn(it, members) } }

    fun ownDiscussions(chosen: List<Discussion>, groups: List<Group>): List<Discussion> =
        if (groups.isEmpty()) chosen else groups.flatMap { it.discussions }.let { members -> chosen.filterNot { d -> members.any(d::isSame) } }

    /** Those chosen apart, then those of the groups, each once. */
    fun expand(own: List<AccessPerson>, scope: DiscussionScope, groups: List<Group>): Members {
        if (groups.isEmpty()) return Members(own, scope, groups)
        val people = groups.flatMap { it.people }.fold(ownPeople(own, groups)) { kept, p -> if (isIn(p, kept)) kept else kept + p }
        val discussions = groups.flatMap { it.discussions }.fold(ownDiscussions(scope.chosen, groups)) { kept, d -> if (kept.any(d::isSame)) kept else kept + d }
        return Members(people, scope.copy(chosen = discussions), groups)
    }

    /** After a change of the groups. Those of a deleted group stay, one by one. */
    fun follow(m: Members, groups: List<Group>): Members {
        if (m.groups.isEmpty()) return m
        val kept = m.groups.mapNotNull { g -> groups.firstOrNull { it.id == g.id } }
        val deleted = m.groups.filter { g -> kept.none { it.id == g.id } }
        return expand(ownPeople(m.people, m.groups) + deleted.flatMap { it.people },
            m.discussions.copy(chosen = ownDiscussions(m.discussions.chosen, m.groups) + deleted.flatMap { it.discussions }), kept)
    }

    fun follow(a: TemporaryAuthorization, groups: List<Group>): TemporaryAuthorization =
        follow(Members(a.people, a.discussions, a.groups), groups).let { a.copy(people = it.people, discussions = it.discussions, groups = it.groups) }

    fun follow(s: AccessShortcut, groups: List<Group>): AccessShortcut =
        follow(Members(s.people, s.discussions, s.groups), groups).let { s.copy(people = it.people, discussions = it.discussions, groups = it.groups) }

    /** The group of exactly these people. */
    fun of(groups: List<Group>, people: List<AccessPerson>): Group? = if (people.size < MIN_PEOPLE) null
        else groups.firstOrNull { it.discussions.isEmpty() && TemporaryAccessRules.samePeople(it.people, people) }

    /** Whether an access without a group, for [people], becomes one for [g]: exactly the same, and nothing is lost. */
    fun isFor(g: Group, people: List<AccessPerson>, groups: List<Group>): Boolean =
        groups.isEmpty() && of(listOf(g), people) != null && people.all { isIn(it, g.people) }

    data class Named(val groups: List<Group>, val own: Group?)

    /**
     * What the "name of the group" of the panel gives. The same people: their group is renamed, or
     * deleted if [name] is blank. Others: the [former] group takes them if its name was left as it was,
     * else it is a new group.
     */
    fun named(groups: List<Group>, people: List<AccessPerson>, former: Group?, name: String, newId: String): Named {
        if (people.size < MIN_PEOPLE) return Named(groups, null)
        val wanted = name.trim()
        val exact = of(groups, people)
        if (wanted.isEmpty()) return Named(groups.filterNot { it == exact }, null)
        val group = exact ?: groups.firstOrNull { it.id == former?.id && it.name == wanted }
            ?: return Group(newId, wanted, people).let { Named(groups + it, it) }
        val changed = group.copy(name = wanted, people = people)
        return Named(groups.map { if (it.id == group.id) changed else it }, changed)
    }

    fun encode(groups: List<Group>): String = JSONArray().apply {
        groups.forEach { g ->
            put(JSONObject().put("id", g.id).put("name", g.name).put("people", TemporaryAuthorizationCodec.people(g.people))
                .put("discussions", DiscussionCodec.encodeList(g.discussions)))
        }
    }.toString()

    fun decode(json: String?): List<Group> = objects(json) { o ->
        Group(o.getString("id"), o.getString("name"), TemporaryAuthorizationCodec.people(o.getJSONArray("people")),
            DiscussionCodec.decodeList(o.optJSONArray("discussions")))
    }

    private fun <T> objects(json: String?, read: (JSONObject) -> T): List<T> = runCatching {
        JSONArray(json ?: "[]").let { a -> (0 until a.length()).map { read(a.getJSONObject(it)) } }
    }.getOrDefault(emptyList())

    // --- until 02/01/2027 a group was only a name laid on sets of people, found by comparing them

    fun isOld(json: String?): Boolean = json?.contains("\"sets\":") == true

    /** The latest set of each name. */
    fun fromOld(json: String?, newId: () -> String): List<Group> = objects(json) { o ->
        Group(newId(), o.getString("name"), TemporaryAuthorizationCodec.people(o.getJSONArray("sets").getJSONArray(0)))
    }
}
