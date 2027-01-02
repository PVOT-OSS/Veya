// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.suggest

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.core.IntentChoice
import org.prauga.assistant.platform.binder.Signal
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AndroidSuggestionNotifierTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val notifications = shadowOf(context.getSystemService(NotificationManager::class.java))
    private val inbox = SuggestionInbox()
    private val notifier = AndroidSuggestionNotifier(context, inbox)

    @Before
    fun allowNotifications() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @Test
    fun packageNamesWithCollidingHashesHaveDifferentPendingIntents() {
        val firstPackage = "org.example.Aa"
        val secondPackage = "org.example.BB"
        assertEquals(firstPackage.hashCode(), secondPackage.hashCode())

        notifier.suggest(signal(firstPackage), choice("first"))
        notifier.suggest(signal(secondPackage), choice("second"))

        val firstTap =
            requireNotNull(notifications.getNotification(firstPackage, 1)).contentIntent
        val secondTap =
            requireNotNull(notifications.getNotification(secondPackage, 1)).contentIntent
        assertNotNull(firstTap)
        assertNotNull(secondTap)
        assertNotEquals(firstTap, secondTap)
    }

    private fun signal(packageName: String) =
        Signal(packageName, packageName, "note", "item", 0, Sensitivity.PERSONAL, null, true)

    private fun choice(id: String) = IntentChoice(id, id, mapOf("@app" to id))
}
