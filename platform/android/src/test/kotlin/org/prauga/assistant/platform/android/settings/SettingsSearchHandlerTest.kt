// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.settings

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.understanding.Lexicon
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SettingsSearchHandlerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val lexicon = Lexicon.english()
    private val launched = mutableListOf<Intent>()
    private var refuse: (Intent) -> Boolean = { false }

    private val nightLight =
        SettingEntry(
            title = "Night Light",
            provider = "org.settings",
            keywords = listOf("yellow screen", "warm"),
            screen = "Display",
            key = "night_display",
            fragment = "org.settings.NightDisplaySettings",
        )
    private val timeout =
        SettingEntry(
            title = "Screen timeout",
            provider = "org.settings",
            screen = "Display",
            key = "screen_timeout",
            action = "android.settings.DISPLAY_SETTINGS",
            targetPackage = "org.settings",
        )
    private val soundAdvanced =
        SettingEntry("Advanced", "org.settings", screen = "Sound", key = "a")
    private val wifiAdvanced = SettingEntry("Advanced", "org.settings", screen = "Wi-Fi", key = "b")

    private val handler =
        SettingsSearchHandler(
            context,
            lexicon,
            { listOf(nightLight, timeout, timeout, soundAdvanced, wifiAdvanced) },
            launch = {
                if (refuse(it)) throw ActivityNotFoundException()
                launched += it
            },
            background = { it.run() },
            clock = { 0L },
        )

    private fun find(text: String) = handler.match(Utterance(text, Utterance.Fillers.of(lexicon)))

    private fun found(text: String) = checkNotNull(find(text)) { text }

    @Test
    fun opensASettingByNameWithItHighlighted() {
        val match = found("open screen timeout")
        assertEquals("Screen timeout (Display)", handler.label(match))
        val outcome = runBlocking { handler.execute(match) }
        assertEquals(IntentOutcome.Reply("Opening Screen timeout."), outcome)
        val intent = launched.single()
        assertEquals("android.settings.DISPLAY_SETTINGS", intent.action)
        assertEquals("org.settings", intent.`package`)
        assertEquals("screen_timeout", intent.getStringExtra(":settings:fragment_args_key"))
    }

    @Test
    fun aPageWithoutItsOwnIntentOpensThroughSettingsSearch() {
        runBlocking { handler.execute(found("night light")) }
        val intent = launched.single()
        assertEquals("com.android.settings.SEARCH_RESULT_TRAMPOLINE", intent.action)
        assertEquals(
            "org.settings.NightDisplaySettings",
            intent.getStringExtra(":settings:show_fragment"),
        )
        assertEquals("night_display", intent.getStringExtra(":settings:fragment_args_key"))
    }

    @Test
    fun findsASettingByItsKeywords() {
        val match = found("yellow screen settings")
        runBlocking { handler.execute(match) }
        assertEquals(
            "night_display",
            launched.single().getStringExtra(":settings:fragment_args_key"),
        )
    }

    @Test
    fun twoPagesWithTheSameNameAreLeftToAsk() {
        assertNull(find("open advanced"))
    }

    @Test
    fun aPageThatWontOpenSaysSo() {
        refuse = { true }
        val outcome = runBlocking { handler.execute(found("night light")) }
        assertEquals(IntentOutcome.Failed("Couldn't open Night Light."), outcome)
    }

    @Test
    fun unrelatedRequestsAreNotSettings() {
        assertNull(find("what time is it"))
    }
}
