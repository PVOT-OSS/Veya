// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.conversation

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.designsystem.components.PvotDialog
import com.prauga.pvot.designsystem.components.PvotDialogAction
import com.prauga.pvot.designsystem.navigation.PvotTopBar
import com.prauga.pvot.designsystem.navigation.PvotTopBarAction
import com.prauga.pvot.designsystem.navigation.PvotTopBarDefaults
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R
import org.prauga.assistant.core.IntentChoice
import org.prauga.assistant.lockscreen.requestUnlock
import org.prauga.assistant.speech.VoiceFailure

@Composable
fun ConversationScreen(
    viewModel: ConversationViewModel,
    draft: String?,
    onDraftTaken: () -> Unit,
    onBack: () -> Unit,
    onShowHistory: (() -> Unit)?,
    focusInput: Boolean = false,
    onFocusTaken: () -> Unit = {},
    sheet: Boolean = false,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ConversationContent(
        state,
        viewModel::onEvent,
        draft,
        onDraftTaken,
        onBack,
        onShowHistory,
        focusInput,
        onFocusTaken,
        sheet,
    )
}

@Composable
private fun ConversationContent(
    state: ConversationUiState,
    onEvent: (ConversationEvent) -> Unit,
    draft: String?,
    onDraftTaken: () -> Unit,
    onBack: () -> Unit,
    onShowHistory: (() -> Unit)?,
    focusInput: Boolean,
    onFocusTaken: () -> Unit,
    sheet: Boolean,
) {
    var input by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(focusInput) {
        if (focusInput) {
            focus.requestFocus()
            keyboard?.show()
            onFocusTaken()
        }
    }
    LaunchedEffect(draft) {
        if (draft != null) {
            input = draft
            onDraftTaken()
        }
    }
    val send = {
        if (input.isNotBlank() && !state.busy) {
            onEvent(ConversationEvent.Submit(input))
            input = ""
        }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        // A sheet sits below the status bar and needs every line for the answer.
        PvotTopBar(
            title = stringResource(R.string.ask_title),
            onBack = onBack,
            compact = sheet,
            backdrop = null,
            windowInsets = if (sheet) WindowInsets(0) else PvotTopBarDefaults.windowInsets,
            actions = {
                if (onShowHistory != null) {
                    PvotTopBarAction(
                        painterResource(R.drawable.ic_history),
                        stringResource(R.string.action_history),
                        onShowHistory,
                    )
                }
                PvotTopBarAction(
                    painterResource(R.drawable.ic_add),
                    stringResource(R.string.action_new_conversation),
                    { onEvent(ConversationEvent.NewConversation) },
                    enabled = state.conversationId != null,
                )
            },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (state.entries.isEmpty() && state.prompt == null) {
                Welcome(onSuggestion = { onEvent(ConversationEvent.Submit(it)) })
            } else {
                Transcript(state, onEvent)
            }
        }
        state.voice.failure?.let { failure ->
            VoiceFailureLine(failure) { onEvent(ConversationEvent.DismissVoiceFailure) }
        }
        InputBar(
            input,
            { input = it },
            send,
            canSend = input.isNotBlank() && !state.busy,
            voice = state.voice,
            onMic = microphone(state.voice, state.busy, onEvent),
            focus = focus,
        )
    }
}

@Composable
private fun microphone(
    voice: VoiceUiState,
    busy: Boolean,
    onEvent: (ConversationEvent) -> Unit,
): (() -> Unit)? {
    val context = LocalContext.current
    var explaining by rememberSaveable { mutableStateOf(false) }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            onEvent(
                if (granted) ConversationEvent.StartListening
                else ConversationEvent.MicrophoneDenied,
            )
        }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onEvent(ConversationEvent.CancelListening) }
    PvotDialog(
        visible = explaining,
        onDismissRequest = { explaining = false },
        title = stringResource(R.string.microphone_title),
        message = stringResource(R.string.microphone_body),
    ) {
        PvotDialogAction(
            stringResource(R.string.permission_allow),
            {
                explaining = false
                permission.launch(Manifest.permission.RECORD_AUDIO)
            },
        )
        PvotDialogAction(stringResource(R.string.microphone_not_now), { explaining = false })
    }
    if (!voice.available) return null
    return {
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        when {
            voice.listening -> onEvent(ConversationEvent.FinishListening)
            busy -> Unit
            granted -> onEvent(ConversationEvent.StartListening)
            else -> explaining = true
        }
    }
}

@Composable
private fun VoiceFailureLine(failure: VoiceFailure, onDismiss: () -> Unit) {
    val text =
        when (failure) {
            VoiceFailure.NOTHING_HEARD -> R.string.voice_failure_nothing_heard
            VoiceFailure.NO_PERMISSION -> R.string.voice_failure_no_permission
            VoiceFailure.LANGUAGE_MISSING -> R.string.voice_failure_language_missing
            VoiceFailure.BUSY -> R.string.voice_failure_busy
            VoiceFailure.FAILED -> R.string.voice_failure_failed
        }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = PvotSpacing.L),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.dismiss)) }
    }
}

@Composable
private fun Welcome(onSuggestion: (String) -> Unit) {
    val suggestions =
        listOf(
            stringResource(R.string.suggestion_battery),
            stringResource(R.string.suggestion_torch),
            stringResource(R.string.suggestion_wifi),
            stringResource(R.string.suggestion_time),
            stringResource(R.string.suggestion_open_camera),
        )
    Column(
        Modifier.fillMaxSize().padding(PvotSpacing.L),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            stringResource(R.string.welcome_title),
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.size(PvotSpacing.S))
        Text(
            stringResource(R.string.welcome_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(PvotSpacing.L))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
            suggestions.forEach { suggestion ->
                SuggestionChip(onClick = { onSuggestion(suggestion) }, label = { Text(suggestion) })
            }
        }
    }
}

@Composable
private fun Transcript(state: ConversationUiState, onEvent: (ConversationEvent) -> Unit) {
    val listState = rememberLazyListState()
    val lastKey = state.entries.lastOrNull()?.key
    LaunchedEffect(state.entries.size, state.prompt) {
        val count = state.entries.size + if (state.prompt != null) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(PvotSpacing.L),
        verticalArrangement = Arrangement.spacedBy(PvotSpacing.M),
    ) {
        items(state.entries, key = { it.key }) { entry ->
            val latency = if (entry.key == lastKey) state.lastReplyLatencyMillis else null
            EntryRow(entry, latency)
        }
        state.prompt?.let { prompt -> item(key = "prompt") { PromptCard(prompt, onEvent) } }
    }
}

@Composable
private fun EntryRow(entry: ConversationEntry, latencyMillis: Long?) {
    when (entry) {
        is ConversationEntry.User -> Bubble(entry.text, fromUser = true)
        is ConversationEntry.Reply -> AssistantBubble(entry.text, latencyMillis)
        is ConversationEntry.Failure -> AssistantBubble(entry.text, null, error = true)
        is ConversationEntry.Unanswered ->
            AssistantBubble(stringResource(R.string.unanswered), null)
    }
}

@Composable
private fun AssistantBubble(text: String, latencyMillis: Long?, error: Boolean = false) {
    Column {
        Bubble(text, fromUser = false, error = error)
        Text(
            if (latencyMillis != null)
                stringResource(R.string.reply_on_device_latency, latencyMillis)
            else stringResource(R.string.reply_on_device),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = PvotSpacing.S, top = PvotSpacing.XS),
        )
    }
}

@Composable
private fun Bubble(text: String, fromUser: Boolean, error: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth(),
        contentAlignment = if (fromUser) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Surface(
            shape =
                RoundedCornerShape(
                    topStart = BUBBLE_RADIUS,
                    topEnd = BUBBLE_RADIUS,
                    bottomStart = if (fromUser) BUBBLE_RADIUS else BUBBLE_TAIL,
                    bottomEnd = if (fromUser) BUBBLE_TAIL else BUBBLE_RADIUS,
                ),
            color =
                when {
                    fromUser -> colors.primary
                    error -> colors.errorContainer
                    else -> colors.surfaceContainerHigh
                },
            contentColor =
                when {
                    fromUser -> colors.onPrimary
                    error -> colors.onErrorContainer
                    else -> colors.onSurface
                },
            modifier = Modifier.widthIn(max = BUBBLE_MAX_WIDTH),
        ) {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = PvotSpacing.L, vertical = PvotSpacing.M),
            )
        }
    }
}

@Composable
private fun PromptCard(prompt: ConversationPrompt, onEvent: (ConversationEvent) -> Unit) {
    Surface(
        shape = RoundedCornerShape(BUBBLE_RADIUS),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.S),
        ) {
            when (prompt) {
                is ConversationPrompt.Clarify -> {
                    Text(
                        prompt.question
                            ?: stringResource(
                                if (prompt.choices.isEmpty()) R.string.teach_title
                                else R.string.clarify_title,
                            ),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Choices(prompt.choices, onEvent, more = prompt.more)
                }
                is ConversationPrompt.Offer -> {
                    Text(
                        stringResource(R.string.share_question),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Choices(prompt.choices, onEvent)
                }
                is ConversationPrompt.MissingDetail ->
                    Text(
                        prompt.question
                            ?: stringResource(R.string.missing_detail, prompt.choice.displayName),
                    )
                is ConversationPrompt.Permission ->
                    PermissionPrompt(prompt.choice, prompt.permissions, onEvent)
                ConversationPrompt.PermissionDenied ->
                    Text(stringResource(R.string.permission_denied))
                is ConversationPrompt.Unlock -> UnlockPrompt(prompt.choice, onEvent)
            }
            if (prompt !is ConversationPrompt.Permission && prompt !is ConversationPrompt.Unlock) {
                TextButton(onClick = { onEvent(ConversationEvent.DismissPrompt) }) {
                    Text(stringResource(R.string.dismiss))
                }
            }
        }
    }
}

@Composable
private fun Choices(
    choices: List<IntentChoice>,
    onEvent: (ConversationEvent) -> Unit,
    more: Boolean = false,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
        choices.forEach { choice ->
            SuggestionChip(
                onClick = { onEvent(ConversationEvent.Choose(choice)) },
                label = { Text(choice.displayName) },
            )
        }
        if (more) {
            SuggestionChip(
                onClick = { onEvent(ConversationEvent.ShowEverything) },
                label = { Text(stringResource(R.string.clarify_more)) },
            )
        }
    }
}

@Composable
private fun UnlockPrompt(choice: IntentChoice, onEvent: (ConversationEvent) -> Unit) {
    val activity = LocalActivity.current
    val unlock = {
        activity?.requestUnlock(onUnlocked = { onEvent(ConversationEvent.Unlocked(choice)) })
        Unit
    }
    LaunchedEffect(choice) { unlock() }
    Text(
        stringResource(R.string.unlock_title, choice.displayName),
        style = MaterialTheme.typography.titleMedium,
    )
    Text(stringResource(R.string.unlock_body), style = MaterialTheme.typography.bodyMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
        TextButton(onClick = unlock) { Text(stringResource(R.string.unlock_action)) }
        TextButton(onClick = { onEvent(ConversationEvent.DismissPrompt) }) {
            Text(stringResource(R.string.dismiss))
        }
    }
}

@Composable
private fun PermissionPrompt(
    choice: IntentChoice,
    permissions: Set<String>,
    onEvent: (ConversationEvent) -> Unit,
) {
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            results ->
            onEvent(ConversationEvent.PermissionResult(choice, results.values.all { it }))
        }
    Text(
        stringResource(R.string.permission_title, choice.displayName),
        style = MaterialTheme.typography.titleMedium,
    )
    Text(stringResource(R.string.permission_body), style = MaterialTheme.typography.bodyMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
        TextButton(onClick = { launcher.launch(permissions.toTypedArray()) }) {
            Text(stringResource(R.string.permission_allow))
        }
        TextButton(onClick = { onEvent(ConversationEvent.DismissPrompt) }) {
            Text(stringResource(R.string.dismiss))
        }
    }
}

@Composable
private fun InputBar(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    canSend: Boolean,
    voice: VoiceUiState,
    onMic: (() -> Unit)?,
    focus: FocusRequester,
) {
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(PvotSpacing.M),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PvotSpacing.S),
    ) {
        OutlinedTextField(
            value = if (voice.listening) voice.heard else value,
            onValueChange = onValueChange,
            readOnly = voice.listening,
            modifier =
                Modifier.weight(1f).focusRequester(focus).onPreviewKeyEvent { event ->
                    val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
                    if (enter && !event.isShiftPressed) {
                        if (event.type == KeyEventType.KeyUp) onSend()
                        true
                    } else {
                        false
                    }
                },
            placeholder = {
                Text(
                    stringResource(
                        if (voice.listening) R.string.voice_listening else R.string.input_hint,
                    ),
                )
            },
            maxLines = 4,
            shape = RoundedCornerShape(INPUT_RADIUS),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { onSend() }),
        )
        if (onMic != null) {
            FilledTonalIconButton(onClick = onMic, modifier = Modifier.size(SEND_SIZE)) {
                Icon(
                    painterResource(if (voice.listening) R.drawable.ic_stop else R.drawable.ic_mic),
                    contentDescription =
                        stringResource(
                            if (voice.listening) R.string.action_stop_listening
                            else R.string.action_speak,
                        ),
                )
            }
        }
        FilledIconButton(onClick = onSend, enabled = canSend, modifier = Modifier.size(SEND_SIZE)) {
            Icon(
                painterResource(R.drawable.ic_send),
                contentDescription = stringResource(R.string.action_send),
            )
        }
    }
}

private val BUBBLE_RADIUS = 20.dp
private val BUBBLE_TAIL = 6.dp
private val BUBBLE_MAX_WIDTH = 520.dp
private val INPUT_RADIUS = 28.dp
private val SEND_SIZE = 56.dp
