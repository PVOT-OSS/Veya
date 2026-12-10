// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.conversation

import android.app.Application
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.prauga.pvot.designsystem.theme.PvotAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.R
import org.prauga.assistant.core.IntentChoice
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp")
class LargeTextTest {
    @get:Rule val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    private val long = "Remind me to call the dentist about moving Thursday's appointment"

    @Before fun largestText() = RuntimeEnvironment.setFontScale(FONT_SCALE)

    private fun show(state: ConversationUiState, draft: String? = null) = compose.setContent {
        PvotAppTheme {
            ConversationContent(
                state,
                onEvent = {},
                draft = draft,
                onDraftTaken = {},
                onBack = {},
                onShowHistory = {},
                focusInput = false,
                onFocusTaken = {},
                sheet = false,
            )
        }
    }

    @Test
    fun theAskScreenKeepsItsButtonsWithTwiceTheTextSize() {
        assertEquals(FONT_SCALE, context.resources.configuration.fontScale)
        show(
            ConversationUiState(
                entries =
                    listOf(
                        ConversationEntry.User(1, long),
                        ConversationEntry.Reply(2, long),
                        ConversationEntry.Unanswered(3, R.string.unanswered_conversation),
                    ),
                voice = VoiceUiState(available = true),
            ),
        )
        compose
            .onNodeWithContentDescription(context.getString(R.string.action_speak))
            .assertIsDisplayed()
            .assertTouchIsAtLeast(MIN_TOUCH)
        compose
            .onNodeWithText(context.getString(R.string.unanswered_conversation))
            .assertIsDisplayed()
    }

    @Test
    fun withTextToSendTheButtonSendsAtFullSize() {
        show(ConversationUiState(voice = VoiceUiState(available = true)), draft = long)
        compose
            .onNodeWithContentDescription(context.getString(R.string.action_send))
            .assertIsDisplayed()
            .assertTouchIsAtLeast(MIN_TOUCH)
    }

    @Test
    fun aQuestionIsAHeadingAndItsChoicesStayTappable() {
        show(
            ConversationUiState(
                prompt =
                    ConversationPrompt.Clarify(
                        listOf(IntentChoice("alarm", "Set an alarm for seven", emptyMap())),
                        question = null,
                        more = true,
                    ),
            ),
        )
        compose
            .onNode(isHeading() and hasText(context.getString(R.string.clarify_title)))
            .assertExists()
        compose
            .onNodeWithText("Set an alarm for seven")
            .assertIsDisplayed()
            .assertTouchIsAtLeast(MIN_TOUCH)
    }

    private fun SemanticsNodeInteraction.assertTouchIsAtLeast(size: Dp) {
        val bounds = fetchSemanticsNode().touchBoundsInRoot
        val needed = with(fetchSemanticsNode().layoutInfo.density) { size.toPx() }
        assertTrue("$bounds is smaller than $size", bounds.width >= needed)
        assertTrue("$bounds is smaller than $size", bounds.height >= needed)
    }

    private companion object {
        const val FONT_SCALE = 2f
        val MIN_TOUCH = 48.dp
    }
}
