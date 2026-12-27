// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.conversation

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.designsystem.components.PvotDialog
import com.prauga.pvot.designsystem.components.PvotDialogAction
import com.prauga.pvot.designsystem.motion.PvotDurations
import com.prauga.pvot.designsystem.navigation.PvotTopBar
import com.prauga.pvot.designsystem.navigation.PvotTopBarAction
import com.prauga.pvot.designsystem.navigation.PvotTopBarColors
import com.prauga.pvot.designsystem.navigation.PvotTopBarDefaults
import com.prauga.pvot.designsystem.navigation.rememberPvotTopBarCompact
import com.prauga.pvot.designsystem.theme.PvotSpacing
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay
import org.prauga.assistant.R
import org.prauga.assistant.core.IntentChoice
import org.prauga.assistant.entry.ORB_COLORS
import org.prauga.assistant.entry.VeyaOrb
import org.prauga.assistant.lockscreen.requestUnlock
import org.prauga.assistant.speech.VoiceFailure
import org.prauga.assistant.suggest.SuggestedChips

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
internal fun ConversationContent(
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
    val listState = rememberLazyListState()
    Column(Modifier.fillMaxSize().imePadding()) {
        // A sheet sits below the status bar and needs every line for the answer.
        PvotTopBar(
            title = stringResource(R.string.ask_title),
            onBack = onBack,
            compact = true,
            backdrop = null,
            colors = barColors(rememberPvotTopBarCompact(listState)),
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
                Welcome(
                    state.suggested,
                    onRun = { onEvent(ConversationEvent.Run(it)) },
                    onExample = { onEvent(ConversationEvent.Submit(it)) },
                )
            } else {
                Transcript(
                    state.entries,
                    state.prompt,
                    rememberThinking(state.busy),
                    state.lastReplyLatencyMillis,
                    listState,
                    onEvent,
                )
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
private fun Welcome(
    suggested: List<IntentChoice>,
    onRun: (IntentChoice) -> Unit,
    onExample: (String) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(PvotSpacing.L),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        VeyaOrb(level = 0f, active = false, modifier = Modifier.size(WELCOME_ORB))
        Spacer(Modifier.size(PvotSpacing.L))
        Text(
            stringResource(R.string.welcome_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.size(PvotSpacing.L))
        SuggestedChips(
            suggested,
            onRun,
            onExample,
            horizontalArrangement =
                Arrangement.spacedBy(PvotSpacing.S, Alignment.CenterHorizontally),
        )
    }
}

@Composable
private fun Transcript(
    entries: List<ConversationEntry>,
    prompt: ConversationPrompt?,
    thinking: Boolean,
    latencyMillis: Long?,
    listState: LazyListState,
    onEvent: (ConversationEvent) -> Unit,
) {
    FollowLatest(listState, entries.size + listOf(thinking, prompt != null).count { it })
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = PvotSpacing.M, vertical = PvotSpacing.L),
    ) {
        itemsIndexed(
            entries,
            key = { _, entry -> entry.key },
            contentType = { _, entry -> entry is ConversationEntry.User },
        ) { index, entry ->
            val user = entry is ConversationEntry.User
            val afterSameSide = index > 0 && (entries[index - 1] is ConversationEntry.User) == user
            val beforeSameSide =
                if (index == entries.lastIndex) !user && (thinking || prompt != null)
                else (entries[index + 1] is ConversationEntry.User) == user
            val latest = index == entries.lastIndex
            Bubble(
                entry,
                Grouping(afterSameSide, beforeSameSide),
                if (latest) latencyMillis else null,
                latest,
            )
        }
        if (thinking) {
            item(key = "thinking", contentType = "thinking") {
                Thinking(entries.lastOrNull()?.let { it !is ConversationEntry.User } == true)
            }
        }
        if (prompt != null) {
            item(key = "prompt", contentType = "prompt") {
                val afterVeya = entries.lastOrNull()?.let { it !is ConversationEntry.User } == true
                VeyaRow(afterVeya) {
                    PromptCard(
                        prompt,
                        onEvent,
                        bubbleShape(user = false, Grouping(afterVeya, beforeSameSide = false)),
                        Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
    }
}

/**
 * Keeps the end of the conversation in view: opened there, moved there as it grows to [count]
 * items, and held there while the keyboard takes room.
 */
@Composable
private fun FollowLatest(listState: LazyListState, count: Int) {
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(count) {
        if (count == 0) return@LaunchedEffect
        if (opened) listState.animateScrollToItem(count - 1) else listState.scrollToItem(count - 1)
        opened = true
    }
    LaunchedEffect(listState) {
        var before = 0
        snapshotFlow { listState.layoutInfo.viewportSize.height }
            .collect { height ->
                if (height < before) listState.scrollBy((before - height).toFloat())
                before = height
            }
    }
}

@Composable
private fun VeyaRow(afterVeya: Boolean, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth(BUBBLE_WIDTH)
            .padding(top = if (afterVeya) PvotSpacing.XS else PvotSpacing.L),
        verticalAlignment = Alignment.Bottom,
    ) {
        VeyaMark(Modifier.padding(bottom = MARK_BOTTOM).size(MARK_SIZE))
        Spacer(Modifier.size(PvotSpacing.S))
        content()
    }
}

/** Whether Veya has been [busy] long enough to say so; most answers come before that. */
@Composable
internal fun rememberThinking(busy: Boolean): Boolean {
    val thinking by
        produceState(false, busy) {
            value = false
            if (busy) {
                delay(THINKING_AFTER_MILLIS)
                value = true
            }
        }
    return busy && thinking
}

@Composable
private fun Thinking(afterVeya: Boolean) {
    val label = stringResource(R.string.reply_thinking)
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val turn =
        rememberInfiniteTransition(label = "thinking")
            .animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(THINKING_MILLIS, easing = LinearEasing)),
                label = "turn",
            )
    VeyaRow(afterVeya) {
        Surface(
            shape = bubbleShape(user = false, Grouping(afterVeya, beforeSameSide = false)),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier =
                Modifier.semantics {
                    contentDescription = label
                    liveRegion = LiveRegionMode.Polite
                },
        ) {
            Spacer(
                Modifier.padding(horizontal = PvotSpacing.M, vertical = PvotSpacing.L)
                    .size(DOTS_WIDTH, DOT_SIZE)
                    .drawBehind {
                        val radius = size.height / 2f
                        repeat(DOTS) { i ->
                            val phase = (turn.value - i * DOT_LAG) * 2f * PI.toFloat()
                            drawCircle(
                                color,
                                radius,
                                Offset(
                                    radius + i * (size.width - size.height) / (DOTS - 1),
                                    radius,
                                ),
                                alpha = DOT_ALPHA + (1f - DOT_ALPHA) * (1f + sin(phase)) / 2f,
                            )
                        }
                    },
            )
        }
    }
}

/** The bar belongs to the page until the conversation scrolls under it. */
@Composable
private fun barColors(scrolled: Boolean): PvotTopBarColors {
    val colors = MaterialTheme.colorScheme
    val container by
        animateColorAsState(
            if (scrolled) colors.surfaceContainer else colors.background,
            tween(PvotDurations.Short),
            label = "askBar",
        )
    return PvotTopBarDefaults.colors(colors, compactContainerColor = container)
}

/** Where a bubble sits among the bubbles of the same side next to it. */
private data class Grouping(val afterSameSide: Boolean, val beforeSameSide: Boolean)

/**
 * One message: the user's on the right in the accent colour, Veya's on the left, its mark beside
 * the last of a run. Under the [latest] answer, where and how fast it was made; only that one is a
 * live region, so TalkBack reads a new answer once and not older ones again.
 */
@Composable
private fun Bubble(
    entry: ConversationEntry,
    grouping: Grouping,
    latencyMillis: Long?,
    latest: Boolean,
) {
    val user = entry is ConversationEntry.User
    val (container, content) = bubbleColors(entry)
    val last = !grouping.beforeSameSide
    Column(
        Modifier.fillMaxWidth()
            .padding(top = if (grouping.afterSameSide) PvotSpacing.XS else PvotSpacing.L),
        horizontalAlignment = if (user) Alignment.End else Alignment.Start,
    ) {
        Row(
            Modifier.fillMaxWidth(BUBBLE_WIDTH),
            horizontalArrangement = if (user) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Bottom,
        ) {
            if (!user) {
                if (last) VeyaMark(Modifier.padding(bottom = MARK_BOTTOM).size(MARK_SIZE))
                else Spacer(Modifier.size(MARK_SIZE))
                Spacer(Modifier.size(PvotSpacing.S))
            }
            Surface(
                shape = bubbleShape(user, grouping),
                color = container,
                contentColor = content,
                modifier = Modifier.weight(1f, fill = false),
            ) {
                Text(
                    entryText(entry),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier =
                        Modifier.padding(horizontal = PvotSpacing.M, vertical = PvotSpacing.S)
                            .then(
                                if (latest && !user)
                                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                                else Modifier,
                            ),
                )
            }
        }
        if (!user && latest) MadeOnDevice(latencyMillis)
    }
}

@Composable
private fun entryText(entry: ConversationEntry): String =
    when (entry) {
        is ConversationEntry.User -> entry.text
        is ConversationEntry.Reply -> entry.text
        is ConversationEntry.Failure -> entry.text
        is ConversationEntry.Unanswered -> stringResource(entry.text)
    }

/** A bubble's container and content colours. */
@Composable
private fun bubbleColors(entry: ConversationEntry): Pair<Color, Color> {
    val colors = MaterialTheme.colorScheme
    return when (entry) {
        is ConversationEntry.User -> colors.primary to colors.onPrimary
        is ConversationEntry.Failure -> colors.errorContainer to colors.onErrorContainer
        is ConversationEntry.Reply,
        is ConversationEntry.Unanswered -> colors.surfaceContainerHigh to colors.onSurface
    }
}

/** Under Veya's latest answer: made on the phone, and how fast when known. */
@Composable
private fun MadeOnDevice(latencyMillis: Long?) {
    Text(
        if (latencyMillis != null) stringResource(R.string.reply_on_device_latency, latencyMillis)
        else stringResource(R.string.reply_on_device),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
            Modifier.padding(
                start = MARK_SIZE + PvotSpacing.S + PvotSpacing.M,
                top = PvotSpacing.XS,
            ),
    )
}

/**
 * Round on every corner but where a bubble meets the next of its side, and where the last of a run
 * points at its sender, as a tail would.
 */
private fun bubbleShape(user: Boolean, grouping: Grouping): RoundedCornerShape {
    val top = if (grouping.afterSameSide) JOINED_RADIUS else BUBBLE_RADIUS
    val bottom = if (grouping.beforeSameSide) JOINED_RADIUS else TAIL_RADIUS
    return if (user) {
        RoundedCornerShape(BUBBLE_RADIUS, top, bottom, BUBBLE_RADIUS)
    } else {
        RoundedCornerShape(top, BUBBLE_RADIUS, BUBBLE_RADIUS, bottom)
    }
}

/** A still dot in the orb's colours that marks what Veya said. */
@Composable
private fun VeyaMark(modifier: Modifier = Modifier) {
    Box(modifier.background(MARK_BRUSH, CircleShape))
}

@Composable
private fun PromptCard(
    prompt: ConversationPrompt,
    onEvent: (ConversationEvent) -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    ) {
        Column(
            Modifier.padding(PvotSpacing.M),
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
                        modifier = Modifier.semantics { heading() },
                    )
                    Choices(prompt.choices, onEvent, more = prompt.more)
                }
                is ConversationPrompt.Offer -> {
                    Text(
                        stringResource(R.string.share_question),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    Choices(prompt.choices, onEvent)
                }
                is ConversationPrompt.MissingDetail -> {
                    Text(
                        prompt.question
                            ?: stringResource(R.string.missing_detail, prompt.choice.displayName),
                    )
                    Answers(prompt.choices) { onEvent(ConversationEvent.Submit(it)) }
                }
                is ConversationPrompt.Next -> Choices(prompt.choices, onEvent)
                is ConversationPrompt.Permission ->
                    PermissionPrompt(prompt.choice, prompt.permissions, onEvent)
                ConversationPrompt.PermissionDenied ->
                    Text(stringResource(R.string.permission_denied))
                is ConversationPrompt.Unlock -> UnlockPrompt(prompt.choice, onEvent)
            }
            if (prompt.dismissable) {
                TextButton(onClick = { onEvent(ConversationEvent.DismissPrompt) }) {
                    Text(stringResource(R.string.dismiss))
                }
            }
        }
    }
}

/** Prompts with their own buttons, or that ask nothing, need no way out. */
private val ConversationPrompt.dismissable: Boolean
    get() =
        this !is ConversationPrompt.Permission &&
            this !is ConversationPrompt.Unlock &&
            this !is ConversationPrompt.Next

@Composable
private fun Answers(answers: List<String>, onPick: (String) -> Unit) {
    if (answers.isEmpty()) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(PvotSpacing.S),
        verticalArrangement = Arrangement.spacedBy(PvotSpacing.XS),
    ) {
        answers.forEach { answer ->
            SuggestionChip(onClick = { onPick(answer) }, label = { Text(answer) })
        }
    }
}

@Composable
private fun Choices(
    choices: List<IntentChoice>,
    onEvent: (ConversationEvent) -> Unit,
    more: Boolean = false,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(PvotSpacing.S),
        verticalArrangement = Arrangement.spacedBy(PvotSpacing.XS),
    ) {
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
        modifier = Modifier.semantics { heading() },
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
        modifier = Modifier.semantics { heading() },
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
            colors =
                OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedBorderColor = Color.Transparent,
                    focusedBorderColor = Color.Transparent,
                ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { onSend() }),
        )
        ActionButton(voice.listening, canSend, onMic, onSend)
    }
}

/** One button: the mic until there is text to send, so the bar never shows two. */
@Composable
private fun ActionButton(
    listening: Boolean,
    canSend: Boolean,
    onMic: (() -> Unit)?,
    onSend: () -> Unit,
) {
    val speak = onMic != null && (!canSend || listening)
    val (icon, label) =
        when {
            listening -> R.drawable.ic_stop to R.string.action_stop_listening
            speak -> R.drawable.ic_mic to R.string.action_speak
            else -> R.drawable.ic_send to R.string.action_send
        }
    FilledIconButton(
        onClick = if (speak && onMic != null) onMic else onSend,
        enabled = speak || canSend,
        modifier = Modifier.size(SEND_SIZE),
    ) {
        Icon(painterResource(icon), contentDescription = stringResource(label))
    }
}

private val WELCOME_ORB = 96.dp
private val MARK_SIZE = 12.dp
private val MARK_BOTTOM = 14.dp
private const val BUBBLE_WIDTH = 0.85f
private const val THINKING_AFTER_MILLIS = 300L
private const val THINKING_MILLIS = 1_200
private const val DOTS = 3
private const val DOT_LAG = 0.16f
private const val DOT_ALPHA = 0.3f
private val DOT_SIZE = 8.dp
private val DOTS_WIDTH = 36.dp
private val BUBBLE_RADIUS = 20.dp
private val JOINED_RADIUS = 6.dp
private val TAIL_RADIUS = 4.dp
private val MARK_BRUSH = Brush.linearGradient(ORB_COLORS)
private val INPUT_RADIUS = 28.dp
private val SEND_SIZE = 56.dp
