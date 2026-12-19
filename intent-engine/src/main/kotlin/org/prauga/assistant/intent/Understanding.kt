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

    /**
     * The user picked [intentId] for [utterance] after Veya asked or had no answer: a correction to
     * remember. [fixed] holds the entities that name the action itself (which app, which of its
     * actions), never values read from the request.
     */
    fun learn(utterance: Utterance, intentId: String, fixed: Map<String, String>) = Unit

    /** Whether [utterance], which nothing matched, reads as conversation rather than a command. */
    fun converses(utterance: Utterance): Boolean = false

    /**
     * Whether [later], said soon after Veya guessed [guessed] for [earlier], says [earlier] again
     * in other words and means [meant] instead: so the guess was wrong, and [earlier] meant
     * [meant].
     */
    fun rephrases(earlier: Utterance, guessed: String, later: Utterance, meant: String): Boolean =
        false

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

    /**
     * Two or more intents fit about equally well: let the user pick, best first. With [confirm],
     * ask even when only one option is left: a guess learned from the user that may change or send
     * something.
     */
    data class Ask(val options: List<Act>, val confirm: Boolean = false) : Verdict

    /** Nothing fits well enough: do nothing, as without a model. */
    data object Abstain : Verdict
}
