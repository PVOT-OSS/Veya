// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.me

import android.content.ContentResolver
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import org.prauga.assistant.context.MyCard

class ContactCardReader(private val resolver: ContentResolver) {
    /** The device owner's profile card, or null when the phone has none. Needs READ_CONTACTS. */
    fun profile(): MyCard? = read(ContactsContract.Profile.CONTENT_URI)

    fun contact(contact: Uri): MyCard? = read(contact)

    private fun read(contact: Uri): MyCard? {
        var name = ""
        var phone = ""
        var email = ""
        val data = Uri.withAppendedPath(contact, ContactsContract.Contacts.Data.CONTENT_DIRECTORY)
        resolver.query(data, PROJECTION, null, null, SORT)?.use { cursor ->
            while (cursor.moveToNext()) {
                val value = cursor.getString(VALUE).orEmpty().trim()
                if (name.isEmpty()) name = cursor.getString(NAME).orEmpty().trim()
                when (cursor.getString(MIME_TYPE)) {
                    Phone.CONTENT_ITEM_TYPE -> if (phone.isEmpty()) phone = value
                    Email.CONTENT_ITEM_TYPE -> if (email.isEmpty()) email = value
                }
            }
        }
        return MyCard(name, phone, email).takeUnless { it.isEmpty }
    }

    private companion object {
        val PROJECTION =
            arrayOf(
                ContactsContract.Data.DISPLAY_NAME_PRIMARY,
                ContactsContract.Data.MIMETYPE,
                ContactsContract.Data.DATA1,
            )
        const val NAME = 0
        const val MIME_TYPE = 1
        const val VALUE = 2
        const val SORT = "${ContactsContract.Data.IS_SUPER_PRIMARY} DESC"
    }
}
