// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.content.pm.PackageManager
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.prauga.pvot.designsystem.platform.PvotBaseActivity
import com.prauga.pvot.designsystem.theme.PvotAppTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import org.prauga.assistant.R
import org.prauga.assistant.context.ContextRead
import org.prauga.assistant.conversation.ConversationEvent
import org.prauga.assistant.conversation.ConversationScreen
import org.prauga.assistant.conversation.ConversationViewModel
import org.prauga.assistant.memory.RoomAccessLog
import timber.log.Timber

/**
 * The ask screen as a sheet over the app the user is in, for the assist gesture: Veya answers
 * without taking the user out of what they were doing. Tapping above the sheet closes it.
 */
@AndroidEntryPoint
class AssistSheetActivity : PvotBaseActivity() {
    @Inject lateinit var accessLog: RoomAccessLog

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val screen = if (savedInstanceState == null) Entries.of(intent) as? Entry.OnScreen else null
        val opened =
            screen?.let {
                val title = title(it.screen.app)
                accessLog.record(listOf(ContextRead(it.screen.app, title, ScreenSettings.TYPE, 1)))
                ConversationEvent.Screen(title, it.screen.text)
            }
        setPvotContent { PvotAppTheme { AskSheet(opened, onClose = ::finish) } }
    }

    /** The app's name where Android lets Veya see it, else a plain title. */
    private fun title(app: String): String =
        try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(app, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            Timber.d(e, "App in front not visible to Veya")
            getString(R.string.screen_title)
        }
}

/** [opened] starts the conversation from the screen once; without it, a new question. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskSheet(opened: ConversationEvent.Screen?, onClose: () -> Unit) {
    val conversation: ConversationViewModel = hiltViewModel()
    var focus by rememberSaveable { mutableStateOf(opened == null) }
    var started by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(opened) {
        if (opened != null && !started) {
            started = true
            conversation.onEvent(opened)
        }
    }
    Box(
        Modifier.fillMaxSize()
            .background(SCRIM)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            )
    ) {
        Surface(
            Modifier.align(Alignment.BottomCenter)
                .statusBarsPadding()
                .fillMaxWidth()
                // With the keyboard up the sheet takes the whole screen above it, so the answer
                // keeps its room.
                .fillMaxHeight(if (WindowInsets.isImeVisible) 1f else SHEET_HEIGHT)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            shape = RoundedCornerShape(topStart = CORNER, topEnd = CORNER),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            ConversationScreen(
                conversation,
                draft = null,
                onDraftTaken = {},
                onBack = onClose,
                onShowHistory = null,
                focusInput = focus,
                onFocusTaken = { focus = false },
                sheet = true,
            )
        }
    }
}

/** Enough room for an answer and its choices while the app stays in view above. */
private const val SHEET_HEIGHT = 0.7f
private val CORNER = 28.dp
private val SCRIM = Color.Black.copy(alpha = 0.32f)
