// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.MainActivity
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class EntriesTest {
    private fun send(text: CharSequence?, type: String = "text/plain") =
        Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_TEXT, text)

    @Test
    fun sharedTextIsOfferedTrimmed() {
        assertEquals(Entry.Share("Dinner at 8"), Entries.of(send("  Dinner at 8\n")))
    }

    @Test
    fun selectedTextIsOfferedLikeSharedText() {
        val intent =
            Intent(Intent.ACTION_PROCESS_TEXT)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_PROCESS_TEXT, "milk")
        assertEquals(Entry.Share("milk"), Entries.of(intent))
    }

    @Test
    fun theAssistGestureAndVoiceCommandsOpenANewQuestion() {
        assertEquals(Entry.Ask, Entries.of(Intent(Intent.ACTION_ASSIST)))
        assertEquals(Entry.Ask, Entries.of(Intent(Intent.ACTION_VOICE_COMMAND)))
    }

    @Test
    fun veyasOwnWaysInOpenANewQuestionInVeya() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val intent = Entries.ask(context)
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals(Entry.Ask, Entries.of(intent))
    }

    @Test
    fun emptyOrNonTextSharesAreIgnored() {
        assertNull(Entries.of(send("   ")))
        assertNull(Entries.of(send(null)))
        assertNull(Entries.of(send("photo", type = "image/png")))
        assertNull(Entries.of(Intent(Intent.ACTION_MAIN)))
    }

    @Test
    fun aShareReopenedFromRecentAppsIsNotOfferedAgain() {
        val replayed = send("Dinner at 8").addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertNull(Entries.of(replayed))
    }

    @Test
    fun longTextIsCutWithoutSplittingACharacter() {
        val long = "a".repeat(Entries.MAX_SHARED_CHARS - 1) + "😀" + "tail"
        val shared = Entries.of(send(long)) as Entry.Share
        assertEquals("a".repeat(Entries.MAX_SHARED_CHARS - 1), shared.text)
    }
}
