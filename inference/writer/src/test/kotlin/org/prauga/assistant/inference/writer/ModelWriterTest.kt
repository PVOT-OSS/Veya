// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.inference.writer

import java.io.InputStream
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prauga.assistant.inference.api.ComputeBackend
import org.prauga.assistant.inference.api.EngineState
import org.prauga.assistant.inference.api.ImportResult
import org.prauga.assistant.inference.api.InferenceConfig
import org.prauga.assistant.inference.api.InferenceEngine
import org.prauga.assistant.inference.api.InferenceEvent
import org.prauga.assistant.inference.api.InferenceException
import org.prauga.assistant.inference.api.InferencePrompt
import org.prauga.assistant.inference.api.InferenceStats
import org.prauga.assistant.inference.api.LocalModel
import org.prauga.assistant.inference.api.ModelFormat
import org.prauga.assistant.inference.api.ModelStore
import org.prauga.assistant.inference.api.PromptTurn
import org.prauga.assistant.inference.api.RuntimeInfo
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.SourceCheck
import org.prauga.assistant.understanding.Writer

class ModelWriterTest {
    private val model =
        LocalModel("a.litertlm", "a", "/models/a.litertlm", 10, ModelFormat.LITERT_LM)
    private val engine = FakeEngine()
    private val store = FakeStore(listOf(model))
    private val gpu = GpuRecord.InMemory()
    private var sourceCheck = SourceCheck { _, _ -> null }

    private fun TestScope.writer(limits: WriterLimits = WriterLimits()) =
        ModelWriter(
            engine,
            store,
            { task, language, words -> "$task $language $words" },
            sourceCheck,
            backgroundScope,
            limits,
            gpu,
        )

    @Test
    fun notReadyWithoutAModel() = runTest {
        store.models.value = emptyList()
        val writer = writer()
        assertFalse(writer.ready)
        assertNull(writer.write(Writer.Task.SUMMARIZE, "text", "en", 10))
        assertEquals(0, engine.loads)
    }

    @Test
    fun loadsOnFirstWriteOnly() = runTest {
        val writer = writer()
        assertTrue(writer.ready)
        assertEquals(0, engine.loads)
        assertEquals("one two three", writer.write(Writer.Task.SUMMARIZE, "text", "en", 10))
        assertEquals("one two three", writer.write(Writer.Task.REPLY, "text", "en", 10))
        assertEquals(1, engine.loads)
        assertEquals(ComputeBackend.GPU, engine.config?.backend)
        assertEquals(false, engine.config?.thinking)
        assertEquals("REPLY en 10", engine.prompts.last().systemInstruction)
        assertTrue(engine.prompts.last().history.isEmpty())
    }

    @Test
    fun unloadsAfterBeingIdle() = runTest {
        val writer = writer(WriterLimits(idleMillis = 1_000))
        writer.write(Writer.Task.SUMMARIZE, "text", "en", 10)
        advanceTimeBy(900)
        runCurrent()
        assertTrue(engine.state.value is EngineState.Ready)
        writer.write(Writer.Task.SUMMARIZE, "text", "en", 10)
        advanceTimeBy(900)
        runCurrent()
        assertTrue(engine.state.value is EngineState.Ready)
        advanceTimeBy(200)
        runCurrent()
        assertEquals(EngineState.Unloaded, engine.state.value)
        writer.write(Writer.Task.SUMMARIZE, "text", "en", 10)
        assertEquals(2, engine.loads)
    }

    @Test
    fun aModelThatFailsToLoadGivesNullAndIsNotReady() = runTest {
        engine.failLoad = true
        val writer = writer()
        assertNull(writer.write(Writer.Task.SUMMARIZE, "text", "en", 10))
        assertFalse(writer.ready)
        assertEquals(model, writer.failed.value)
        assertNull(writer.write(Writer.Task.SUMMARIZE, "text", "en", 10))
        // Once on the GPU, once on the CPU, then never again.
        assertEquals(listOf(ComputeBackend.GPU, ComputeBackend.CPU), engine.backends)
    }

    @Test
    fun aModelTheGpuCannotLoadIsWrittenWithOnTheCpu() = runTest {
        engine.failOn = setOf(ComputeBackend.GPU)
        val writer = writer()
        assertEquals("one two three", writer.write(Writer.Task.SUMMARIZE, "text", "en", 10))
        assertEquals(listOf(ComputeBackend.GPU, ComputeBackend.CPU), engine.backends)
        assertEquals(setOf(model.id), writer.onCpuInstead.value)
        assertTrue(writer.ready)
        assertFalse(gpu.usable(model))
    }

    @Test
    fun laterLoadsOfThatModelGoStraightToTheCpu() = runTest {
        engine.failOn = setOf(ComputeBackend.GPU)
        val writer = writer(WriterLimits(idleMillis = 1_000))
        writer.write(Writer.Task.SUMMARIZE, "text", "en", 10)
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(EngineState.Unloaded, engine.state.value)
        writer.write(Writer.Task.SUMMARIZE, "text", "en", 10)
        assertEquals(
            listOf(ComputeBackend.GPU, ComputeBackend.CPU, ComputeBackend.CPU),
            engine.backends,
        )
    }

    @Test
    fun theGpuFailureIsRememberedPerModel() = runTest {
        val other = LocalModel("b.litertlm", "b", "/models/b.litertlm", 10, ModelFormat.LITERT_LM)
        gpu.failed(other)
        val writer = writer()
        writer.write(Writer.Task.SUMMARIZE, "text", "en", 10)
        assertEquals(listOf(ComputeBackend.GPU), engine.backends)
        assertTrue(writer.onCpuInstead.value.isEmpty())
    }

    @Test
    fun aGpuThatLoadsButCannotWriteIsNotUsedForThatModelAgain() = runTest {
        engine.failGenerateOn = setOf(ComputeBackend.GPU)
        val writer = writer(WriterLimits(idleMillis = 1_000))
        assertEquals("one two three", writer.write(Writer.Task.SUMMARIZE, "text", "en", 10))
        assertEquals(listOf(ComputeBackend.GPU, ComputeBackend.CPU), engine.backends)
        assertFalse(gpu.usable(model))
        assertEquals(setOf(model.id), writer.onCpuInstead.value)
        advanceTimeBy(2_000)
        runCurrent()
        writer.write(Writer.Task.SUMMARIZE, "text", "en", 10)
        assertEquals(
            listOf(ComputeBackend.GPU, ComputeBackend.CPU, ComputeBackend.CPU),
            engine.backends,
        )
    }

    @Test
    fun aSlowGpuLoadIsGivenUpOnlyAfterItKeepsTimingOut() = runTest {
        engine.loadDelayMillis = 2_000
        val writer = writer(WriterLimits(loadMillis = 1_000))
        assertNull(writer.write(Writer.Task.SUMMARIZE, "text", "en", 10))
        assertTrue(gpu.usable(model))
        assertTrue(writer.onCpuInstead.value.isEmpty())
        writer.unload()
        assertNull(writer.write(Writer.Task.SUMMARIZE, "text", "en", 10))
        assertFalse(gpu.usable(model))
        assertEquals(setOf(model.id), writer.onCpuInstead.value)
    }

    @Test
    fun aWriteThatFailsOnTheCpuTooIsNotTheGpusFault() = runTest {
        // An input the model can't take, such as one longer than its context, fails everywhere.
        engine.failGenerate = true
        val writer = writer()
        assertNull(writer.write(Writer.Task.SUMMARIZE, "text", "en", 10))
        assertEquals(listOf(ComputeBackend.GPU, ComputeBackend.CPU), engine.backends)
        assertTrue(gpu.usable(model))
        assertTrue(writer.onCpuInstead.value.isEmpty())
        assertTrue(writer.ready)
    }

    @Test
    fun aCpuOnlyWriterNeverTriesTheGpu() = runTest {
        val writer = writer(WriterLimits(backend = ComputeBackend.CPU))
        writer.write(Writer.Task.SUMMARIZE, "text", "en", 10)
        assertEquals(listOf(ComputeBackend.CPU), engine.backends)
        assertTrue(writer.onCpuInstead.value.isEmpty())
    }

    @Test
    fun aTextThatStatesSomethingNotInItsInputIsThrownAwayAndCounted() = runTest {
        sourceCheck = SourceCheck.of { Lexicon.english() }
        val writer = writer()
        val input = "The team meeting moved to Friday at 3 pm. Bring your slides."
        engine.reply = listOf("The team meeting ", "was on Friday ", "at 3 pm.")
        assertEquals(
            "The team meeting was on Friday at 3 pm.",
            writer.write(Writer.Task.SUMMARIZE, input, "en", 40),
        )
        assertEquals(0, writer.rejected.value)
        engine.reply = listOf("Sarah moved ", "the meeting ", "to Friday at 4 pm.")
        assertNull(writer.write(Writer.Task.SUMMARIZE, input, "en", 40))
        engine.reply = listOf("Sure, see you ", "at 8!")
        assertNull(writer.write(Writer.Task.REPLY, "Dinner at 7?", "en", 40))
        assertEquals(2, writer.rejected.value)
        assertTrue(writer.ready)
    }

    @Test
    fun aReplyKeepsTheLinesThatStateNothingNew() = runTest {
        sourceCheck = SourceCheck.of { Lexicon.english() }
        val writer = writer()
        engine.reply = listOf("Sounds good!\n", "See you at 8.\n", "See you at 7.")
        assertEquals(
            "Sounds good!\nSee you at 7.",
            writer.write(Writer.Task.REPLY, "Dinner at 7?", "en", 40),
        )
        assertEquals(1, writer.rejected.value)
        engine.reply = listOf("Sure, see you ", "at 8!")
        assertNull(writer.write(Writer.Task.REPLY, "Dinner at 7?", "en", 40))
        assertEquals(2, writer.rejected.value)
    }

    @Test
    fun theInputIsCheckedAsTheModelSawIt() = runTest {
        sourceCheck = SourceCheck.of { Lexicon.english() }
        engine.reply = listOf("Call 555 0100")
        val writer = writer(WriterLimits(maxInputChars = 12))
        assertNull(writer.write(Writer.Task.SUMMARIZE, "Call Sam on 555 0100", "en", 10))
        assertEquals(1, writer.rejected.value)
    }

    @Test
    fun warmingLoadsTheModelOnceAndFreesItAgain() = runTest {
        val writer = writer()
        assertTrue(writer.warm(keepLoaded = false))
        assertEquals(listOf(ComputeBackend.GPU), engine.backends)
        assertEquals(EngineState.Unloaded, engine.state.value)
        assertTrue(engine.prompts.isEmpty())
    }

    @Test
    fun warmingAfterAnImportKeepsTheModelUntilIdle() = runTest {
        val writer = writer(WriterLimits(idleMillis = 1_000))
        assertTrue(writer.warm(keepLoaded = true))
        assertTrue(engine.state.value is EngineState.Ready)
        assertEquals("one two three", writer.write(Writer.Task.SUMMARIZE, "text", "en", 10))
        assertEquals(1, engine.loads)
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(EngineState.Unloaded, engine.state.value)
    }

    @Test
    fun warmingNeverWaitsForAWrite() = runTest {
        engine.chunkDelayMillis = 1_000
        val writer = writer()
        val write = async { writer.write(Writer.Task.SUMMARIZE, "text", "en", 10) }
        runCurrent()
        assertFalse(writer.warm(keepLoaded = false))
        assertEquals("one two three", write.await())
        assertEquals(1, engine.loads)
        assertTrue(engine.state.value is EngineState.Ready)
    }

    @Test
    fun aWriteThatArrivesWhileWarmingKeepsTheModel() = runTest {
        engine.loadDelayMillis = 1_000
        val writer = writer()
        val warm = async { writer.warm(keepLoaded = false) }
        runCurrent()
        val write = async { writer.write(Writer.Task.SUMMARIZE, "text", "en", 10) }
        assertTrue(warm.await())
        assertEquals("one two three", write.await())
        assertEquals(1, engine.loads)
    }

    @Test
    fun warmingLeavesAModelThatIsAlreadyLoaded() = runTest {
        val writer = writer()
        writer.write(Writer.Task.SUMMARIZE, "text", "en", 10)
        assertTrue(writer.warm(keepLoaded = false))
        assertTrue(engine.state.value is EngineState.Ready)
        assertEquals(1, engine.loads)
    }

    @Test
    fun warmingDoesNothingWithoutAUsableModel() = runTest {
        store.models.value = emptyList()
        assertFalse(writer().warm(keepLoaded = false))
        store.models.value = listOf(model)
        engine.failLoad = true
        val writer = writer()
        assertFalse(writer.warm(keepLoaded = false))
        assertFalse(writer.warm(keepLoaded = false))
        assertEquals(2, engine.loads)
    }

    @Test
    fun unloadingForgetsAFailedLoad() = runTest {
        engine.failLoad = true
        val writer = writer()
        writer.write(Writer.Task.SUMMARIZE, "text", "en", 10)
        engine.failLoad = false
        writer.unload()
        assertTrue(writer.ready)
        assertEquals("one two three", writer.write(Writer.Task.SUMMARIZE, "text", "en", 10))
    }

    @Test
    fun aFailedGenerationGivesNull() = runTest {
        engine.failGenerate = true
        val writer = writer()
        assertNull(writer.write(Writer.Task.SUMMARIZE, "text", "en", 10))
        assertTrue(writer.ready)
    }

    @Test
    fun aSlowGenerationTimesOut() = runTest {
        engine.chunkDelayMillis = 10_000
        val writer = writer(WriterLimits(writeMillis = 5_000))
        assertNull(writer.write(Writer.Task.SUMMARIZE, "text", "en", 10))
    }

    @Test
    fun stopsAtTheWordLimit() = runTest {
        engine.reply = listOf("one ", "two ", "three ", "four ", "five")
        val writer = writer()
        assertEquals("one two", writer.write(Writer.Task.SUMMARIZE, "text", "en", 2))
        assertEquals(3, engine.emitted)
    }

    @Test
    fun writesOneTextAtATime() = runTest {
        engine.chunkDelayMillis = 100
        val writer = writer()
        val results =
            List(3) { async { writer.write(Writer.Task.SUMMARIZE, "text $it", "en", 10) } }
                .awaitAll()
        assertEquals(List(3) { "one two three" }, results)
        assertEquals(1, engine.mostAtOnce)
        assertEquals(1, engine.loads)
    }

    @Test
    fun aWriteWaitingWhileTheModelIsRemovedDoesNotLoadIt() = runTest {
        val writer = writer()
        val removal = async {
            writer.unload {
                delay(1_000)
                store.models.value = emptyList()
            }
        }
        runCurrent()
        val write = async { writer.write(Writer.Task.SUMMARIZE, "text", "en", 10) }
        removal.await()
        assertNull(write.await())
        assertEquals(0, engine.loads)
    }

    @Test
    fun longInputIsCutWithoutSplittingACharacter() = runTest {
        val writer = writer(WriterLimits(maxInputChars = 4))
        writer.write(Writer.Task.SUMMARIZE, "abc\uD83D\uDE00def", "en", 10)
        assertEquals("abc", engine.prompts.last().userText)
        writer.write(Writer.Task.SUMMARIZE, "abcdef", "en", 10)
        assertEquals("abcd", engine.prompts.last().userText)
    }

    @Test
    fun blankInputWritesNothing() = runTest {
        assertNull(writer().write(Writer.Task.SUMMARIZE, " ", "en", 10))
        assertEquals(0, engine.loads)
    }

    private class FakeStore(initial: List<LocalModel>) : ModelStore {
        override val models = MutableStateFlow(initial)

        override suspend fun refresh() = Unit

        override suspend fun import(
            fileName: String,
            expectedBytes: Long?,
            open: () -> InputStream,
        ): ImportResult = ImportResult.Failed(null)

        override suspend fun delete(id: String) = Unit
    }

    private class FakeEngine : InferenceEngine {
        var loads = 0
        var config: InferenceConfig? = null
        var failLoad = false
        var failOn = emptySet<ComputeBackend>()
        val backends = mutableListOf<ComputeBackend>()
        var failGenerate = false
        var failGenerateOn = emptySet<ComputeBackend>()
        var chunkDelayMillis = 0L
        var loadDelayMillis = 0L
        var reply = listOf("one ", "two ", "three")
        var emitted = 0
        var running = 0
        var mostAtOnce = 0
        val prompts = mutableListOf<InferencePrompt>()
        private val mutableState = MutableStateFlow<EngineState>(EngineState.Unloaded)

        override val runtime =
            RuntimeInfo("fake", "Fake", setOf(ModelFormat.LITERT_LM), setOf(ComputeBackend.CPU))
        override val state: StateFlow<EngineState> = mutableState

        override suspend fun load(model: LocalModel, config: InferenceConfig) {
            loads++
            this.config = config
            backends += config.backend
            mutableState.value = EngineState.Loading(model, config)
            delay(loadDelayMillis)
            if (failLoad || config.backend in failOn) {
                mutableState.value = EngineState.Failed(model, config, "broken")
                throw InferenceException("broken")
            }
            mutableState.value = EngineState.Ready(model, config, 0)
        }

        override suspend fun unload() {
            mutableState.value = EngineState.Unloaded
        }

        override suspend fun prepare(systemInstruction: String?, history: List<PromptTurn>) = Unit

        override fun generate(prompt: InferencePrompt): Flow<InferenceEvent> = flow {
            prompts += prompt
            if (failGenerate || config?.backend in failGenerateOn) {
                throw InferenceException("no")
            }
            running++
            mostAtOnce = maxOf(mostAtOnce, running)
            try {
                for (chunk in reply) {
                    delay(chunkDelayMillis)
                    emitted++
                    emit(InferenceEvent.Chunk(chunk))
                }
                emit(InferenceEvent.Done(InferenceStats(null, 0, reply.size, null)))
            } finally {
                running--
            }
        }

        override suspend fun cancel() = Unit
    }
}
