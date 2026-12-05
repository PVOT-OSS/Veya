// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PreferredAppsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun choicesPersistAndClearingGoesBackToTheDefaults() {
        val preferred = PreferredApps(context)
        preferred.set(Capability.MAP, "net.osmand")
        preferred.set(Capability.TEXT, "org.prauga.messages")
        assertEquals("net.osmand", PreferredApps(context).of(Capability.MAP))
        preferred.clear()
        assertEquals(emptyMap<Capability, String>(), preferred.all.value)
        assertNull(PreferredApps(context).of(Capability.TEXT))
    }
}
