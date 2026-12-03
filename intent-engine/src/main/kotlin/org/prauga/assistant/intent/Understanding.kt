// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

/**
 * A second opinion for requests no phrase rule matched, such as Veya's own understanding model. It
 * only names an intent and the words that fill its details; the intent's handler still reads those
 * words with its own parsers before anything runs.
 */
fun interface Understanding {
    fun understand(utterance: Utterance): Verdict

    companion object {
        /** Never has an opinion: Veya without a model. */
        val NONE = Understanding { Verdict.Abstain }
    }
}

sealed interface Verdict {
    /** Run [intentId] with [entities], read from the request; [confidence] in 0..1. */
    data class Act(
        val intentId: String,
        val confidence: Float,
        val entities: Map<String, String> = emptyMap(),
    ) : Verdict

    /** Two or more intents fit about equally well: let the user pick, best first. */
    data class Ask(val options: List<Act>) : Verdict

    /** Nothing fits well enough: do nothing, as without a model. */
    data object Abstain : Verdict
}
