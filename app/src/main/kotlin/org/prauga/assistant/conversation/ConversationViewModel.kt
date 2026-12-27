// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.conversation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tracing.Trace
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.prauga.assistant.IoDispatcher
import org.prauga.assistant.R
import org.prauga.assistant.core.Assistant
import org.prauga.assistant.core.AssistantEvent
import org.prauga.assistant.core.ConversationStore
import org.prauga.assistant.core.IntentChoice
import org.prauga.assistant.core.MessageKind
import org.prauga.assistant.core.StoredMessage
import org.prauga.assistant.platform.binder.ContextWarmUp
import org.prauga.assistant.speech.Tone
import org.prauga.assistant.speech.VoiceEvent
import org.prauga.assistant.speech.VoiceFailure
import org.prauga.assistant.speech.VoiceInput
import org.prauga.assistant.suggest.SuggestedForNow
import org.prauga.assistant.voice.ReplyVoice

@HiltViewModel
class ConversationViewModel
@Inject
constructor(
    private val assistant: Assistant,
    private val store: ConversationStore,
    @param:IoDispatcher private val io: CoroutineDispatcher,
    private val savedState: SavedStateHandle,
    private val contextWarmUp: ContextWarmUp,
    private val voiceInput: VoiceInput,
    private val replyVoice: ReplyVoice,
    suggestions: SuggestedForNow,
) : ViewModel() {
    private val conversationId: StateFlow<String?> = savedState.getStateFlow(KEY_CONVERSATION, null)
    private val session = MutableStateFlow(Session(voice = VoiceUiState(voiceInput.isAvailable)))
    private var turn: Job? = null
    private var turns = 0
    private var spokeInTurn = false
    private var listening: Job? = null

    init {
        contextWarmUp.warmUp()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<ConversationUiState> =
        combine(
                conversationId,
                conversationId.flatMapLatest { id ->
                    id?.let(store::messages) ?: flowOf(emptyList())
                },
                session,
                suggestions.choices,
            ) { id, messages, current, suggested ->
                ConversationUiState(
                    conversationId = id,
                    entries = messages.map { it.toEntry() },
                    prompt = current.prompt,
                    busy = current.busy,
                    lastReplyLatencyMillis = current.lastReplyLatencyMillis,
                    voice = current.voice,
                    suggested = suggested,
                )
            }
            .flowOn(io)
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                ConversationUiState(voice = session.value.voice),
            )

    fun onEvent(event: ConversationEvent) {
        when (event) {
            is ConversationEvent.Submit -> submit(event.text, byVoice = false)
            is ConversationEvent.Share -> {
                val text = event.text.trim()
                if (text.isEmpty()) return
                switchTo(null)
                run(assistant.share(null, text))
            }
            is ConversationEvent.Screen -> {
                if (event.text.isBlank()) return
                switchTo(null)
                run(assistant.screen(event.title, event.text))
            }
            is ConversationEvent.Choose -> chooseIn(event.choice)
            is ConversationEvent.Run ->
                if (!session.value.busy) run(assistant.run(conversationId.value, event.choice))
            ConversationEvent.ShowEverything -> showEverything()
            is ConversationEvent.Unlocked ->
                chooseIn(event.choice, byVoice = session.value.askedByVoice)
            is ConversationEvent.PermissionResult ->
                if (event.granted) {
                    chooseIn(event.choice)
                } else {
                    session.update { it.copy(prompt = ConversationPrompt.PermissionDenied) }
                }
            ConversationEvent.DismissPrompt -> session.update { it.copy(prompt = null) }
            ConversationEvent.NewConversation -> switchTo(null)
            is ConversationEvent.Open -> switchTo(event.conversationId)
            ConversationEvent.StartListening -> startListening()
            ConversationEvent.FinishListening -> voiceInput.finish()
            ConversationEvent.CancelListening -> stopListening(failure = null)
            ConversationEvent.MicrophoneDenied -> stopListening(VoiceFailure.NO_PERMISSION)
            ConversationEvent.DismissVoiceFailure -> updateVoice { it.copy(failure = null) }
        }
    }

    private fun submit(input: String, byVoice: Boolean) {
        val text = input.trim()
        if (text.isEmpty() || session.value.busy) return
        session.update { it.copy(askedByVoice = byVoice) }
        val pending = session.value.prompt as? ConversationPrompt.MissingDetail
        val id = conversationId.value
        if (pending != null && id != null) {
            run(assistant.answer(id, pending.choice, pending.parameter, text))
        } else {
            run(assistant.submit(id, text))
        }
    }

    private fun startListening() {
        if (listening?.isActive == true || session.value.busy) return
        if (!voiceInput.isAvailable) {
            updateVoice { VoiceUiState(available = false) }
            return
        }
        replyVoice.stop()
        updateVoice { VoiceUiState(available = true, listening = true) }
        listening = viewModelScope.launch {
            voiceInput.listen().collect { event ->
                when (event) {
                    is VoiceEvent.Partial -> updateVoice { it.copy(heard = event.text) }
                    is VoiceEvent.Level -> updateVoice { it.copy(level = event.level) }
                    is VoiceEvent.Heard -> {
                        stopListening(failure = null)
                        submit(event.text, byVoice = true)
                    }
                    is VoiceEvent.Failed -> stopListening(event.failure)
                }
            }
        }
    }

    private fun stopListening(failure: VoiceFailure?) {
        val job = listening
        listening = null
        updateVoice { it.copy(listening = false, heard = "", failure = failure, level = 0f) }
        job?.cancel()
    }

    private fun updateVoice(change: (VoiceUiState) -> VoiceUiState) {
        session.update { it.copy(voice = change(it.voice)) }
    }

    private fun chooseIn(choice: IntentChoice, byVoice: Boolean = false) {
        val id = conversationId.value ?: return
        if (session.value.busy) return
        session.update { it.copy(askedByVoice = byVoice) }
        run(assistant.choose(id, choice))
    }

    private fun showEverything() {
        val id = conversationId.value ?: return
        if (session.value.busy) return
        run(assistant.everything(id))
    }

    private fun switchTo(id: String?) {
        turn?.cancel()
        stopListening(failure = null)
        session.update { Session(voice = it.voice) }
        savedState[KEY_CONVERSATION] = id
    }

    private fun run(events: Flow<AssistantEvent>) {
        turn?.cancel()
        session.update { it.copy(busy = true, prompt = null, lastReplyLatencyMillis = null) }
        spokeInTurn = false
        val cookie = ++turns
        Trace.beginAsyncSection(TURN_TRACE, cookie)
        turn = viewModelScope.launch {
            try {
                events.flowOn(io).collect(::handle)
            } finally {
                Trace.endAsyncSection(TURN_TRACE, cookie)
                session.update { it.copy(busy = false) }
            }
        }
    }

    private fun handle(event: AssistantEvent) {
        when (event) {
            is AssistantEvent.TurnStarted -> savedState[KEY_CONVERSATION] = event.conversationId
            is AssistantEvent.Reply -> {
                session.update { it.copy(lastReplyLatencyMillis = event.elapsedMillis) }
                speak(
                    event.text,
                    if (event.intentId.startsWith(SMALL_TALK)) Tone.WARM else Tone.ANSWER,
                )
            }
            is AssistantEvent.ActionFailed -> speak(event.text, Tone.APOLOGY)
            is AssistantEvent.Unanswered -> Unit
            is AssistantEvent.NeedsUnlock ->
                session.update { it.copy(prompt = ConversationPrompt.Unlock(event.choice)) }
            is AssistantEvent.NeedsPermission ->
                session.update {
                    it.copy(prompt = ConversationPrompt.Permission(event.choice, event.permissions))
                }
            is AssistantEvent.Clarify -> {
                event.question?.let { speak(it, Tone.QUESTION) }
                session.update {
                    it.copy(
                        prompt =
                            ConversationPrompt.Clarify(event.choices, event.question, event.more),
                    )
                }
            }
            is AssistantEvent.Next ->
                session.update { it.copy(prompt = ConversationPrompt.Next(event.choices)) }
            is AssistantEvent.Offer ->
                session.update {
                    it.copy(prompt = event.choices.ifEmpty { null }?.let(ConversationPrompt::Offer))
                }
            is AssistantEvent.MissingDetail -> {
                event.parameter.question?.let { speak(it, Tone.QUESTION) }
                session.update {
                    it.copy(
                        prompt =
                            ConversationPrompt.MissingDetail(
                                event.choice,
                                event.parameter.name,
                                event.parameter.question,
                                event.parameter.choices,
                            ),
                    )
                }
            }
        }
    }

    /** Says [text]; what a turn says after its first words waits for them. */
    private fun speak(text: String, tone: Tone) {
        replyVoice.reply(text, session.value.askedByVoice, tone, after = spokeInTurn)
        spokeInTurn = true
    }

    override fun onCleared() {
        replyVoice.stop()
    }

    private fun StoredMessage.toEntry(): ConversationEntry =
        when (kind) {
            MessageKind.USER -> ConversationEntry.User(id, text)
            MessageKind.REPLY -> ConversationEntry.Reply(id, text)
            MessageKind.FAILURE -> ConversationEntry.Failure(id, text)
            MessageKind.UNANSWERED -> ConversationEntry.Unanswered(id)
            MessageKind.CONVERSATION ->
                ConversationEntry.Unanswered(id, R.string.unanswered_conversation)
            MessageKind.MISUNDERSTOOD ->
                ConversationEntry.Unanswered(id, R.string.unanswered_misunderstood)
            MessageKind.CANCELLED -> ConversationEntry.Unanswered(id, R.string.unanswered_cancelled)
        }

    private data class Session(
        val prompt: ConversationPrompt? = null,
        val busy: Boolean = false,
        val lastReplyLatencyMillis: Long? = null,
        val voice: VoiceUiState = VoiceUiState(),
        val askedByVoice: Boolean = false,
    )

    private companion object {
        /** The span `:macrobenchmark` reads to time a request until Veya has acted on it. */
        const val TURN_TRACE = "veya.turn"
        const val KEY_CONVERSATION = "conversation"
        const val SMALL_TALK = "talk."
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
