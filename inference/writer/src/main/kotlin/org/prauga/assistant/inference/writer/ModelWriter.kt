// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.inference.writer

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.prauga.assistant.inference.api.ComputeBackend
import org.prauga.assistant.inference.api.EngineState
import org.prauga.assistant.inference.api.InferenceConfig
import org.prauga.assistant.inference.api.InferenceEngine
import org.prauga.assistant.inference.api.InferenceEvent
import org.prauga.assistant.inference.api.InferenceException
import org.prauga.assistant.inference.api.InferencePrompt
import org.prauga.assistant.inference.api.LocalModel
import org.prauga.assistant.inference.api.ModelStore
import org.prauga.assistant.understanding.SourceCheck
import org.prauga.assistant.understanding.Writer

data class WriterLimits(
    val queueMillis: Long = 30_000,
    val loadMillis: Long = 60_000,
    val writeMillis: Long = 45_000,
    val idleMillis: Long = 120_000,
    val maxWords: Int = 400,
    val maxInputChars: Int = 12_000,
    val contextTokens: Int = 4_096,
    val tokensPerWord: Int = 2,
    /** Tried first; a model this backend can't run falls back to the CPU. */
    val backend: ComputeBackend = ComputeBackend.GPU,
) {
    internal fun config(backend: ComputeBackend): InferenceConfig =
        InferenceConfig(
            backend = backend,
            maxContextTokens = contextTokens,
            maxOutputTokens = maxWords * tokensPerWord,
            thinking = false,
        )
}

/**
 * A [Writer] backed by the first model in [models]. The model loads on the first [write], unloads
 * after [WriterLimits.idleMillis] without one, and writes one text at a time; any failure or
 * timeout makes [write] return null instead of throwing.
 *
 * Models load on [WriterLimits.backend] (the GPU) first. When the GPU can't load or run a model,
 * [gpu] remembers that and the model loads on the CPU, now and on every later load.
 *
 * A text that states something its input doesn't (see [SourceCheck]) is thrown away: [write]
 * returns null, so the caller uses its own rule-based text, and [rejected] counts it. Replies are
 * checked line by line, since each line is offered as a reply of its own.
 */
class ModelWriter(
    private val engine: InferenceEngine,
    private val models: ModelStore,
    private val instructions: TaskInstructions,
    private val sourceCheck: SourceCheck,
    private val scope: CoroutineScope,
    private val limits: WriterLimits = WriterLimits(),
    private val gpu: GpuRecord = GpuRecord.InMemory(),
) : Writer {
    private val mutex = Mutex()
    private val writers = AtomicInteger()
    private var idleUnload: Job? = null
    private val failedModel = MutableStateFlow<LocalModel?>(null)
    private val cpuFallback = MutableStateFlow<Set<String>>(emptySet())
    private val rejectedTexts = MutableStateFlow(0)

    /** Texts thrown away since Veya started because they stated something not in their input. */
    val rejected: StateFlow<Int> = rejectedTexts.asStateFlow()

    /** The model that could not be loaded, until it is unloaded or replaced. */
    val failed: StateFlow<LocalModel?> = failedModel.asStateFlow()

    /** Ids of the models that run on the CPU because the GPU couldn't run them. */
    val onCpuInstead: StateFlow<Set<String>> = cpuFallback.asStateFlow()

    init {
        scope.launch { models.refresh() }
    }

    override val ready: Boolean
        get() = models.models.value.firstOrNull()?.let { it != failedModel.value } == true

    override suspend fun write(
        task: Writer.Task,
        input: String,
        language: String,
        maxWords: Int,
    ): String? {
        if (!ready || input.isBlank() || maxWords <= 0) return null
        val words = minOf(maxWords, limits.maxWords)
        return try {
            val prompt =
                InferencePrompt(
                    systemInstruction = instructions.of(task, language, words),
                    history = emptyList(),
                    userText = clip(input, limits.maxInputChars),
                )
            writers.incrementAndGet()
            val locked =
                try {
                    withTimeoutOrNull(limits.queueMillis) { mutex.lock() }
                } finally {
                    writers.decrementAndGet()
                }
            locked ?: return null
            val text =
                try {
                    idleUnload?.cancel()
                    // Chosen only now: the model may have been removed while this write waited.
                    val model = models.models.value.firstOrNull()
                    if (model == null || model == failedModel.value || !load(model)) return null
                    try {
                        withTimeoutOrNull(limits.writeMillis) { generate(prompt, words) }
                    } catch (e: InferenceException) {
                        againOnCpu(model, prompt, words)
                    }
                } finally {
                    idleUnload = scope.launch { unloadWhenIdle() }
                    mutex.unlock()
                }
            text?.let { checked(task, it, prompt.userText) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Loads the model once, so the GPU compiles its programs into the runtime's cache and later
     * loads are fast. Never waits: when a [write] runs or waits, it does nothing and returns false.
     * Unless [keepLoaded], the model is freed again afterwards, except for a write that started
     * waiting meanwhile or a model that was already loaded.
     */
    suspend fun warm(keepLoaded: Boolean): Boolean {
        if (writers.get() > 0 || !mutex.tryLock()) return false
        var free = false
        try {
            idleUnload?.cancel()
            if (models.models.value.isEmpty()) models.refresh()
            val model = models.models.value.firstOrNull()
            if (model == null || model == failedModel.value) return false
            val state = engine.state.value
            if (state is EngineState.Ready && state.model == model) return true
            if (!load(model)) return false
            free = !keepLoaded
            return true
        } finally {
            if (free && writers.get() == 0) {
                withContext(NonCancellable) { engine.unload() }
            } else {
                idleUnload = scope.launch { unloadWhenIdle() }
            }
            mutex.unlock()
        }
    }

    /**
     * Frees the model now, then runs [then] (e.g. deleting the model file) before any waiting
     * [write] can load a model again.
     */
    suspend fun unload(then: suspend () -> Unit = {}) {
        mutex.withLock {
            idleUnload?.cancel()
            failedModel.value = null
            cpuFallback.value = emptySet()
            engine.unload()
            then()
        }
    }

    private suspend fun load(model: LocalModel): Boolean {
        val state = engine.state.value
        if (state is EngineState.Ready && state.model == model) return true
        if (limits.backend != ComputeBackend.CPU) {
            if (gpu.usable(model)) {
                gpu.trying(model)
                val loaded =
                    try {
                        tryLoad(model, limits.backend)
                    } catch (e: CancellationException) {
                        gpu.abandoned(model)
                        throw e
                    }
                when (loaded) {
                    Load.DONE -> {
                        gpu.worked(model)
                        return true
                    }
                    Load.FAILED -> gpu.failed(model)
                    // A first GPU load compiles its programs and may just be slow: it stays
                    // counted as unfinished, so only repeated timeouts give up on the GPU.
                    Load.TIMED_OUT -> Unit
                }
            }
            if (!gpu.usable(model)) cpuFallback.update { it + model.id }
        }
        if (tryLoad(model, ComputeBackend.CPU) == Load.DONE) return true
        failedModel.value = model
        return false
    }

    private enum class Load {
        DONE,
        FAILED,
        TIMED_OUT,
    }

    /** Whether [model] loaded on [backend] in time; unless it did, nothing stays loaded. */
    private suspend fun tryLoad(model: LocalModel, backend: ComputeBackend): Load {
        val loaded =
            try {
                val config = limits.config(backend)
                if (withTimeoutOrNull(limits.loadMillis) { engine.load(model, config) } != null) {
                    Load.DONE
                } else {
                    Load.TIMED_OUT
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Load.FAILED
            }
        if (loaded != Load.DONE) engine.unload()
        return loaded
    }

    /**
     * After a write failed on the GPU, writes it once more on the CPU. Only when that works was the
     * GPU at fault (an input the model can't take fails on both); then a GPU that loads a model but
     * can't run it is treated like one that can't load it.
     */
    private suspend fun againOnCpu(
        model: LocalModel,
        prompt: InferencePrompt,
        maxWords: Int,
    ): String? {
        val state = engine.state.value
        if (state !is EngineState.Ready || state.config.backend == ComputeBackend.CPU) return null
        engine.unload()
        if (tryLoad(model, ComputeBackend.CPU) != Load.DONE) return null
        val text =
            try {
                withTimeoutOrNull(limits.writeMillis) { generate(prompt, maxWords) }
            } catch (e: InferenceException) {
                null
            }
        if (text != null) {
            gpu.failed(model)
            cpuFallback.update { it + model.id }
        }
        return text
    }

    private suspend fun generate(prompt: InferencePrompt, maxWords: Int): String? {
        val text = StringBuilder()
        val maxChunks = maxWords * limits.tokensPerWord
        var chunks = 0
        var words = 0
        var inWord = false
        engine
            .generate(prompt)
            .takeWhile { event ->
                if (event !is InferenceEvent.Chunk) return@takeWhile false
                text.append(event.text)
                for (c in event.text) {
                    val space = c.isWhitespace()
                    if (!space && !inWord) words++
                    inWord = !space
                }
                ++chunks < maxChunks && words <= maxWords
            }
            .collect()
        return firstWords(text, maxWords).trim().toString().ifEmpty { null }
    }

    private fun checked(task: Writer.Task, text: String, source: String): String? {
        if (task == Writer.Task.ANSWER) return text
        if (task != Writer.Task.REPLY) {
            if (sourceCheck.unsupported(text, source) == null) return text
            rejectedTexts.update { it + 1 }
            return null
        }
        val lines = text.lines()
        val kept = lines.filter { sourceCheck.unsupported(it, source) == null }
        if (kept.size < lines.size) rejectedTexts.update { it + 1 }
        return kept.joinToString("\n").trim().ifEmpty { null }
    }

    private suspend fun unloadWhenIdle() {
        delay(limits.idleMillis)
        mutex.withLock { engine.unload() }
    }

    private companion object {
        /** At most [maxChars] of [text], never ending on half of a character such as an emoji. */
        fun clip(text: String, maxChars: Int): String {
            if (text.length <= maxChars) return text
            val end = if (text[maxChars - 1].isHighSurrogate()) maxChars - 1 else maxChars
            return text.substring(0, end)
        }

        fun firstWords(text: CharSequence, maxWords: Int): CharSequence {
            var words = 0
            var inWord = false
            for (i in text.indices) {
                val space = text[i].isWhitespace()
                if (!space && !inWord && ++words > maxWords) return text.subSequence(0, i)
                inWord = !space
            }
            return text
        }
    }
}
