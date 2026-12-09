// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ScreenSettingsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun usesTheScreenUntilTurnedOffAndRemembersIt() {
        val settings = ScreenSettings(context)
        assertTrue(settings.enabled.value)
        settings.setEnabled(false)
        assertFalse(settings.enabled.value)
        assertFalse(ScreenSettings(context).enabled.value)
    }
}
