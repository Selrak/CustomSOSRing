package com.lorenzomarci.sosring

import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import android.util.Log
import java.io.File
import java.security.MessageDigest

/**
 * Copies of the user's ringtones in device-protected storage, so that before the first unlock after
 * a reboot the alert plays the same sound as usual: the default ringtone, and each VIP's own
 * contact ringtone. Refreshed when the service starts (including the first unlock after a reboot),
 * when the default ringtone changes, and when the VIP list changes. The bundled sound is the
 * fallback when no copy exists.
 */
object RingtoneCache {
    private const val TAG = "SOSRing"
    private const val DIR = "ringtones"
    private const val DEFAULT_NAME = "default"
    private const val MAX_BYTES = 20L * 1024 * 1024

    /** File name of a VIP's ringtone copy: a hash, so no phone number appears on disk. */
    fun vipFileName(number: String): String = "vip_" + MessageDigest.getInstance("SHA-256")
        .digest(PhoneUtils.normalize(number).toByteArray()).joinToString("") { "%02x".format(it) }

    /** Which copy to play: the VIP's own, else the default ringtone, else none (bundled sound). */
    fun choose(vipName: String?, existing: Set<String>): String? = when {
        vipName != null && vipName in existing -> vipName
        DEFAULT_NAME in existing -> DEFAULT_NAME
        else -> null
    }

    fun fileFor(context: Context, vipNumber: String?): File? {
        val dir = dir(context)
        val existing = dir.list()?.toSet().orEmpty()
        return choose(vipNumber?.let(::vipFileName), existing)?.let { File(dir, it) }
    }

    /** Runs on a background thread: copying a ringtone is file I/O. */
    fun refreshAsync(context: Context, prefs: PrefsManager) {
        val app = context.applicationContext
        Thread({ refresh(app, prefs) }, "ringtone-cache").start()
    }

    @Synchronized
    fun refresh(context: Context, prefs: PrefsManager) {
        val dir = dir(context)
        val wanted = mutableSetOf<String>()
        val defaultUri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
        if (defaultUri != null && copy(context, defaultUri, File(dir, DEFAULT_NAME))) wanted += DEFAULT_NAME
        prefs.getContacts().forEach { vip ->
            val uri = ContactRingtoneHelper.getRingtoneUri(context, vip.number) ?: return@forEach
            val name = vipFileName(vip.number)
            if (copy(context, uri, File(dir, name))) wanted += name
        }
        dir.listFiles()?.filter { it.name !in wanted }?.forEach { it.delete() }
        Log.i(TAG, "Ringtone copies for locked boot: ${wanted.size} (default=${DEFAULT_NAME in wanted})")
    }

    private fun copy(context: Context, uri: Uri, target: File): Boolean = try {
        val tmp = File(target.parentFile, target.name + ".tmp")
        val copied = context.contentResolver.openInputStream(uri)?.use { input ->
            tmp.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > MAX_BYTES) error("ringtone larger than $MAX_BYTES bytes")
                    output.write(buffer, 0, n)
                }
                total
            }
        } ?: 0L
        if (copied > 0 && tmp.renameTo(target)) true else { tmp.delete(); false }
    } catch (e: Exception) {
        Log.w(TAG, "Could not copy a ringtone for locked boot: ${e.message}")
        File(target.parentFile, target.name + ".tmp").delete()
        false
    }

    private fun dir(context: Context): File =
        File(context.createDeviceProtectedStorageContext().filesDir, DIR).apply { mkdirs() }
}
