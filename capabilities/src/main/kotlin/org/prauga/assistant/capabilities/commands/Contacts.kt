// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.commands

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone

/** One phone number of one contact. */
data class ContactPhone(
    val contactId: Long,
    val name: String,
    val number: String,
    val primary: Boolean,
    val mobile: Boolean,
)

/** One email address of one contact. */
data class ContactEmail(
    val contactId: Long,
    val name: String,
    val address: String,
    val primary: Boolean,
)

/** Reads the phone's own contacts; needs READ_CONTACTS. */
fun interface ContactDirectory {
    /** Numbers of contacts whose name has a word starting with [word]. */
    fun phones(word: String): List<ContactPhone>
}

/** Reads the email addresses in the phone's own contacts; needs READ_CONTACTS. */
fun interface EmailDirectory {
    /** Addresses of contacts whose name has a word starting with [word]. */
    fun emails(word: String): List<ContactEmail>
}

class AndroidContacts(private val context: Context) : ContactDirectory, EmailDirectory {
    override fun phones(word: String): List<ContactPhone> {
        val uri = Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(word))
        val found = ArrayList<ContactPhone>()
        context.contentResolver.query(uri, PROJECTION, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                found +=
                    ContactPhone(
                        cursor.getLong(0),
                        cursor.getString(1).orEmpty(),
                        cursor.getString(2).orEmpty(),
                        cursor.getInt(3) != 0,
                        cursor.getInt(4) == Phone.TYPE_MOBILE,
                    )
            }
        }
        return found.filter { it.number.isNotBlank() }
    }

    override fun emails(word: String): List<ContactEmail> {
        val uri = Uri.withAppendedPath(Email.CONTENT_FILTER_URI, Uri.encode(word))
        val found = ArrayList<ContactEmail>()
        context.contentResolver.query(uri, EMAIL_PROJECTION, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                found +=
                    ContactEmail(
                        cursor.getLong(0),
                        cursor.getString(1).orEmpty(),
                        cursor.getString(2).orEmpty(),
                        cursor.getInt(3) != 0,
                    )
            }
        }
        return found.filter { it.address.isNotBlank() }
    }

    private companion object {
        val PROJECTION =
            arrayOf(
                Phone.CONTACT_ID,
                Phone.DISPLAY_NAME_PRIMARY,
                Phone.NUMBER,
                Phone.IS_SUPER_PRIMARY,
                Phone.TYPE,
            )
        val EMAIL_PROJECTION =
            arrayOf(
                Email.CONTACT_ID,
                Email.DISPLAY_NAME_PRIMARY,
                Email.ADDRESS,
                Email.IS_SUPER_PRIMARY,
            )
    }
}

/** Finds who the user means by a name, and which of their numbers or addresses to use. */
internal object ContactMatch {
    sealed interface Found {
        /** [value] is the number or address to use; [rest] the words after the name. */
        data class One(val name: String, val value: String, val rest: String) : Found

        data class Several(val names: List<String>) : Found

        data object None : Found
    }

    /**
     * The contact named at the start of [text], and the words after the name. The longest exact
     * name wins; a single contact whose name starts with the first word is taken as that person.
     */
    fun find(text: String, directory: ContactDirectory): Found =
        find(text, directory::phones, ContactPhone::contactId, ContactPhone::name) { numbers ->
            val best =
                numbers.firstOrNull { it.primary }
                    ?: numbers.firstOrNull { it.mobile }
                    ?: numbers[0]
            best.name to best.number
        }

    /** Like [find], for the person's email address: the primary one, else the first. */
    fun email(text: String, directory: EmailDirectory): Found =
        find(text, directory::emails, ContactEmail::contactId, ContactEmail::name) { addresses ->
            val best = addresses.firstOrNull { it.primary } ?: addresses[0]
            best.name to best.address
        }

    private inline fun <T> find(
        text: String,
        lookup: (String) -> List<T>,
        id: (T) -> Long,
        name: (T) -> String,
        best: (List<T>) -> Pair<String, String>,
    ): Found {
        val words = text.trim().split(SPACES).filter { it.isNotEmpty() }
        if (words.isEmpty()) return Found.None
        val people = lookup(words[0]).groupBy(id).values
        for (count in words.size downTo 1) {
            val wanted = words.take(count).joinToString(" ")
            val exact = people.filter { name(it[0]).equals(wanted, ignoreCase = true) }
            if (exact.size == 1) return one(best(exact[0]), words.drop(count))
            if (exact.size > 1) return Found.Several(exact.map { name(it[0]) }.distinct())
        }
        val byFirstName =
            people.filter { name(it[0]).split(SPACES)[0].equals(words[0], ignoreCase = true) }
        return when (byFirstName.size) {
            0 -> Found.None
            1 -> one(best(byFirstName[0]), words.drop(1))
            else -> Found.Several(byFirstName.map { name(it[0]) }.distinct().take(MAX_NAMES))
        }
    }

    private fun one(best: Pair<String, String>, rest: List<String>): Found =
        Found.One(best.first, best.second, rest.joinToString(" "))

    private val SPACES = Regex("\\s+")
    private const val MAX_NAMES = 3
}
