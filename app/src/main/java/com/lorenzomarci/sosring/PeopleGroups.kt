package com.lorenzomarci.sosring

import org.json.JSONArray
import org.json.JSONObject

/**
 * A name given to people who are together in an access or a shortcut. Several [sets] when someone was
 * added or removed: an access already started keeps its people, and the same name.
 */
data class PeopleGroup(val name: String, val sets: List<List<AccessPerson>>)

object PeopleGroups {
    const val MIN_PEOPLE = 2

    private fun find(groups: List<PeopleGroup>, people: List<AccessPerson>): PeopleGroup? =
        if (people.size < MIN_PEOPLE) null
        else groups.firstOrNull { g -> g.sets.any { TemporaryAccessRules.samePeople(it, people) } }

    /** The name shown wherever exactly these people are together. */
    fun nameOf(groups: List<PeopleGroup>, people: List<AccessPerson>): String? = find(groups, people)?.name

    /**
     * What the panel gives when saved. The same people: the group is renamed, or loses its name if [name]
     * is blank. Other people than the [former] ones: the group takes them too if its name was left as it
     * was, else it is another group. [used]: the people of the other accesses and shortcuts.
     */
    fun named(
        groups: List<PeopleGroup>, people: List<AccessPerson>, former: List<AccessPerson>, name: String,
        used: List<List<AccessPerson>>
    ): List<PeopleGroup> {
        if (people.size < MIN_PEOPLE) return groups
        val wanted = name.trim()
        val own = find(groups, people)
        if (wanted.isEmpty()) return groups.filterNot { it == own }
        val group = own ?: find(groups, former)?.takeIf { it.name == wanted } ?: return groups + PeopleGroup(wanted, listOf(people))
        val others = group.sets.filter { set ->
            !TemporaryAccessRules.samePeople(set, people) && used.any { TemporaryAccessRules.samePeople(it, set) }
        }
        return groups.map { if (it == group) PeopleGroup(wanted, listOf(people) + others) else it }
    }

    fun encode(groups: List<PeopleGroup>): String = JSONArray().apply {
        groups.forEach { g ->
            put(JSONObject().put("name", g.name).put("sets", JSONArray().apply { g.sets.forEach { put(TemporaryAuthorizationCodec.people(it)) } }))
        }
    }.toString()

    fun decode(json: String?): List<PeopleGroup> = runCatching {
        val all = JSONArray(json ?: "[]")
        (0 until all.length()).map { i ->
            val o = all.getJSONObject(i)
            val sets = o.getJSONArray("sets")
            PeopleGroup(o.getString("name"), (0 until sets.length()).map { TemporaryAuthorizationCodec.people(sets.getJSONArray(it)) })
        }
    }.getOrDefault(emptyList())
}
