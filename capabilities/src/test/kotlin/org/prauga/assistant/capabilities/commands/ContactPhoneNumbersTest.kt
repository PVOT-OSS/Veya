// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.commands

import android.Manifest
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ContactPhoneNumbersTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val people =
        listOf(
            ContactPhone(1, "Sam Lee", "+15550101", primary = false, mobile = true),
            ContactPhone(1, "Sam Lee", "+15550102", primary = true, mobile = false),
            ContactPhone(2, "Jo Park", "+15550601", primary = false, mobile = true),
            ContactPhone(2, "Jo Park", "+15550602", primary = false, mobile = true),
            ContactPhone(3, "Alex Roy", "+15550400", primary = false, mobile = true),
            ContactPhone(4, "Alex Kim", "+15550500", primary = false, mobile = true),
        )
    private val numbers =
        ContactPhoneNumbers(context) { word ->
            people.filter { person ->
                person.name.split(' ').any { it.startsWith(word, ignoreCase = true) }
            }
        }

    @Test
    fun theBestNumberOrEveryOneThatFits() {
        shadowOf(context).grantPermissions(Manifest.permission.READ_CONTACTS)
        assertEquals(listOf("+15550102"), numbers.of("Sam"))
        assertEquals(listOf("+15550601", "+15550602"), numbers.of("jo park"))
        assertEquals(listOf("+15550400", "+15550500"), numbers.of("alex"))
        assertEquals(emptyList<String>(), numbers.of("sam at six"))
        assertEquals(emptyList<String>(), numbers.of("nobody"))
    }

    @Test
    fun nothingWithoutReadingContacts() {
        shadowOf(context).denyPermissions(Manifest.permission.READ_CONTACTS)
        assertEquals(emptyList<String>(), numbers.of("Sam"))
    }
}
