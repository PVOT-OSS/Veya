// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.conversation

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.prauga.assistant.core.Assistant
import org.prauga.assistant.core.ConversationStore
import org.prauga.assistant.core.ConversationSummary
import org.prauga.assistant.core.IntentChoice
import org.prauga.assistant.core.StoredMessage
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.Joiners
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.PlatformGate
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.memory.Habit
import org.prauga.assistant.memory.HabitPrior
import org.prauga.assistant.memory.Moment
import org.prauga.assistant.memory.PartOfDay
import org.prauga.assistant.speech.OfflineVoice
import org.prauga.assistant.speech.Phrase
import org.prauga.assistant.speech.SpeakReplies
import org.prauga.assistant.speech.VoiceEvent
import org.prauga.assistant.speech.VoiceFailure
import org.prauga.assistant.speech.VoiceInput
import org.prauga.assistant.speech.VoiceOutput
import org.prauga.assistant.suggest.SuggestedForNow
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.voice.ReplyVoice

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val store = FakeStore()
    private var warmUps = 0
    private val voice = FakeVoiceInput()
    private val spoken = mutableListOf<String>()
    private val waited = mutableListOf<Boolean>()
    private var habits = emptyList<Habit>()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun handler(
        id: String,
        pattern: String,
        permissions: Set<String> = emptySet(),
        shares: Boolean = false,
    ) =
        object : IntentHandler {
            override val descriptor = IntentDescriptor(id, id, requiredPermissions = permissions)
            private val matcher = PatternMatcher(id, listOf(PatternMatcher.rule(pattern, 0.9f)))

            override fun match(utterance: Utterance) = matcher.match(utterance)

            override fun share(text: String) =
                if (shares) IntentMatch(id, 0.9f, mapOf("text" to text)) else null

            override suspend fun execute(match: IntentMatch) = IntentOutcome.Reply("$id done")
        }

    private fun viewModel(granted: Set<String> = emptySet()): ConversationViewModel {
        val gate =
            object : PlatformGate {
                override val sdkInt = 36

                override fun isGranted(permission: String) = permission in granted
            }
        val engine =
            IntentEngine(
                listOf(
                    handler("battery", "battery"),
                    handler("cal", "calendar", setOf("CAL")),
                    handler("summary", "summarise", shares = true),
                    handler("torch", "torch"),
                ),
                gate,
                joiners = Joiners.of(Lexicon.english()),
            )
        val assistant = Assistant(engine, store)
        val suggestions =
            SuggestedForNow(
                HabitPrior({ habits }, { Moment(8, PartOfDay.MORNING, weekend = false) }),
                emptyFlow(),
                flowOf(Unit),
                SuggestedForNow.labelBy { engine },
                dispatcher,
            )
        return ConversationViewModel(
            assistant,
            store,
            dispatcher,
            SavedStateHandle(),
            { warmUps++ },
            voice,
            ReplyVoice({ SpeakReplies.AFTER_VOICE }, { null }, FakeVoiceOutput(spoken, waited)),
            suggestions,
        )
    }

    @Test
    fun theWelcomeSuggestsWhatTheUserRunsNowAndRunsItInANewConversation() =
        runTest(dispatcher) {
            habits =
                listOf(
                    Habit("gone", emptyMap(), 9, 0, mapOf(PartOfDay.MORNING to 9), 0),
                    Habit("battery", emptyMap(), 2, 0, mapOf(PartOfDay.MORNING to 2), 0),
                )
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            val suggested = vm.state.value.suggested
            assertEquals(listOf(IntentChoice("battery", "battery", emptyMap())), suggested)
            vm.onEvent(ConversationEvent.Run(suggested.single()))
            assertEquals(
                listOf("battery", "battery done"),
                vm.state.value.entries.map {
                    (it as? ConversationEntry.User)?.text ?: (it as ConversationEntry.Reply).text
                },
            )
        }

    @Test
    fun onlyTheReplyToASpokenRequestIsSpoken() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            vm.onEvent(ConversationEvent.Submit("battery"))
            assertTrue(spoken.isEmpty())

            vm.onEvent(ConversationEvent.StartListening)
            voice.events.emit(VoiceEvent.Heard("battery"))
            assertEquals(listOf("battery done"), spoken)
        }

    @Test
    fun twoRequestsSaidAsOneAreAnsweredInTurnAndTheSecondAnswerWaitsForTheFirst() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            vm.onEvent(ConversationEvent.StartListening)
            voice.events.emit(VoiceEvent.Heard("battery and torch"))
            assertEquals(listOf("battery done", "torch done"), spoken)
            assertEquals(listOf(false, true), waited)

            vm.onEvent(ConversationEvent.StartListening)
            voice.events.emit(VoiceEvent.Heard("torch"))
            assertEquals(listOf(false, true, false), waited)
        }

    @Test
    fun knowsVoiceIsAvailableBeforeTheFirstUpdate() {
        assertTrue(viewModel().state.value.voice.available)
    }

    @Test
    fun speechShowsLiveAndTheFinalResultIsSubmittedLikeTypedText() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            assertTrue(vm.state.value.voice.available)
            vm.onEvent(ConversationEvent.StartListening)
            voice.events.emit(VoiceEvent.Partial("batt"))
            voice.events.emit(VoiceEvent.Level(0.5f))
            assertEquals(
                VoiceUiState(available = true, listening = true, heard = "batt", level = 0.5f),
                vm.state.value.voice,
            )

            voice.events.emit(VoiceEvent.Heard("battery"))
            assertEquals(VoiceUiState(available = true), vm.state.value.voice)
            assertEquals(ConversationEntry.Reply(2, "battery done"), vm.state.value.entries.last())
        }

    @Test
    fun aFailedRecognitionIsShownUntilDismissed() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            vm.onEvent(ConversationEvent.StartListening)
            voice.events.emit(VoiceEvent.Failed(VoiceFailure.LANGUAGE_MISSING))
            assertEquals(VoiceFailure.LANGUAGE_MISSING, vm.state.value.voice.failure)
            assertTrue(vm.state.value.entries.isEmpty())

            vm.onEvent(ConversationEvent.DismissVoiceFailure)
            assertNull(vm.state.value.voice.failure)
        }

    @Test
    fun noMicrophoneWhereTheRecognizerIsMissing() =
        runTest(dispatcher) {
            voice.available = false
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            vm.onEvent(ConversationEvent.StartListening)
            assertEquals(VoiceUiState(available = false), vm.state.value.voice)
            assertEquals(0, voice.listens)
        }

    @Test
    fun submittedCommandsAppearAsUserAndReplyEntries() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            vm.onEvent(ConversationEvent.Submit("battery"))
            val state = vm.state.value
            assertEquals(
                listOf("battery", "battery done"),
                state.entries.map {
                    (it as? ConversationEntry.User)?.text ?: (it as ConversationEntry.Reply).text
                },
            )
            assertEquals(false, state.busy)
            assertTrue(state.lastReplyLatencyMillis != null)
        }

    @Test
    fun openQuestionsAreMarkedUnanswered() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            vm.onEvent(ConversationEvent.Submit("write a story about a cat"))
            assertTrue(vm.state.value.entries.last() is ConversationEntry.Unanswered)
        }

    @Test
    fun permissionPromptRunsTheCommandOnlyWhenGranted() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            vm.onEvent(ConversationEvent.Submit("calendar"))
            val prompt = vm.state.value.prompt as ConversationPrompt.Permission
            vm.onEvent(ConversationEvent.PermissionResult(prompt.choice, granted = false))
            assertEquals(ConversationPrompt.PermissionDenied, vm.state.value.prompt)
            assertEquals(1, vm.state.value.entries.size)
        }

    @Test
    fun sharedTextStartsANewConversationOfferingWhatToDoWithIt() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            vm.onEvent(ConversationEvent.Submit("battery"))
            val before = vm.state.value.conversationId
            vm.onEvent(ConversationEvent.Share("A long article"))
            val state = vm.state.value
            assertTrue(state.conversationId != before)
            assertEquals(
                listOf("A long article"),
                state.entries.map { (it as ConversationEntry.User).text },
            )
            val offer = state.prompt as ConversationPrompt.Offer
            assertEquals(listOf("summary"), offer.choices.map { it.intentId })
            vm.onEvent(ConversationEvent.Choose(offer.choices.single()))
            assertEquals(
                "summary done",
                (vm.state.value.entries.last() as ConversationEntry.Reply).text,
            )
        }

    @Test
    fun aScreenStartsAConversationOfferingWhatToDoAndShowsNoneOfItsText() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            vm.onEvent(ConversationEvent.Screen("Mail", "A long article"))
            val state = vm.state.value
            assertTrue(state.conversationId != null)
            assertTrue(state.entries.isEmpty())
            val offer = state.prompt as ConversationPrompt.Offer
            assertEquals(listOf("summary"), offer.choices.map { it.intentId })
        }

    @Test
    fun newConversationClearsTheTranscript() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            vm.onEvent(ConversationEvent.Submit("battery"))
            vm.onEvent(ConversationEvent.NewConversation)
            assertNull(vm.state.value.conversationId)
            assertTrue(vm.state.value.entries.isEmpty())
        }

    @Test
    fun opensAppConnectionsWhenTheScreenStarts() {
        viewModel()
        assertEquals(1, warmUps)
    }

    @Test
    fun blankInputIsIgnored() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            vm.onEvent(ConversationEvent.Submit("   "))
            assertNull(vm.state.value.conversationId)
        }

    private class FakeVoiceInput : VoiceInput {
        val events = MutableSharedFlow<VoiceEvent>()
        var available = true
        var listens = 0

        override val isAvailable: Boolean
            get() = available

        override fun listen(): Flow<VoiceEvent> {
            listens++
            return events.transformWhile {
                emit(it)
                it is VoiceEvent.Partial || it is VoiceEvent.Level
            }
        }

        override fun finish() = Unit
    }

    private class FakeVoiceOutput(
        private val spoken: MutableList<String>,
        private val waited: MutableList<Boolean>,
    ) : VoiceOutput {
        override val voices: StateFlow<List<OfflineVoice>> = MutableStateFlow(emptyList())

        override fun load() = Unit

        override fun speak(
            phrases: List<Phrase>,
            voiceName: String?,
            onDone: (() -> Unit)?,
            after: Boolean,
        ) {
            spoken += phrases.joinToString(" ") { it.text }
            waited += after
            onDone?.invoke()
        }

        override fun stop() = Unit
    }

    private class FakeStore : ConversationStore {
        private val messages = MutableStateFlow<Map<String, List<StoredMessage>>>(emptyMap())
        private var next = 0L

        override suspend fun startConversation(title: String, createdAt: Long): String {
            val id = "c${messages.value.size}"
            messages.update { it + (id to emptyList()) }
            return id
        }

        override suspend fun append(conversationId: String, message: StoredMessage) {
            val stored = message.copy(id = ++next)
            messages.update { it + (conversationId to it[conversationId].orEmpty() + stored) }
        }

        override fun conversations(): Flow<List<ConversationSummary>> = messages.map { map ->
            map.keys.map { ConversationSummary(it, it, 0) }
        }

        override fun messages(conversationId: String): Flow<List<StoredMessage>> = messages.map {
            it[conversationId].orEmpty()
        }

        override suspend fun delete(conversationId: String) {
            messages.update { it - conversationId }
        }
    }
}
