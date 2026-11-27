// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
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
    fun keepsTheImportProgressAndOutcome() {
        val state =
            modelState(emptyList(), EngineState.Unloaded, null, true, ImportResult.AlreadyExists)
        assertTrue(state.importing)
        assertEquals(ImportResult.AlreadyExists, state.outcome)
    }
}
