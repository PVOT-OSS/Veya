// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.inference.litert

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.PowerManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.inference.api.ComputeBackend
import org.prauga.assistant.inference.api.InferenceConfig
import org.prauga.assistant.inference.api.InferenceEvent
import org.prauga.assistant.inference.api.InferenceException
import org.prauga.assistant.inference.api.InferencePrompt
import org.prauga.assistant.inference.api.InferenceStats
import org.prauga.assistant.inference.api.LocalModel
import org.prauga.assistant.inference.api.ModelFormat
import org.prauga.assistant.inference.writer.ResourceTaskInstructions
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.SourceCheck
import org.prauga.assistant.understanding.Writer

@RunWith(AndroidJUnit4::class)
class ModelSpeedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val arguments: Bundle = InstrumentationRegistry.getArguments()

    @Test
    fun compareModels() = runBlocking {
        val models = modelFiles()
        val backends = backends()
        val runs = arguments.getString(ARG_RUNS)?.toInt() ?: DEFAULT_RUNS
        val speculative = arguments.getString(ARG_MTP).toBoolean()
        val threads =
            arguments.getString(ARG_THREADS)?.split(',')?.map { it.trim().toIntOrNull() }
                ?: listOf(null)
        report("device", deviceLine())
        for (model in models) {
            for (backend in backends) {
                val threadOptions = if (backend == ComputeBackend.CPU) threads else listOf(null)
                for (count in threadOptions) {
                    val config =
                        InferenceConfig(
                            backend,
                            maxOutputTokens = MAX_OUTPUT,
                            speculativeDecoding = speculative,
                            cpuThreads = count,
                        )
                    report("result", measure(model, config, runs))
                }
            }
        }
    }

    /**
     * The writer's own tasks with its own instructions, as a user meets them: time to the first
     * word of a fresh conversation (setup + prefill), decode speed, and how many texts pass the
     * source check, per backend. `-e class ...ModelSpeedTest#writerTasks -e backends gpu,cpu`.
     */
    @Test
    fun writerTasks() = runBlocking {
        val models = modelFiles()
        val backends = backends()
        val runs = arguments.getString(ARG_RUNS)?.toInt() ?: DEFAULT_RUNS
        val instructions = ResourceTaskInstructions(context)
        val sourceCheck = SourceCheck.of { Lexicon.english() }
        report("device", deviceLine())
        for (model in models) {
            for (backend in backends) {
                report("writer", measureWriter(model, backend, runs, instructions, sourceCheck))
            }
        }
    }

    private suspend fun measureWriter(
        model: LocalModel,
        backend: ComputeBackend,
        runs: Int,
        instructions: ResourceTaskInstructions,
        sourceCheck: SourceCheck,
    ): String {
        val engine =
            LiteRtInferenceEngine(context.cacheDir.path, context.applicationInfo.nativeLibraryDir)
        val config =
            InferenceConfig(
                backend,
                maxContextTokens = WRITER_CONTEXT,
                maxOutputTokens = WRITER_WORDS * TOKENS_PER_WORD,
            )
        val label = "model=${model.id} backend=$backend"
        return try {
            val loadStart = System.nanoTime()
            engine.load(model, config)
            val loadMillis = (System.nanoTime() - loadStart) / NANOS_PER_MILLI
            val stats = ArrayList<InferenceStats>()
            var supported = 0
            repeat(runs) {
                for ((task, input) in WRITER_TASKS) {
                    val prompt =
                        InferencePrompt(
                            instructions.of(task, WRITER_LANGUAGE, WRITER_WORDS),
                            emptyList(),
                            input,
                        )
                    val text = StringBuilder()
                    engine.generate(prompt).collect { event ->
                        when (event) {
                            is InferenceEvent.Chunk -> text.append(event.text)
                            is InferenceEvent.Done -> stats += event.stats
                        }
                    }
                    if (sourceCheck.unsupported(text.toString(), input) == null) supported++
                }
            }
            val firstWord =
                stats
                    .mapNotNull { s -> s.timeToFirstChunkMillis?.let { it + (s.setupMillis ?: 0) } }
                    .sorted()
            val decode = stats.mapNotNull { it.decodeTokensPerSecond }.sorted()
            "$label loadMs=$loadMillis firstLoad=${model.id !in warmed} " +
                "firstWordMs p50=${firstWord.median()} max=${firstWord.lastOrNull()} " +
                "decodeTokPerSec p50=${"%.1f".format(decode.medianDouble())} " +
                "sourceCheck=$supported/${stats.size} thermal=${thermal()}"
        } catch (e: InferenceException) {
            "$label failed=${e.message}"
        } finally {
            warmed += model.id
            engine.unload()
        }
    }

    private fun modelFiles(): List<LocalModel> {
        val directory = File(arguments.getString(ARG_DIR) ?: DEFAULT_DIR)
        val files =
            directory
                .listFiles()
                .orEmpty()
                .filter { ModelFormat.forFileName(it.name) != null }
                .sortedBy { it.length() }
        assumeTrue("No .litertlm files in $directory", files.isNotEmpty())
        return files.map { file ->
            LocalModel(
                file.name,
                file.nameWithoutExtension,
                file.absolutePath,
                file.length(),
                ModelFormat.LITERT_LM,
            )
        }
    }

    private fun backends(): List<ComputeBackend> =
        (arguments.getString(ARG_BACKENDS) ?: "cpu,gpu").split(',').map {
            ComputeBackend.valueOf(it.trim().uppercase())
        }

    private suspend fun measure(model: LocalModel, config: InferenceConfig, runs: Int): String {
        val engine =
            LiteRtInferenceEngine(context.cacheDir.path, context.applicationInfo.nativeLibraryDir)
        val label =
            "model=${model.id} sizeMb=${model.sizeBytes / BYTES_PER_MB} backend=${config.backend} " +
                "threads=${config.cpuThreads ?: "default"} mtp=${config.speculativeDecoding}"
        val pssBefore = pssMb()
        return try {
            val loadStart = System.nanoTime()
            engine.load(model, config)
            val loadMillis = (System.nanoTime() - loadStart) / NANOS_PER_MILLI
            val pssLoaded = pssMb()
            engine.generate(InferencePrompt(null, emptyList(), WARM_UP)).toList()
            val fresh = sample(engine, runs, prepared = false)
            val prepared = sample(engine, runs, prepared = true)
            "$label loadMs=$loadMillis firstLoad=${model.id !in warmed} " +
                "fresh[${fresh.summary()}] prepared[${prepared.summary()}] " +
                "pssBeforeMb=$pssBefore pssLoadedMb=$pssLoaded pssAfterMb=${pssMb()} thermal=${thermal()}"
        } catch (e: InferenceException) {
            "$label failed=${e.message}"
        } finally {
            warmed += model.id
            engine.unload()
        }
    }

    private suspend fun sample(
        engine: LiteRtInferenceEngine,
        runs: Int,
        prepared: Boolean,
    ): List<InferenceStats> =
        (1..runs).flatMap {
            PROMPTS.map { text ->
                if (prepared) engine.prepare(null, emptyList())
                engine
                    .generate(InferencePrompt(null, emptyList(), text))
                    .toList()
                    .filterIsInstance<InferenceEvent.Done>()
                    .single()
                    .stats
            }
        }

    private fun List<InferenceStats>.summary(): String {
        val setup = mapNotNull { it.setupMillis }.sorted()
        val ttft = mapNotNull { it.timeToFirstChunkMillis }.sorted()
        val total = mapNotNull { s ->
            s.timeToFirstChunkMillis?.let { it + (s.setupMillis ?: 0) }
        }
            .sorted()
        val prefill = mapNotNull { it.prefillTokensPerSecond }.sorted()
        val decode = mapNotNull { it.decodeTokensPerSecond }.sorted()
        return "setupMs=${setup.median()} firstWordAfterSetupMs=${ttft.median()} firstWordTotalMs=${total.median()} " +
            "promptTokens=${mapNotNull { it.promptTokens }.sorted().median()} " +
            "prefillTokPerSec=${"%.0f".format(prefill.medianDouble())} decodeTokPerSec=${"%.1f".format(decode.medianDouble())} " +
            "n=$size"
    }

    private fun report(key: String, line: String) {
        instrumentation.sendStatus(0, Bundle().apply { putString(key, line) })
    }

    private fun deviceLine(): String {
        val memory =
            ActivityManager.MemoryInfo().also {
                context.getSystemService(ActivityManager::class.java).getMemoryInfo(it)
            }
        val soc =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}"
            else Build.HARDWARE
        return "model=${Build.MODEL} soc=$soc sdk=${Build.VERSION.SDK_INT} ramMb=${memory.totalMem / BYTES_PER_MB}"
    }

    private fun pssMb(): Long = Debug.getPss() / KB_PER_MB

    private fun thermal(): Int =
        context.getSystemService(PowerManager::class.java).currentThermalStatus

    private fun <T> List<T>.median(): T? = if (isEmpty()) null else this[size / 2]

    private fun List<Double>.medianDouble(): Double = median() ?: Double.NaN

    private companion object {
        val warmed = mutableSetOf<String>()
        const val ARG_DIR = "dir"
        const val ARG_BACKENDS = "backends"
        const val ARG_RUNS = "runs"
        const val ARG_MTP = "mtp"
        const val ARG_THREADS = "threads"
        const val DEFAULT_DIR = "/data/local/tmp/veya-models"
        const val DEFAULT_RUNS = 3
        const val MAX_OUTPUT = 128
        const val BYTES_PER_MB = 1_048_576L
        const val KB_PER_MB = 1_024L
        const val NANOS_PER_MILLI = 1_000_000L
        const val WARM_UP = "Say hello."
        const val WRITER_CONTEXT = 4_096
        const val WRITER_WORDS = 60
        const val TOKENS_PER_WORD = 2
        const val WRITER_LANGUAGE = "en"
        val WRITER_TASKS =
            listOf(
                Writer.Task.SUMMARIZE to
                    "The library will close early on Friday for the staff meeting and open " +
                        "again on Monday at nine. Books due over the weekend can be returned on " +
                        "Monday without a fine, and the book drop by the main door stays open " +
                        "the whole time.",
                Writer.Task.REPLY to "Dinner at 7 at Luigi's? Sam is coming too.",
                Writer.Task.DRAFT_EMAIL to "Alex\nthe budget review moved to Thursday at 3 pm",
            )
        val PROMPTS =
            listOf(
                "In one sentence, what does a phone's flashlight do?",
                "Give me three short tips for saving battery on a phone.",
            )
    }
}
