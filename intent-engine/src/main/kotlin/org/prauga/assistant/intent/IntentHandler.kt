// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

interface IntentHandler {
    val descriptor: IntentDescriptor

    fun match(utterance: Utterance): IntentMatch?

    suspend fun execute(match: IntentMatch): IntentOutcome

    /**
     * How close [utterance] comes to this intent when nothing matched, from 0 (unrelated) to 1 (all
     * its key words present); used only to suggest what the user may have meant.
     */
    fun closeness(utterance: Utterance): Float = 0f

    /**
     * What this intent would do with [text] the user shared from another app, or null when it has
     * nothing to offer for it. The match's confidence orders the offers; details it leaves out are
     * asked for once the user picks it.
     */
    fun share(text: String): IntentMatch? = null

    /**
     * A detail [match] still needs that only this match knows of (such as an app action's own
     * slot), asked for like a required parameter; null when nothing is missing.
     */
    fun missing(match: IntentMatch): IntentParameter? = null

    /**
     * True when this intent's parsers read every detail of [match]; asked when a follow-up ("make
     * it 15") puts a new value in one of them. Details no parser checks read anything.
     */
    fun reads(match: IntentMatch): Boolean = true

    /**
     * Whether the user lets [match] run at all. Asked of what Veya guessed, learned or suggests,
     * which may be older than the user's choice; one that may not run is not offered either.
     */
    fun allowed(match: IntentMatch): Boolean = true

    /** What to call [match] when offering it as a choice; the intent's own name by default. */
    fun label(match: IntentMatch): String = descriptor.displayName

    /**
     * Every action this intent stands for, listed when the user shows Veya what a request meant. By
     * default that is the intent itself, with no details.
     */
    fun teachable(): List<IntentMatch> = listOf(IntentMatch(descriptor.id, 1f))
}

/**
 * A [habit] is an action worth learning when the user runs it; small talk and open questions are
 * not, so they are never suggested back.
 */
data class IntentDescriptor(
    val id: String,
    val displayName: String,
    val parameters: List<IntentParameter> = emptyList(),
    val requiredPermissions: Set<String> = emptySet(),
    val minSdk: Int = 1,
    val maxSdk: Int? = null,
    val habit: Boolean = true,
) {
    fun supports(sdkInt: Int): Boolean = sdkInt >= minSdk && (maxSdk == null || sdkInt <= maxSdk)
}

/**
 * A detail an intent needs; [question] is what to ask the user when it is missing. A [verbatim]
 * detail, like the words of a message, takes the answer as it is, even when it reads like a
 * request.
 */
data class IntentParameter(
    val name: String,
    val required: Boolean,
    val question: String? = null,
    val verbatim: Boolean = false,
    /** Answers to offer with the question; anything else may still be typed. */
    val choices: List<String> = emptyList(),
)

data class IntentMatch(
    val intentId: String,
    val confidence: Float,
    val entities: Map<String, String> = emptyMap(),
) {
    init {
        require(confidence in 0f..1f) { "Confidence must be between 0 and 1" }
    }
}

sealed interface IntentOutcome {
    /** [next] is what the user may do about it, such as open or undo it; never asked about. */
    data class Reply(val text: String, val next: List<IntentOption> = emptyList()) : IntentOutcome

    data class Failed(val text: String) : IntentOutcome

    /** Without [text], the [question] is all there is to say. */
    data class Choices(val text: String, val question: String, val options: List<IntentOption>) :
        IntentOutcome
}

/** Something the user can pick: running [intentId] with [entities], shown as [label]. */
data class IntentOption(val label: String, val intentId: String, val entities: Map<String, String>)
