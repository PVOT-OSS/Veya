// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.text.InputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTextTest {
    private data class Node(
        override val text: CharSequence? = null,
        override val visible: Boolean = true,
        override val secret: Boolean = false,
        override val children: List<ScreenNode> = emptyList(),
    ) : ScreenNode

    @Test
    fun readsVisibleTextInOrderOnceEach() {
        val screen =
            Node(
                children =
                    listOf(
                        Node("Dinner with Sam"),
                        Node("  Friday 8pm  "),
                        Node("hidden", visible = false, children = listOf(Node("also hidden"))),
                        Node("Dinner with Sam"),
                        Node(""),
                    ),
            )
        assertEquals("Dinner with Sam\nFriday 8pm", ScreenText.read(listOf(screen)))
    }

    @Test
    fun neverReadsAPasswordField() {
        val screen =
            Node(children = listOf(Node("user@example.org"), Node("hunter2", secret = true)))
        assertEquals("user@example.org", ScreenText.read(listOf(screen)))
    }

    @Test
    fun cutsAHugeScreenLikeSharedText() {
        val line = "x".repeat(1_000)
        val screen = Node(children = (0 until 50).map { Node("$it $line") })
        assertTrue(ScreenText.read(listOf(screen)).length <= Entries.MAX_SHARED_CHARS)
    }

    @Test
    fun knowsEveryKindOfPasswordField() {
        val text = InputType.TYPE_CLASS_TEXT
        assertTrue(ScreenText.isPassword(text or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertTrue(ScreenText.isPassword(text or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
        assertTrue(ScreenText.isPassword(text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertTrue(
            ScreenText.isPassword(
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
            ),
        )
        assertFalse(ScreenText.isPassword(text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
        assertFalse(ScreenText.isPassword(InputType.TYPE_CLASS_NUMBER))
    }
}
