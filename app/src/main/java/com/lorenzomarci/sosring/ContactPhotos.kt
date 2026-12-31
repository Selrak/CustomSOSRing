package com.lorenzomarci.sosring

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.PhoneLookup
import android.util.Log
import androidx.core.graphics.drawable.toBitmap
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * The photo of a person: the contact card first, else the one WhatsApp shows in its notifications.
 * The latter is kept on the phone, for the people of an access, a shortcut or the VIP list only.
 */
object ContactPhotos {
    private const val TAG = "SOSRing"
    private const val SIZE = 128
    private const val KEEP_MS = 24 * 60 * 60_000L

    private class Known(val photo: Bitmap?)
    private val cache = ConcurrentHashMap<AccessPerson, Known>()
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun cached(person: AccessPerson): Bitmap? = cache[person]?.photo

    /** Everyone whose photo may be shown. */
    fun people(context: Context): Set<AccessPerson> {
        val store = TemporaryAuthorizationStore(context)
        return (store.all().flatMap { it.people } + store.shortcuts().flatMap { it.people } +
            PrefsManager(context).getContacts().map(::of)).toSet()
    }

    fun of(vip: VipContact) = AccessPerson(vip.name, listOf(vip.number))

    /** Reads the photos not read yet, or all of them again; [onChange] on the main thread if one is new. */
    fun load(context: Context, people: Collection<AccessPerson>, again: Boolean, onChange: () -> Unit) {
        val wanted = people.filter { again || !cache.containsKey(it) }
        if (wanted.isEmpty()) return
        val app = context.applicationContext
        worker.execute {
            var changed = false
            wanted.forEach { p ->
                val before = cache[p]
                val photo = fromCard(app, p) ?: fromWhatsApp(app, p)
                cache[p] = Known(photo)
                if (if (photo == null) before?.photo != null else before?.photo?.sameAs(photo) != true) changed = true
            }
            if (changed) main.post(onChange)
        }
    }

    private fun fromCard(context: Context, p: AccessPerson): Bitmap? = try {
        p.numbers.firstNotNullOfOrNull { number ->
            context.contentResolver.query(Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                arrayOf(PhoneLookup.PHOTO_THUMBNAIL_URI), null, null, null)?.use { c ->
                generateSequence { if (c.moveToNext()) c else null }.firstNotNullOfOrNull { read(context, it.getString(0)) }
            }
        } ?: if (p.numbers.isNotEmpty() || p.name.isBlank()) null else {
            val wanted = TemporaryAuthorizationPolicy.normalizeName(p.name)
            context.contentResolver.query(Uri.withAppendedPath(Contacts.CONTENT_FILTER_URI, Uri.encode(p.name)),
                arrayOf(Contacts.DISPLAY_NAME, Contacts.PHOTO_THUMBNAIL_URI), null, null, null)?.use { c ->
                generateSequence { if (c.moveToNext()) c else null }
                    .filter { TemporaryAuthorizationPolicy.normalizeName(it.getString(0)) == wanted }
                    .firstNotNullOfOrNull { read(context, it.getString(1)) }
            }
        }
    } catch (e: Exception) {
        Log.w(TAG, "Contact photo not readable: ${e.javaClass.simpleName}")
        null
    }

    private fun read(context: Context, uri: String?): Bitmap? =
        uri?.let { context.contentResolver.openInputStream(Uri.parse(it))?.use(BitmapFactory::decodeStream) }

    // --- WhatsApp

    /** Not in the phone's backups: it comes back with the next message. */
    private fun folder(context: Context) = File(context.noBackupFilesDir, "photos")

    private fun file(context: Context, name: String): File? = TemporaryAuthorizationPolicy.normalizeName(name).takeIf { it.isNotEmpty() }?.let {
        val hash = MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) }
        File(folder(context), "$hash.png")
    }

    private fun fromWhatsApp(context: Context, p: AccessPerson): Bitmap? =
        file(context, p.name)?.takeIf { it.isFile }?.let { f ->
            BitmapFactory.decodeFile(f.path)?.let { photo -> if (isPlaceholder(photo)) null.also { f.delete() } else photo }
        }

    private fun isPlaceholder(photo: Bitmap): Boolean {
        val pixels = IntArray(photo.width * photo.height)
        photo.getPixels(pixels, 0, photo.width, 0, 0, photo.width, photo.height)
        return PhotoDiscPolicy.isPlaceholder(pixels)
    }

    /** Keeps the photo of a WhatsApp notification, if its sender is one of [people]. */
    fun keepFromWhatsApp(context: Context, notification: Notification, sender: android.app.Person?, name: String?, numbers: Set<String> = emptySet()) {
        val icon = notification.getLargeIcon() ?: sender?.icon
        Log.i(TAG, "WhatsApp notification photo: large=${notification.getLargeIcon() != null} sender=${sender?.icon != null}")
        val wanted = TemporaryAuthorizationPolicy.normalizeName(name)
        if (icon == null || (wanted.isEmpty() && numbers.isEmpty())) return
        val app = context.applicationContext
        worker.execute {
            try {
                val people = people(app)
                // Someone who is not in the contacts is shown by number.
                val person = people.firstOrNull { p -> numbers.any(p::covers) }
                    ?: people.firstOrNull { wanted.isNotEmpty() && TemporaryAuthorizationPolicy.normalizeName(it.name) == wanted } ?: return@execute
                val target = file(app, person.name) ?: return@execute
                if (System.currentTimeMillis() - target.lastModified() < KEEP_MS || fromCard(app, person) != null) return@execute
                val photo = icon.loadDrawable(app)?.toBitmap(SIZE, SIZE) ?: return@execute
                if (isPlaceholder(photo)) {
                    Log.i(TAG, "WhatsApp photo is the default silhouette: not kept")
                    return@execute
                }
                target.parentFile?.mkdirs()
                target.outputStream().use { photo.compress(Bitmap.CompressFormat.PNG, 100, it) }
                val name = TemporaryAuthorizationPolicy.normalizeName(person.name)
                cache.keys.filter { TemporaryAuthorizationPolicy.normalizeName(it.name) == name }.forEach { cache.remove(it) }
                Log.i(TAG, "WhatsApp photo kept")
            } catch (e: Exception) {
                Log.w(TAG, "WhatsApp photo not kept: ${e.javaClass.simpleName}")
            }
        }
    }

    /** Erases the photos of the people no longer in any list. */
    fun forgetOthers(context: Context) {
        val app = context.applicationContext
        worker.execute {
            val kept = people(app).mapNotNull { file(app, it.name)?.name }.toSet()
            folder(app).listFiles()?.filter { it.name !in kept }?.forEach { it.delete() }
        }
    }
}
