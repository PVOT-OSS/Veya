// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.inference.writer

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.prauga.assistant.inference.api.ComputeBackend
import org.prauga.assistant.inference.api.EngineState
import org.prauga.assistant.inference.api.InferenceConfig
import org.prauga.assistant.inference.api.InferenceEngine
import org.prauga.assistant.inference.api.InferenceEvent
import org.prauga.assistant.inference.api.InferencePrompt
import org.prauga.assistant.inference.api.LocalModel
import org.prauga.assistant.inference.api.ModelStore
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
    val backend: ComputeBackend = ComputeBackend.CPU,
) {
    internal val config: InferenceConfig
        get() =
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
 */
class ModelWriter(
    private val engine: InferenceEngine,
    private val models: ModelStore,
    private val instructions: TaskInstructions,
    private val scope: CoroutineScope,
    private val limits: WriterLimits = WriterLimits(),
) : Writer {
    private val mutex = Mutex()
    private var idleUnload: Job? = null
    private val failedModel = MutableStateFlow<LocalModel?>(null)

    /** The model that could not be loaded, until it is unloaded or replaced. */
    val failed: StateFlow<LocalModel?> = failedModel.asStateFlow()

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
            withTimeoutOrNull(limits.queueMillis) { mutex.lock() } ?: return null
            try {
                idleUnload?.cancel()
                // Chosen only now: the model may have been removed while this write waited.
                val model = models.models.value.firstOrNull()
                if (model == null || model == failedModel.value || !load(model)) return null
                withTimeoutOrNull(limits.writeMillis) { generate(prompt, words) }
            } finally {
                idleUnload = scope.launch { unloadWhenIdle() }
                mutex.unlock()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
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
            engine.unload()
            then()
        }
    }

    private suspend fun load(model: LocalModel): Boolean {
        val state = engine.state.value
        if (state is EngineState.Ready && state.model == model) return true
        return try {
            withTimeoutOrNull(limits.loadMillis) { engine.load(model, limits.config) } != null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failedModel.value = model
            engine.unload()
            false
        }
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
