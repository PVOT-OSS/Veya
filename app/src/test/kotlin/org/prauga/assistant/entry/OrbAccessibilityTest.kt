// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.app.Application
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.prauga.pvot.designsystem.theme.PvotAppTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.R
import org.prauga.assistant.conversation.ConversationUiState
import org.prauga.assistant.conversation.VoiceUiState
import org.prauga.assistant.home.Presence
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The orb is how most people start talking to Veya, so TalkBack must find, name and press it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp")
class OrbAccessibilityTest {
    @get:Rule val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun theHomeOrbIsANamedButton() {
        compose.setContent { PvotAppTheme { Presence(onTap = {}) } }
        compose
            .onNodeWithContentDescription(context.getString(R.string.action_speak))
            .assertHasClickAction()
            .assert(isButton)
            .assertTouchIsAtLeast(MIN_TOUCH)
    }

    @Test
    fun withoutVoiceTheHomeOrbSaysItAsks() {
        compose.setContent { PvotAppTheme { Presence(onTap = {}, voice = false) } }
        compose
            .onNodeWithContentDescription(context.getString(R.string.ask_title))
            .assertHasClickAction()
        compose
            .onNodeWithContentDescription(context.getString(R.string.action_speak))
            .assertDoesNotExist()
    }

    @Test
    fun theVoiceOrbSaysWhatItDoesAndWhatWasHeardIsAnnounced() {
        val listening =
            ConversationUiState(
                voice = VoiceUiState(available = true, listening = true, heard = "hello"),
            )
        compose.setContent {
            PvotAppTheme { VoiceOverlay(listening, onOrb = {}, onType = {}, onClose = {}) }
        }
        compose
            .onNodeWithContentDescription(context.getString(R.string.action_stop_listening))
            .assertHasClickAction()
            .assert(isButton)
            .assertTouchIsAtLeast(MIN_TOUCH)
        compose
            .onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
                    .and(hasAnyDescendant(hasText("hello"))),
                useUnmergedTree = true,
            )
            .assertExists()
    }

    private fun SemanticsNodeInteraction.assertTouchIsAtLeast(size: Dp) {
        val bounds = fetchSemanticsNode().touchBoundsInRoot
        val needed = with(fetchSemanticsNode().layoutInfo.density) { size.toPx() }
        assertTrue("$bounds is smaller than $size", bounds.width >= needed)
        assertTrue("$bounds is smaller than $size", bounds.height >= needed)
    }

    private companion object {
        val MIN_TOUCH = 48.dp
        val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
    }
}
