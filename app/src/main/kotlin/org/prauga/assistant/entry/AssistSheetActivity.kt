// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.designsystem.platform.PvotBaseActivity
import com.prauga.pvot.designsystem.theme.PvotAppTheme
import com.prauga.pvot.designsystem.theme.PvotSpacing
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import org.prauga.assistant.R
import org.prauga.assistant.context.ContextRead
import org.prauga.assistant.conversation.ConversationEntry
import org.prauga.assistant.conversation.ConversationEvent
import org.prauga.assistant.conversation.ConversationPrompt
import org.prauga.assistant.conversation.ConversationScreen
import org.prauga.assistant.conversation.ConversationUiState
import org.prauga.assistant.conversation.ConversationViewModel
import org.prauga.assistant.conversation.rememberThinking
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
        val opened = screen?.let {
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
@Composable
private fun AskSheet(opened: ConversationEvent.Screen?, onClose: () -> Unit) {
    val conversation: ConversationViewModel = hiltViewModel()
    val state by conversation.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val micAllowed = remember {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }
    var typed by rememberSaveable { mutableStateOf(false) }
    val voice = micAllowed && state.voice.available
    // A question with choices needs the sheet; offers for the screen wait behind the keyboard.
    val asks =
        state.prompt != null &&
            state.prompt !is ConversationPrompt.Offer &&
            state.prompt !is ConversationPrompt.Next
    val typing = typed || !voice || asks
    var focus by rememberSaveable { mutableStateOf(false) }
    var started by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (started) return@LaunchedEffect
        started = true
        if (opened != null) conversation.onEvent(opened)
        if (voice) conversation.onEvent(ConversationEvent.StartListening)
    }
    if (!typing) {
        VoiceOverlay(
            state,
            onOrb = {
                conversation.onEvent(
                    if (state.voice.listening) ConversationEvent.FinishListening
                    else ConversationEvent.StartListening,
                )
            },
            onType = {
                conversation.onEvent(ConversationEvent.CancelListening)
                typed = true
                focus = true
            },
            onClose = onClose,
        )
        return
    }
    TypingSheet(state.voice.level, state.voice.listening, onClose) {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TypingSheet(
    level: Float,
    listening: Boolean,
    onClose: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier.fillMaxSize()
            .background(SCRIM)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = stringResource(R.string.action_close),
                onClick = onClose,
            ),
    ) {
        Surface(
            Modifier.align(Alignment.BottomCenter)
                .statusBarsPadding()
                .fillMaxWidth()
                // With the keyboard up the sheet takes the whole screen above it, so the answer
                // keeps its room.
                .fillMaxHeight(if (WindowInsets.isImeVisible) 1f else SHEET_HEIGHT)
                // Keeps taps on the sheet from reaching the scrim, without being a button to
                // TalkBack.
                .pointerInput(Unit) { detectTapGestures {} },
            shape = RoundedCornerShape(topStart = CORNER, topEnd = CORNER),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            Column {
                VeyaOrb(
                    level,
                    active = listening,
                    modifier =
                        Modifier.align(Alignment.CenterHorizontally)
                            .padding(top = PvotSpacing.S)
                            .size(SHEET_ORB_SIZE),
                )
                content()
            }
        }
    }
}

@Composable
internal fun VoiceOverlay(
    state: ConversationUiState,
    onOrb: () -> Unit,
    onType: () -> Unit,
    onClose: () -> Unit,
) {
    val voice = state.voice
    val said = spoken(state)
    Box(
        Modifier.fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = stringResource(R.string.action_close),
                onClick = onClose,
            ),
    ) {
        VoiceGlow(voice.level, Modifier.align(Alignment.BottomCenter))
        Column(
            Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(PvotSpacing.L),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.L),
        ) {
            if (said.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(PILL),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    // TalkBack reads what was heard and Veya's answer as they change.
                    modifier =
                        Modifier.widthIn(max = PILL_WIDTH).semantics {
                            liveRegion = LiveRegionMode.Polite
                        },
                ) {
                    Text(
                        said,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        modifier =
                            Modifier.padding(horizontal = PvotSpacing.L, vertical = PvotSpacing.M),
                    )
                }
            }
            OrbRow(voice.level, voice.listening, onOrb, onType)
        }
    }
}

/** What the overlay shows: the words heard so far while listening, else Veya's answer. */
@Composable
private fun spoken(state: ConversationUiState): String {
    val voice = state.voice
    if (voice.listening) return voice.heard.ifEmpty { stringResource(R.string.voice_listening) }
    if (rememberThinking(state.busy)) return stringResource(R.string.reply_thinking)
    return when (val last = state.entries.lastOrNull()) {
        is ConversationEntry.Reply -> last.text
        is ConversationEntry.Failure -> last.text
        is ConversationEntry.Unanswered -> stringResource(last.text)
        else -> ""
    }
}

@Composable
private fun OrbRow(level: Float, listening: Boolean, onOrb: () -> Unit, onType: () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        IconButton(onClick = onType, modifier = Modifier.align(Alignment.CenterStart)) {
            Icon(
                painterResource(R.drawable.ic_keyboard),
                stringResource(R.string.action_type_instead),
            )
        }
        val orb =
            stringResource(
                if (listening) R.string.action_stop_listening else R.string.action_speak,
            )
        VeyaOrb(
            level,
            active = listening,
            modifier =
                Modifier.align(Alignment.Center)
                    .size(ORB_SIZE)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = onOrb,
                    )
                    .semantics { contentDescription = orb },
            overApp = true,
        )
    }
}

/** Enough room for an answer and its choices while the app stays in view above. */
private const val SHEET_HEIGHT = 0.7f
private val CORNER = 28.dp
private val ORB_SIZE = 96.dp
private val SHEET_ORB_SIZE = 40.dp
private val PILL = 28.dp
private val PILL_WIDTH = 320.dp
private val SCRIM = Color.Black.copy(alpha = 0.32f)
