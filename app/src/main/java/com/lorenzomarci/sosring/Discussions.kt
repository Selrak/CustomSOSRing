package com.lorenzomarci.sosring

import org.json.JSONArray
import org.json.JSONObject

/**
 * A group conversation of a chat app. [id]: the fingerprint of its conversation, null when only the
 * name is known (typed by hand, or a group call). [app] null: any.
 */
data class Discussion(val app: MessageApp?, val name: String, val id: String? = null) {
    /** By id when both have one: two groups may share a name, and one may be renamed. */
    fun isSame(other: Discussion): Boolean = (app == null || other.app == null || app == other.app) &&
        if (id != null && other.id != null) id == other.id
        else TemporaryAuthorizationPolicy.normalizeName(name).let { it.isNotEmpty() && it == TemporaryAuthorizationPolicy.normalizeName(other.name) }
}

/** What an access lets through from the group conversations; nothing by default, "everyone" included. */
data class DiscussionScope(
    val chosen: List<Discussion> = emptyList(),
    val all: Boolean = false,
    /** Also the messages that the people of the access write in any group. */
    val people: Boolean = false,
    /** After an alert, the next one comes after that many minutes or messages, whichever is first. Both null: every message. */
    val everyMinutes: Int? = 5,
    val everyMessages: Int? = 10
) {
    val hasGroups: Boolean get() = all || chosen.isNotEmpty()

    fun covers(d: Discussion): Boolean = all || chosen.any { it.isSame(d) }

    fun sharesGroup(other: DiscussionScope): Boolean =
        (all && other.hasGroups) || (other.all && hasGroups) || chosen.any(other::covers)
}

/** When a lively group alerts again. */
object DiscussionPace {
    /** The last alert, and how many messages stayed silent since. */
    data class State(val alertedAt: Long, val silent: Int)

    fun alerts(before: State?, now: Long, scope: DiscussionScope): Boolean = before == null || now < before.alertedAt ||
        (scope.everyMinutes == null && scope.everyMessages == null) ||
        (scope.everyMinutes != null && now - before.alertedAt >= scope.everyMinutes * 60_000L) ||
        (scope.everyMessages != null && before.silent + 1 >= scope.everyMessages)
}

object DiscussionPolicy {
    /** [person]: someone of the access who writes in a group that the access does not have. */
    data class Match(val access: TemporaryAuthorization, val person: AccessPerson?) {
        /** What the pace is counted on. A new activation starts afresh. */
        fun paceKey(d: Discussion): String = listOf(access.id, access.activatedMillis,
            if (person == null) "g:" + (d.id ?: d.name) else "p:" + TemporaryAuthorizationPolicy.normalizeName(person.name) + person.numbers.firstOrNull().orEmpty())
            .joinToString("|")
    }

    /** As for a person: the last activated access that lets this message through now. */
    fun matchMessage(
        list: List<TemporaryAuthorization>, now: Long, d: Discussion, senderName: String?, senderNumbers: Set<String>,
        night: NightHours, messageMillis: Long = now, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()
    ): Match? {
        val sender = TemporaryAuthorizationPolicy.normalizeName(senderName)
        return TemporaryAuthorizationPolicy.byPriority(list).filter {
            d.app in it.apps && TemporaryAuthorizationPolicy.isAvailable(it, now, night, zone) && !(it.exceptNight && night.contains(messageMillis, zone))
        }.firstNotNullOfOrNull { a ->
            if (a.discussions.covers(d)) Match(a, null)
            else if (!a.discussions.people) null
            else a.people.firstOrNull { p -> (sender.isNotEmpty() && TemporaryAuthorizationPolicy.normalizeName(p.name) == sender) || senderNumbers.any(p::covers) }
                ?.let { Match(a, it) }
        }
    }

    /** A group call is a call like any other for an access that has this group, and for it only. */
    fun callAccess(list: List<TemporaryAuthorization>, now: Long, d: Discussion, night: NightHours,
                   zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): TemporaryAuthorization? =
        TemporaryAuthorizationPolicy.callAccess(list.filter { it.discussions.covers(d) }, now, night, zone) { true }

    /** WhatsApp may add a count to the name of the group: "Foot (3 messages)". */
    fun cleanName(title: CharSequence?): String = title?.toString()?.replace(COUNT, "")?.trim().orEmpty()

    private val COUNT = Regex("\\s*\\(\\d+\\s+messages?\\)\\s*$", RegexOption.IGNORE_CASE)
}

/**
 * A name typed by hand may differ from the real one: case, accents, symbols and emoji, or one typing
 * error in a word of five letters or more. Never a digit nor a short word: "Classe 6A" is not "Classe
 * 6B". It stands for the one seen group that is the closest; if two are as close, for none.
 */
object TypedNames {
    private const val MIN_WORD = 5

    private fun words(name: String): List<String> = TemporaryAuthorizationPolicy.normalizeName(name)
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().split(" ").filter { it.isNotEmpty() }

    /** 0: the same words; 1: one typing error; null: another name. */
    private fun distance(a: String, b: String): Int? {
        val x = words(a)
        val y = words(b)
        if (x.isEmpty() || y.isEmpty()) return null
        if (x.joinToString("") == y.joinToString("")) return 0
        if (x.size != y.size) return null
        val (p, q) = x.zip(y).filter { (p, q) -> p != q }.singleOrNull() ?: return null
        return if (minOf(p.length, q.length) >= MIN_WORD && oneError(p, q)) 1 else null
    }

    /** One letter added, missing, replaced, or two neighbours swapped. */
    private fun oneError(a: String, b: String): Boolean {
        val start = a.commonPrefixWith(b).length
        val end = a.drop(start).commonSuffixWith(b.drop(start)).length
        val x = a.substring(start, a.length - end)
        val y = b.substring(start, b.length - end)
        return (x + y).none(Char::isDigit) && ((x.length <= 1 && y.length <= 1) || (x.length == 2 && x == y.reversed()))
    }

    fun resolve(typed: Discussion, seen: List<Discussion>): Discussion {
        if (typed.id != null) return typed
        val sameApp = seen.filter { typed.app == null || it.app == typed.app }
        sameApp.firstOrNull { it.isSame(typed) }?.let { return typed }   // Exact: also holds for a later group of that name.
        val close = sameApp.mapNotNull { d -> distance(typed.name, d.name)?.let { d to it } }
        val best = close.minOfOrNull { it.second } ?: return typed
        return close.filter { it.second == best }.map { it.first }.distinctBy { it.id ?: it.name }.singleOrNull() ?: typed
    }

    /** The seen group that [d] is, if any. */
    fun seenAs(d: Discussion, seen: List<Discussion>): Discussion? =
        seen.firstOrNull { it.isSame(d) } ?: resolve(d, seen).takeIf { it.id != null }

    /** The groups used elsewhere, offered in the panel: a name typed by hand only once it was seen in a notification. */
    fun offered(used: List<Discussion>, seen: List<Discussion>): List<Discussion> =
        used.mapNotNull { d -> seenAs(d, seen) ?: d.takeIf { it.id != null } }.distinctBy { it.id }

    /** For deciding only, never saved: the right group may be seen later, and then wins. */
    fun resolve(list: List<TemporaryAuthorization>, seen: List<Discussion>): List<TemporaryAuthorization> = list.map { a ->
        if (a.discussions.chosen.all { it.id != null }) a
        else a.copy(discussions = a.discussions.copy(chosen = a.discussions.chosen.map { resolve(it, seen) }))
    }
}

/** A group seen in a notification, offered in the panel. */
data class SeenDiscussion(val discussion: Discussion, val seenAt: Long)

object SeenDiscussions {
    const val KEEP_MS = 365 * 24 * 60 * 60_000L
    private const val MAX = 300
    private const val DAY = 24 * 60 * 60_000L

    /** The latest first. The same list is returned when there is nothing worth writing. */
    fun seen(list: List<SeenDiscussion>, d: Discussion, now: Long): List<SeenDiscussion> {
        val known = list.firstOrNull { it.discussion.isSame(d) }
        if (known != null && known.discussion == d && now - known.seenAt in 0 until DAY) return list
        return (listOf(SeenDiscussion(d, now)) + list.filterNot { it === known }).filter { now - it.seenAt < KEEP_MS }.take(MAX)
    }
}

object DiscussionCodec {
    private fun encode(d: Discussion) = JSONObject().put("name", d.name).apply {
        d.app?.let { put("app", it.storageId) }; d.id?.let { put("id", it) }
    }

    private fun decode(o: JSONObject) =
        Discussion(MessageApp.fromStorageId(o.optString("app")), o.optString("name"), o.optString("id").ifEmpty { null })

    private fun objects(array: JSONArray?): List<JSONObject> = array?.let { a -> (0 until a.length()).mapNotNull(a::optJSONObject) }.orEmpty()

    /** Nothing is written for an access without groups: the older ones stay as they were. */
    fun put(o: JSONObject, scope: DiscussionScope) {
        if (scope == DiscussionScope()) return
        o.put("discussions", JSONObject().put("chosen", JSONArray(scope.chosen.map(::encode))).put("all", scope.all).put("people", scope.people)
            .put("minutes", scope.everyMinutes ?: 0).put("messages", scope.everyMessages ?: 0))
    }

    fun read(access: JSONObject): DiscussionScope {
        val o = access.optJSONObject("discussions") ?: return DiscussionScope()
        return DiscussionScope(objects(o.optJSONArray("chosen")).map(::decode), o.optBoolean("all"), o.optBoolean("people"),
            o.optInt("minutes", 5).takeIf { it > 0 }, o.optInt("messages", 10).takeIf { it > 0 })
    }

    fun encodeList(list: List<Discussion>) = JSONArray(list.map(::encode))
    fun decodeList(array: JSONArray?): List<Discussion> = objects(array).map(::decode)

    fun encodeSeen(list: List<SeenDiscussion>): String = JSONArray(list.map { encode(it.discussion).put("at", it.seenAt) }).toString()

    fun decodeSeen(json: String?): List<SeenDiscussion> = runCatching {
        objects(JSONArray(json ?: "[]")).map { SeenDiscussion(decode(it), it.optLong("at")) }
    }.getOrDefault(emptyList())

    fun encodeOne(d: Discussion): String = encode(d).toString()
    fun decodeOne(json: String?): Discussion? = json?.takeIf { it.isNotEmpty() }?.let { runCatching { decode(JSONObject(it)) }.getOrNull() }
}
