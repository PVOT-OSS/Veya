// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.commands

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import org.prauga.assistant.context.ContextSource
import org.prauga.assistant.context.ValueCandidate
import org.prauga.assistant.context.ValueChoice
import org.prauga.assistant.context.ValueResolver
import org.prauga.assistant.platform.android.shortcuts.ContactNumbers

data class ContactPhone(
    val contactId: Long,
    val name: String,
    val number: String,
    val primary: Boolean,
    val mobile: Boolean,
)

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

/**
 * The numbers to give another app's call or message for the person named: the best one, or every
 * equally good one so Veya asks. Two people of that name bring each one's.
 */
class ContactPhoneNumbers(
    private val context: Context,
    private val directory: ContactDirectory = AndroidContacts(context),
) : ContactNumbers {
    override fun of(name: String): List<String> {
        val granted =
            context.checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED
        if (!granted) return emptyList()
        return when (val found = ContactMatch.find(name, directory)) {
            is ContactMatch.Found.Several ->
                found.names.flatMap { numbers(ContactMatch.find(it, directory)) }.distinct()
            else -> numbers(found)
        }
    }

    private fun numbers(found: ContactMatch.Found): List<String> =
        when (found) {
            is ContactMatch.Found.One ->
                if (found.rest.isEmpty()) listOf(found.value) else emptyList()
            is ContactMatch.Found.Values -> if (found.rest.isEmpty()) found.values else emptyList()
            else -> emptyList()
        }
}

/** Finds who the user means by a name, and which of their numbers or addresses to use. */
internal object ContactMatch {
    sealed interface Found {
        /** [value] is the number or address to use; [rest] the words after the name. */
        data class One(val name: String, val value: String, val rest: String) : Found

        /** One person with several equally good [values]: the user picks, Veya doesn't guess. */
        data class Values(val name: String, val values: List<String>, val rest: String) : Found {
            /** This person with [chosen], when it is one of their values. */
            fun pick(chosen: String?): One? =
                values.firstOrNull { it == chosen }?.let { One(name, it, rest) }
        }

        data class Several(val names: List<String>) : Found

        data object None : Found
    }

    /**
     * The contact named at the start of [text], and the words after the name. The longest exact
     * name wins; a single contact whose name starts with the first word is taken as that person. Of
     * their numbers the primary one wins, then a mobile one; two equally good numbers are both
     * returned to ask about. The same number saved twice in different shapes counts once.
     */
    fun find(text: String, directory: ContactDirectory): Found =
        find(text, directory::phones, ContactPhone::contactId, ContactPhone::name) { numbers ->
            numbers.map {
                ValueCandidate(
                    it.number,
                    PHONE,
                    CONTACTS,
                    rank = if (it.primary) PRIMARY else if (it.mobile) MOBILE else 0,
                    key = sameNumber(it.number),
                )
            }
        }

    /** Like [find], for the person's email address: the primary one, else ask between several. */
    fun email(text: String, directory: EmailDirectory): Found =
        find(text, directory::emails, ContactEmail::contactId, ContactEmail::name) { addresses ->
            addresses.map {
                ValueCandidate(
                    it.address,
                    EMAIL,
                    CONTACTS,
                    rank = if (it.primary) PRIMARY else 0,
                    key = it.address.trim().lowercase(),
                )
            }
        }

    private inline fun <T> find(
        text: String,
        lookup: (String) -> List<T>,
        id: (T) -> Long,
        name: (T) -> String,
        candidates: (List<T>) -> List<ValueCandidate<String>>,
    ): Found {
        val words = text.trim().split(SPACES).filter { it.isNotEmpty() }
        if (words.isEmpty()) return Found.None
        val people = lookup(words[0]).groupBy(id).values
        for (count in words.size downTo 1) {
            val wanted = words.take(count).joinToString(" ")
            val exact = people.filter { name(it[0]).equals(wanted, ignoreCase = true) }
            if (exact.size == 1) {
                return person(name(exact[0][0]), candidates(exact[0]), words.drop(count))
            }
            if (exact.size > 1) return Found.Several(exact.map { name(it[0]) }.distinct())
        }
        val byFirstName = people.filter {
            name(it[0]).split(SPACES)[0].equals(words[0], ignoreCase = true)
        }
        return when (byFirstName.size) {
            0 -> Found.None
            1 -> person(name(byFirstName[0][0]), candidates(byFirstName[0]), words.drop(1))
            else -> Found.Several(byFirstName.map { name(it[0]) }.distinct().take(MAX_NAMES))
        }
    }

    private fun person(name: String, values: List<ValueCandidate<String>>, rest: List<String>) =
        when (val choice = ValueResolver.resolve(values)) {
            is ValueChoice.Use -> Found.One(name, choice.candidate.value, rest.joinToString(" "))
            is ValueChoice.Ask ->
                Found.Values(name, choice.candidates.map { it.value }, rest.joinToString(" "))
            ValueChoice.None -> Found.None
        }

    /**
     * What two numbers share when they are the same number: the last digits, as Android's caller ID
     * matching compares them, so "+1 555 0101" and "5550101" count once.
     */
    private fun sameNumber(number: String): String =
        number.filter(Char::isDigit).takeLast(MIN_MATCH).ifEmpty { number }

    private val SPACES = Regex("\\s+")
    private val CONTACTS = ContextSource(ContactsContract.AUTHORITY, ContactsContract.AUTHORITY)
    private const val PHONE = "phone"
    private const val EMAIL = "email"
    private const val PRIMARY = 2
    private const val MOBILE = 1
    private const val MIN_MATCH = 7
    private const val MAX_NAMES = 3
}
