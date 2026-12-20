package com.lorenzomarci.sosring

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log

/**
 * Receives a share (a contact card from WhatsApp or Contacts, an exported WhatsApp chat, or a
 * number) and opens the temporary access form prefilled with the name and number found.
 */
class ShareToTemporaryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.i("SOSRing", "Share received: type=${intent.type}")
        val contact = runCatching { extract(intent) }.onFailure { Log.w("SOSRing", "Share not understood: ${it.message}") }
            .getOrNull()?.let { c ->
                // WhatsApp gives only the name: look its number up in the phone book.
                if (c.number == null) c.copy(number = PhoneBookLookup.numberForName(this, c.name)) else c
            }
        startActivity(Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN_TEMPORARY, true)
            contact?.name?.let { putExtra(MainActivity.EXTRA_PREFILL_NAME, it) }
            contact?.number?.let { putExtra(MainActivity.EXTRA_PREFILL_NUMBER, it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        })
        finish()
    }

    private fun extract(intent: Intent): SharedContact? {
        val stream: Uri? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
        // Only a contact card is read. An exported WhatsApp chat is also a shared file: its content
        // (the conversation) is never opened, only the subject that names the contact.
        val isVCard = listOfNotNull(intent.type, stream?.let(contentResolver::getType))
            .any { it.contains("vcard", ignoreCase = true) }
        // Only shared content (never a file path), and at most 64 KB (readNBytes needs API 33).
        val streamText = stream?.takeIf { isVCard && it.scheme == "content" }?.let { uri ->
            runCatching {
                contentResolver.openInputStream(uri)?.use { input ->
                    val buf = ByteArray(64 * 1024)
                    var n = 0
                    while (n < buf.size) { val r = input.read(buf, n, buf.size - n); if (r < 0) break; n += r }
                    String(buf, 0, n, Charsets.UTF_8)
                }
            }.getOrNull()
        }
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        return SharedContactParser.fromVCard(streamText)
            ?: SharedContactParser.fromVCard(text)
            ?: SharedContactParser.fromSubject(intent.getStringExtra(Intent.EXTRA_SUBJECT))
            ?: SharedContactParser.fromText(text)
    }
}
