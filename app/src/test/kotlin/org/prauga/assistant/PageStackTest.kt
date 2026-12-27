// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.prauga.pvot.designsystem.theme.PvotAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PageStackTest {
    @get:Rule val compose = createComposeRule()

    private var stack by mutableStateOf(listOf(Screen.HOME))

    private fun show() = compose.setContent {
        PvotAppTheme {
            PageStack(stack, onBack = { stack = stack.dropLast(1) }) { page ->
                var taps by rememberSaveable { mutableIntStateOf(0) }
                TextButton(onClick = { taps++ }) { Text("${page.screen} $taps") }
            }
        }
    }

    @Test
    fun aPageIsAsItWasLeftWhenComingBackToIt() {
        show()
        compose.onNodeWithText("HOME 0").performClick()
        stack = listOf(Screen.HOME, Screen.APPS)
        compose.onNodeWithText("APPS 0").assertIsDisplayed()
        compose.onNodeWithText("HOME 1").assertDoesNotExist()
        stack = listOf(Screen.HOME)
        compose.onNodeWithText("HOME 1").assertIsDisplayed()
    }

    @Test
    fun aPageOpenedAgainStartsAfresh() {
        show()
        stack = listOf(Screen.HOME, Screen.APPS)
        compose.onNodeWithText("APPS 0").performClick()
        compose.onNodeWithText("APPS 1").assertIsDisplayed()
        stack = listOf(Screen.HOME)
        compose.waitForIdle()
        stack = listOf(Screen.HOME, Screen.APPS)
        compose.onNodeWithText("APPS 0").assertIsDisplayed()
    }
}
