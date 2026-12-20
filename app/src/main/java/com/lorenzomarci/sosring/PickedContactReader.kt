package com.lorenzomarci.sosring

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract

/**
 * Name and numbers of a contact chosen in the Android picker, read the same way as SOS Ring's VIP
 * import (HomeFragment): numbers labelled by type, primary first, duplicates removed by
 * [ContactImportPolicy.uniqueOptions]. Kept separate so the upstream file stays untouched.
 */
object PickedContactReader {
    fun read(context: Context, contactUri: Uri): Pair<String, List<ContactPhoneOption>> {
        var name = ""
        var contactId = ""
        context.contentResolver.query(
            contactUri, arrayOf(ContactsContract.Contacts.DISPLAY_NAME, ContactsContract.Contacts._ID), null, null, null
        )?.use {
            if (it.moveToFirst()) {
                name = it.getString(0).orEmpty()
                contactId = it.getString(1).orEmpty()
            }
        }
        if (contactId.isBlank()) return name to emptyList()
        val raw = mutableListOf<ContactPhoneOption>()
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL
            ),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?", arrayOf(contactId),
            ContactsContract.CommonDataKinds.Phone.IS_PRIMARY + " DESC"
        )?.use { c ->
            while (c.moveToNext()) {
                val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                    context.resources, c.getInt(1), c.getString(2)
                ).toString()
                raw += ContactPhoneOption(c.getString(0).orEmpty(), label)
            }
        }
        return name to ContactImportPolicy.uniqueOptions(raw)
    }
}
