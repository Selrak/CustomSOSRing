package com.lorenzomarci.sosring

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.provider.ContactsContract.PhoneLookup
import android.util.Log
import java.io.File
import java.util.concurrent.Executors

/**
 * The event log: one JSON object per line, appended. Everything runs on its own thread and no failure
 * leaves this file, so that the log can neither delay nor break an alert.
 */
object EventLog {
    private const val TAG = "SOSRing"
    private const val PREFS = "event_log"
    private const val KEY_CLEARED_AT = "cleared_at"
    private const val KEY_LISTENER_LOST = "listener_lost"
    private const val SEEN = "event_log_seen"
    private const val TIDY_EVERY_MS = 24 * 60 * 60_000L

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    /** Before the first unlock the file cannot be opened: kept in memory until then. */
    private val waiting = mutableListOf<Pair<LogEvent, Collection<String>>>()
    private var tidiedAt = 0L
    private val passed = mutableSetOf<String>()

    private fun file(context: Context) = File(context.filesDir, "event_log.jsonl")
    private fun exported(context: Context) = File(File(context.cacheDir, "export"), "journal.txt")
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** [numbers] only serve to find the name; they are not written. */
    fun add(context: Context, event: LogEvent, numbers: Collection<String> = emptyList()) = run(context) { app ->
        if (!app.getSystemService(UserManager::class.java).isUserUnlocked) waiting += event to numbers
        else write(app, listOf(event to numbers))
    }

    fun add(context: Context, events: List<LogEvent>) = events.forEach { add(context, it) }

    /** After the first unlock. */
    fun unlocked(context: Context) = run(context) { app ->
        if (waiting.isNotEmpty()) write(app, waiting.toList())
        waiting.clear()
    }

    /** What started or ended by itself, written once however often this is called. */
    fun addPassed(context: Context, list: List<TemporaryAuthorization>, pauseUntil: Long, now: Long) {
        val new = EventLogPolicy.passed(list, pauseUntil, now).filter { passed.add(it.id!!) }
        if (new.isNotEmpty()) add(context, new)
    }

    fun listener(context: Context, connected: Boolean) = run(context) { app ->
        val p = prefs(app)
        if (p.getBoolean(KEY_LISTENER_LOST, false) != connected) return@run
        p.edit().putBoolean(KEY_LISTENER_LOST, !connected).apply()
        write(app, listOf(LogEvent(System.currentTimeMillis(),
            if (connected) EventKind.NOTIFICATIONS_BACK else EventKind.NOTIFICATIONS_LOST) to emptyList()))
    }

    /** Messaging apps post the same message several times: [event] is written once per [fingerprint]. */
    fun addMessage(context: Context, event: LogEvent, conversation: String, fingerprint: String, numbers: Collection<String>) = run(context) { app ->
        val seen = app.getSharedPreferences(SEEN, Context.MODE_PRIVATE)
        val value = fingerprint.take(16)
        if (seen.getString(conversation.take(16), null)?.substringBefore(':') == value) return@run
        seen.edit().putString(conversation.take(16), "$value:${event.at}").apply()
        write(app, listOf(event to numbers))
    }

    /** Oldest first, handed over on the main thread. */
    fun read(context: Context, done: (List<LogEvent>) -> Unit) = run(context) { app ->
        val events = runCatching { EventLogPolicy.merge(load(app), System.currentTimeMillis()) }.getOrDefault(emptyList())
        main.post { done(events) }
    }

    fun clear(context: Context, done: () -> Unit) = run(context) { app ->
        prefs(app).edit().putLong(KEY_CLEARED_AT, System.currentTimeMillis()).commit()
        app.getSharedPreferences(SEEN, Context.MODE_PRIVATE).edit().clear().commit()
        file(app).delete()
        exported(app).delete()
        main.post(done)
    }

    /** The text to share, replaced at each export. */
    fun export(context: Context, text: String, done: (File?) -> Unit) = run(context) { app ->
        val target = runCatching { exported(app).apply { parentFile?.mkdirs(); writeText(text) } }.getOrNull()
        main.post { done(target) }
    }

    private fun run(context: Context, action: (Context) -> Unit) {
        val app = context.applicationContext ?: context
        try {
            io.execute {
                try {
                    action(app)
                } catch (e: Exception) {
                    Log.w(TAG, "Event log: ${e.javaClass.simpleName}")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Event log refused: ${e.javaClass.simpleName}")
        }
    }

    private fun load(app: Context): List<LogEvent> =
        file(app).takeIf { it.exists() }?.useLines { lines -> lines.filter { it.isNotBlank() }.mapNotNull(EventLogCodec::decode).toList() }.orEmpty()

    private fun write(app: Context, events: List<Pair<LogEvent, Collection<String>>>) {
        // An access that ended before the log was erased must not come back.
        val clearedAt = prefs(app).getLong(KEY_CLEARED_AT, 0L)
        val text = events.filter { it.first.at > clearedAt }.joinToString("") { (event, numbers) ->
            // The line break comes first: a line cut short by a crash does not spoil the next one.
            "\n" + EventLogCodec.encode(event.copy(who = if (event.kind in EventLogPolicy.FROM_SOMEONE) nameOf(app, event, numbers) else EventLogPolicy.safeName(event.who), group = EventLogPolicy.safeName(event.group)))
        }
        if (text.isNotEmpty()) file(app).appendText(text)
        tidy(app)
    }

    /** Once a day: forgets what is older than 60 days. */
    private fun tidy(app: Context) {
        val now = System.currentTimeMillis()
        if (now - tidiedAt in 0 until TIDY_EVERY_MS) return
        tidiedAt = now
        val all = load(app)
        val kept = EventLogPolicy.merge(all, now)
        if (kept.size < all.size) {
            val temporary = File(app.filesDir, "event_log.tmp")
            temporary.writeText(kept.joinToString("") { "\n" + EventLogCodec.encode(it) })
            temporary.renameTo(file(app))
        }
        val seen = app.getSharedPreferences(SEEN, Context.MODE_PRIVATE)
        val old = seen.all.filterValues { v -> (v as? String)?.substringAfter(':')?.toLongOrNull().let { it == null || it < now - EventLogPolicy.KEEP_MS } }
        if (old.isNotEmpty()) seen.edit().apply { old.keys.forEach { remove(it) } }.apply()
    }

    private fun nameOf(app: Context, event: LogEvent, known: Collection<String>): String? {
        val store = TemporaryAuthorizationStore(app)
        // A chat app gives a name only; the phone book, its numbers.
        val numbers = (known + SmsVipResolver.numbersForSender(app, event.app, event.who)).filter { it.isNotBlank() }
        return EventLogPolicy.personName(
            PrefsManager(app).getContacts().map(ContactPhotos::of),
            TemporaryAuthorizationPolicy.byPriority(store.all()).flatMap { it.people } + store.shortcuts().flatMap { it.people },
            (numbers + numbers.flatMap { PersonNumbers.of(app, it) }).distinct(),
            numbers.firstNotNullOfOrNull { cardName(app, it) }, event.who)
    }

    private fun cardName(app: Context, number: String): String? = try {
        app.contentResolver.query(Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
            arrayOf(PhoneLookup.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (_: SecurityException) {
        null
    }
}
