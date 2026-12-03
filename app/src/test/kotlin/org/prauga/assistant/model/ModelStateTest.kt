// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prauga.assistant.inference.api.ComputeBackend
import org.prauga.assistant.inference.api.EngineState
import org.prauga.assistant.inference.api.ImportResult
import org.prauga.assistant.inference.api.InferenceConfig
import org.prauga.assistant.inference.api.LocalModel
import org.prauga.assistant.inference.api.ModelFormat

class ModelStateTest {
    private val gemma = model("gemma")
    private val qwen = model("qwen")
    private val config = InferenceConfig()

    private fun model(name: String) =
        LocalModel("$name.litertlm", name, "/models/$name.litertlm", 1_000, ModelFormat.LITERT_LM)

    @Test
    fun showsNothingWithoutModels() {
        val state = modelState(emptyList(), EngineState.Unloaded, null, false, null)
        assertTrue(state.models.isEmpty())
    }

    @Test
    fun theFirstModelIsTheOneInUse() {
        val rows = modelState(listOf(gemma, qwen), EngineState.Unloaded, null, false, null).models
        assertEquals(listOf(true, false), rows.map { it.inUse })
        assertEquals(listOf("gemma", "qwen"), rows.map { it.name })
        assertEquals(1_000L, rows.first().sizeBytes)
    }

    @Test
    fun showsWhetherEachModelIsLoaded() {
        fun status(engine: EngineState, failed: LocalModel? = null) =
            modelState(listOf(gemma, qwen), engine, failed, false, null).models.map { it.status }
        assertEquals(
            listOf(ModelStatus.NOT_LOADED, ModelStatus.NOT_LOADED),
            status(EngineState.Unloaded),
        )
        assertEquals(
            listOf(ModelStatus.LOADING, ModelStatus.NOT_LOADED),
            status(EngineState.Loading(gemma, config)),
        )
        assertEquals(
            listOf(ModelStatus.LOADED, ModelStatus.NOT_LOADED),
            status(EngineState.Ready(gemma, config, 10)),
        )
        assertEquals(
            listOf(ModelStatus.FAILED, ModelStatus.NOT_LOADED),
            status(EngineState.Unloaded, failed = gemma),
        )
    }

    @Test
    fun showsWhereTheModelRunsAndWhenTheGpuCouldNot() {
        fun rows(engine: EngineState, onCpuInstead: Set<String> = emptySet()) =
            modelState(listOf(gemma, qwen), engine, null, false, null, onCpuInstead = onCpuInstead)
                .models
        val gpu = InferenceConfig(backend = ComputeBackend.GPU)
        val cpu = InferenceConfig(backend = ComputeBackend.CPU)
        assertEquals(listOf(null, null), rows(EngineState.Unloaded).map { it.backend })
        assertEquals(
            listOf(ComputeBackend.GPU, null),
            rows(EngineState.Loading(gemma, gpu)).map { it.backend },
        )
        assertEquals(
            listOf(ComputeBackend.CPU, null),
            rows(EngineState.Ready(gemma, cpu, 10)).map { it.backend },
        )
        assertEquals(
            listOf(true, false),
            rows(EngineState.Ready(gemma, cpu, 10), setOf(gemma.id)).map { it.onCpuInstead },
        )
    }

    @Test
    fun keepsTheImportProgressAndOutcome() {
        val state =
            modelState(emptyList(), EngineState.Unloaded, null, true, ImportResult.AlreadyExists)
        assertTrue(state.importing)
        assertEquals(ImportResult.AlreadyExists, state.outcome)
    }

    @Test
    fun countsTheTextsVeyaThrewAway() {
        val state = modelState(listOf(gemma), EngineState.Unloaded, null, false, null, rejected = 3)
        assertEquals(3, state.rejected)
    }
}
