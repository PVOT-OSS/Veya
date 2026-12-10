// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

/**
 * How to read the model's answers, from its `labels.json`: the BIO [tags] of its slot tagger and
 * the [calibration] fitted on validation data.
 */
class Labels(
    val contract: String,
    val tags: List<String>,
    val calibration: Calibration,
    /** At or above this `needs_writer` probability, a request nothing fits goes to the writer. */
    val needsWriterThreshold: Float = NEVER,
) {
    companion object {
        /** Contract versions this runtime reads (Veya-model `docs/contract.md`). */
        val ACCEPTED_CONTRACTS = setOf("0.4", "0.5")

        /** A threshold no probability reaches: without one, nothing goes to the writer. */
        const val NEVER = 2f

        fun fromJson(text: String): Labels {
            val root = Json.obj(Json.parse(text), "labels")
            val contract = Json.string(root["contract"], "contract")
            require(contract in ACCEPTED_CONTRACTS) { "Unsupported model contract $contract" }
            val calibration = Json.obj(root["calibration"], "calibration")
            fun number(name: String) = Json.number(calibration[name], name).toFloat()
            return Labels(
                contract = contract,
                tags = Json.list(root["tags"], "tags").map { Json.string(it, "tag") },
                calibration =
                    Calibration(
                        temperature = number("temperature"),
                        noneScore = number("none_score"),
                        abstainThreshold = number("abstain_threshold"),
                        clarifyMargin = number("clarify_margin"),
                    ),
                needsWriterThreshold =
                    root["needs_writer_threshold"]?.let {
                        Json.number(it, "needs_writer_threshold").toFloat()
                    } ?: NEVER,
            )
        }
    }
}

/**
 * Scores are dot products, plus [noneScore] for doing nothing, divided by [temperature], then a
 * softmax. Abstain when `none` wins or the best probability is below [abstainThreshold]; ask when
 * the best two actions are less than [clarifyMargin] apart; act otherwise.
 */
data class Calibration(
    val temperature: Float,
    val noneScore: Float,
    val abstainThreshold: Float,
    val clarifyMargin: Float,
) {
    init {
        require(temperature > 0f) { "Temperature must be positive" }
    }
}

/**
 * Something the model can pick: running [intentId] with [fixed] entities and whichever of [slots]
 * it finds in the request.
 */
data class ModelAction(
    val intentId: String,
    val slots: Set<String>,
    val fixed: Map<String, String> = emptyMap(),
)

/** An action whose card the model embeds on the phone, such as one a connected app declares. */
data class AppCard(val action: ModelAction, val text: String)

/** The built-in cards and their precomputed embeddings, from the model's `actions.json`. */
internal object BuiltInCards {
    fun fromJson(text: String, dimension: Int): List<Pair<ModelAction, FloatArray>> =
        Json.list(Json.parse(text), "actions").map { entry ->
            val card = Json.obj(entry, "action")
            val values = Json.list(card["embedding"], "embedding")
            require(values.size == dimension) { "Embedding size ${values.size}, not $dimension" }
            val slots =
                Json.list(card["slots"], "slots").map {
                    Json.string(Json.obj(it, "slot")["name"], "slot name")
                }
            ModelAction(Json.string(card["action"], "action id"), slots.toSet()) to
                FloatArray(dimension) { Json.number(values[it], "value").toFloat() }
        }
}
