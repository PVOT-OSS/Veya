// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.lockscreen

import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.R
import org.prauga.assistant.understanding.Lexicon
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LockScreenPolicyTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val settings = LockScreenSettings(context)
    private val policy = LockScreenPolicy(context, settings)

    private fun lock(locked: Boolean) {
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(locked)
    }

    @Test
    fun everythingRunsWhileUnlocked() {
        lock(false)
        assertTrue(policy.allows("compose.email"))
        assertTrue(policy.allows("time.now"))
    }

    @Test
    fun onlySafeCommandsRunWhileLocked() {
        lock(true)
        listOf("time.now", "command.timer", "device.torch.on", "math.convert", "talk.greeting")
            .forEach { assertTrue(it, policy.allows(it)) }
        listOf(
                "compose.email",
                "command.call.contact",
                "calendar.next",
                "search.phone",
                "app.open",
                "command.alarms",
                "writer.answer",
            )
            .forEach { assertFalse(it, policy.allows(it)) }
    }

    @Test
    fun turningTheSettingOffHoldsBackEverythingWhileLocked() {
        assertTrue(settings.enabled.value)
        settings.setEnabled(false)
        lock(true)
        assertFalse(policy.allows("time.now"))
        lock(false)
        assertTrue(policy.allows("time.now"))
        assertFalse(LockScreenSettings(context).enabled.value)
    }

    @Test
    fun theSafeListNamesOnlyRealIntents() {
        val safe = context.resources.getStringArray(R.array.lock_screen_intents).toSet()
        assertEquals(emptySet<String>(), safe - Lexicon.english().intentIds)
    }
}
