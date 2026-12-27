// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.conversation

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.core.app.ApplicationProvider
import com.prauga.pvot.designsystem.theme.PvotAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.R
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ThinkingTest {
    @get:Rule val compose = createComposeRule()

    private val label =
        ApplicationProvider.getApplicationContext<Application>().getString(R.string.reply_thinking)

    @Test
    fun onlyASlowAnswerShowsThatVeyaIsWorking() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PvotAppTheme {
                ConversationContent(
                    ConversationUiState(
                        entries = listOf(ConversationEntry.User(1, "summarize this")),
                        busy = true,
                    ),
                    onEvent = {},
                    draft = null,
                    onDraftTaken = {},
                    onBack = {},
                    onShowHistory = null,
                    focusInput = false,
                    onFocusTaken = {},
                    sheet = false,
                )
            }
        }
        compose.mainClock.advanceTimeBy(QUICK_MILLIS)
        compose.onNodeWithContentDescription(label).assertDoesNotExist()
        compose.mainClock.advanceTimeBy(SLOW_MILLIS)
        compose.onNodeWithContentDescription(label).assertIsDisplayed()
    }

    private companion object {
        const val QUICK_MILLIS = 100L
        const val SLOW_MILLIS = 1_000L
    }
}
