// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.shortcuts

import android.app.Application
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
class AppShortcutHandlerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val lexicon = Lexicon.english()
    private val launched = mutableListOf<List<Intent>>()

    private fun app(pkg: String, label: String, vararg shortcuts: Pair<String, String>) =
        AppDeclared(
            pkg,
            label,
            1,
            DeclaredActions(
                shortcuts.map { (id, text) ->
                    DeclaredShortcut(
                        id,
                        text,
                        listOf(DeclaredIntent("android.intent.action.VIEW", pkg, "$pkg.Go", null)),
                    )
                },
                emptyList(),
            ),
        )

    private val handler =
        AppShortcutHandler(
            context,
            lexicon,
            source = {
                listOf(
                    app("org.cam", "Camera", "selfie" to "Selfie", "video" to "Video"),
                    app("org.contacts", "Contacts", "add" to "New contact"),
                    app("org.dialer", "Phone", "add" to "New contact"),
                )
            },
            launch = {
                launched += it
                true
            },
            background = { it.run() },
        )

    private fun match(text: String) = handler.match(Utterance(text, Utterance.Fillers.of(lexicon)))

    @Test
    fun findsAShortcutByItsNameWithOrWithoutTheApp() {
        assertEquals(0.7f, match("selfie")?.confidence)
        assertEquals(
            "selfie",
            match("selfie in camera")?.entities?.get(AppShortcutHandler.SHORTCUT_ENTITY),
        )
        assertEquals(0.9f, match("camera selfie")?.confidence)
        assertNull(match("selfie in phone"))
        assertNull(match("take a selfie of the sea"))
        assertEquals(0f, handler.closeness(Utterance("selfie in")))
    }

    @Test
    fun asksWhichAppWhenTwoShareAShortcut() {
        assertNull(match("new contact"))
        assertEquals(
            "org.dialer",
            match("new contact in phone")?.entities?.get(AppShortcutHandler.APP_ENTITY),
        )
    }

    @Test
    fun startsTheShortcutsIntentsAndSaysWhere() = runBlocking {
        val found = requireNotNull(match("selfie"))
        val outcome = handler.execute(found) as IntentOutcome.Reply
        assertEquals("Selfie in Camera.", outcome.text)
        assertEquals("org.cam.Go", launched.single().single().component?.className)
        assertEquals("Selfie (Camera)", handler.label(found))
        assertEquals(4, handler.teachable().size)
    }

    @Test
    fun theFirstRequestAlreadyFindsShortcuts() {
        val queued = mutableListOf<Runnable>()
        val late =
            AppShortcutHandler(
                context,
                lexicon,
                source = { listOf(app("org.cam", "Camera", "selfie" to "Selfie")) },
                background = { queued += it },
            )
        queued.forEach { it.run() }
        assertEquals(0.7f, late.match(Utterance("selfie"))?.confidence)
    }
}
