// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.model

import org.prauga.assistant.inference.api.ComputeBackend
import org.prauga.assistant.inference.api.EngineState
import org.prauga.assistant.inference.api.ImportResult
import org.prauga.assistant.inference.api.LocalModel

data class ModelUiState(
    val models: List<ModelRow> = emptyList(),
    val importing: Boolean = false,
    val outcome: ImportResult? = null,
    val check: ModelCheck = ModelCheck.Idle,
    /** Texts the model wrote that Veya threw away for stating something not in their source. */
    val rejected: Int = 0,
)

sealed interface ModelCheck {
    data object Idle : ModelCheck

    data object Writing : ModelCheck

    data class Written(val text: String, val millis: Long) : ModelCheck

    data object Empty : ModelCheck

    data object Rejected : ModelCheck
}

data class ModelRow(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val status: ModelStatus,
    /** Veya writes with the first model; any others wait until it is removed. */
    val inUse: Boolean,
    /** Where the model is loading or loaded; null when it isn't. */
    val backend: ComputeBackend? = null,
    /** The GPU couldn't run this model, so it runs on the CPU. */
    val onCpuInstead: Boolean = false,
)

enum class ModelStatus {
    NOT_LOADED,
    LOADING,
    LOADED,
    FAILED,
}

internal fun modelState(
    models: List<LocalModel>,
    engine: EngineState,
    failed: LocalModel?,
    importing: Boolean,
    outcome: ImportResult?,
    check: ModelCheck = ModelCheck.Idle,
    onCpuInstead: Set<String> = emptySet(),
    rejected: Int = 0,
): ModelUiState =
    ModelUiState(
        models =
            models.mapIndexed { index, model ->
                val status =
                    when {
                        model == failed -> ModelStatus.FAILED
                        engine is EngineState.Ready && engine.model == model -> ModelStatus.LOADED
                        engine is EngineState.Loading && engine.model == model ->
                            ModelStatus.LOADING
                        engine is EngineState.Failed && engine.model == model -> ModelStatus.FAILED
                        else -> ModelStatus.NOT_LOADED
                    }
                val backend =
                    when (status) {
                        ModelStatus.LOADING -> (engine as? EngineState.Loading)?.config?.backend
                        ModelStatus.LOADED -> (engine as? EngineState.Ready)?.config?.backend
                        else -> null
                    }
                ModelRow(
                    model.id,
                    model.displayName,
                    model.sizeBytes,
                    status,
                    index == 0,
                    backend,
                    model.id in onCpuInstead,
                )
            },
        importing = importing,
        outcome = outcome,
        check = check,
        rejected = rejected,
    )
