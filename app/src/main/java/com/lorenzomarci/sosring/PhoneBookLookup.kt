package com.lorenzomarci.sosring

import android.content.Context
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.util.Log

/** Finds the number of a phone-book contact from its display name (as WhatsApp shows it). */
object PhoneBookLookup {
    fun numberForName(context: Context, name: String?): String? {
        val wanted = TemporaryAuthorizationPolicy.normalizeName(name)
        if (wanted.isEmpty()) return null
        return try {
            val entries = mutableListOf<PhoneBookEntry>()
            context.contentResolver.query(
                Phone.CONTENT_URI, arrayOf(Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE),
                null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    if (TemporaryAuthorizationPolicy.normalizeName(c.getString(1)) != wanted) continue
                    val number = c.getString(2) ?: continue
                    entries += PhoneBookEntry(c.getLong(0), number, c.getInt(3) == Phone.TYPE_MOBILE)
                }
            }
            SharedContactParser.chooseNumber(entries)
        } catch (e: SecurityException) {
            Log.w("SOSRing", "Contacts permission missing for the number lookup")
            null
        }
    }
}
