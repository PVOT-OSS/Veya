// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.app.Application
import android.app.KeyguardManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.MainActivity
import org.prauga.assistant.core.IntentChoice
import org.prauga.assistant.lockscreen.LockScreenActivity
import org.prauga.assistant.suggest.AndroidSuggestionNotifier
import org.prauga.assistant.suggest.SuggestionInbox
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class EntriesTest {
    private fun send(text: CharSequence?, type: String = "text/plain") =
        Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_TEXT, text)

    @Test
    fun aSuggestionRunsOnlyWithTheTokenVeyaGaveItsNotification() {
        val inbox = SuggestionInbox()
        val choice = IntentChoice("torch.on", "Torch", emptyMap())
        val token = inbox.put(choice)
        fun tapped(token: String) =
            Intent(AndroidSuggestionNotifier.ACTION_SUGGESTION)
                .putExtra(AndroidSuggestionNotifier.EXTRA_TOKEN, token)
        assertNull(Entries.of(tapped("guessed"), inbox::take))
        assertEquals(Entry.Suggested(choice), Entries.of(tapped(token), inbox::take))
        assertNull(Entries.of(tapped(token), inbox::take))
    }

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
    fun theAssistGestureOpensASheetOverTheAppOrTheLockScreenAskWhenLocked() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        assertEquals(
            AssistSheetActivity::class.java.name,
            Entries.assist(context).component?.className,
        )
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        assertEquals(
            LockScreenActivity::class.java.name,
            Entries.assist(context).component?.className,
        )
    }

    @Test
    fun theSheetGetsWhatTheAppInFrontShowed() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val screen = AppScreen("org.example.mail", "Dinner on Friday at 8")
        assertEquals(Entry.OnScreen(screen), Entries.of(Entries.assist(context, screen)))
        assertEquals(Entry.Ask, Entries.of(Entries.assist(context)))
    }

    @Test
    fun veyasOwnWaysInOpenANewQuestionInVeya() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val intent = Entries.ask(context)
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals(Entry.Ask, Entries.of(intent))
    }

    @Test
    fun shortcutsRunTheirRequestAndNothingElse() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        ShortcutRequest.entries.forEach {
            assertEquals(Entry.Run(it), Entries.of(Entries.run(context, it)))
        }
        val unknown = Intent(Entries.ACTION_RUN).putExtra(Entries.EXTRA_REQUEST, "call mom")
        assertNull(Entries.of(unknown))
        assertNull(Entries.of(Intent(Entries.ACTION_RUN)))
    }

    @Test
    fun shortcutKeysAreUnique() {
        val keys = ShortcutRequest.entries.map { it.key }
        assertEquals(keys.toSet().size, keys.size)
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
