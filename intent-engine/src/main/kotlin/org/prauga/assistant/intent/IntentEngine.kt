// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

class IntentEngine(
    handlers: List<IntentHandler>,
    private val gate: PlatformGate,
    private val fillers: Utterance.Fillers = Utterance.Fillers.NONE,
    private val acceptThreshold: Float = DEFAULT_ACCEPT_THRESHOLD,
    private val ambiguityMargin: Float = DEFAULT_AMBIGUITY_MARGIN,
    private val understanding: Understanding = Understanding.NONE,
) {
    private val handlers: List<IntentHandler> = handlers.filter {
        it.descriptor.supports(gate.sdkInt)
    }

    init {
        val ids = handlers.map { it.descriptor.id }
        require(ids.size == ids.toSet().size) { "Intent ids must be unique" }
    }

    val registered: List<IntentDescriptor>
        get() = handlers.map { it.descriptor }

    /**
     * The phrase rules' answer for [text]; when none matches and [consult] is set, what
     * [understanding] makes of it.
     */
    fun resolve(text: String, consult: Boolean = true): Resolution {
        val utterance = Utterance(text, fillers)
        if (utterance.normalized.isEmpty()) return Resolution.NoMatch
        val ruled = byRules(utterance)
        if (ruled != Resolution.NoMatch || !consult) return ruled
        return when (val verdict = understanding.understand(utterance)) {
            is Verdict.Act -> candidate(verdict)?.let(::check) ?: Resolution.NoMatch
            is Verdict.Ask -> {
                val options = verdict.options.mapNotNull(::candidate)
                when (options.size) {
                    0 -> Resolution.NoMatch
                    1 ->
                        if (verdict.confirm) Resolution.Ambiguous(options)
                        else check(options.first())
                    else -> Resolution.Ambiguous(options)
                }
            }
            Verdict.Abstain -> Resolution.NoMatch
        }
    }

    private fun byRules(utterance: Utterance): Resolution {
        val candidates =
            handlers
                .mapNotNull { handler -> handler.match(utterance)?.let { Candidate(handler, it) } }
                .filter { it.match.confidence >= acceptThreshold }
                .sortedByDescending { it.match.confidence }
        val top = candidates.firstOrNull() ?: return Resolution.NoMatch
        val close = candidates.filter {
            top.match.confidence - it.match.confidence < ambiguityMargin
        }
        if (close.size > 1) return Resolution.Ambiguous(close)
        return check(top)
    }

    /**
     * The user picked [intentId] with [entities] for [text] after Veya asked or had no answer: tell
     * [understanding], with only the entities that name the action (their names start with
     * [ACTION_ENTITY]), never the values read from this one request.
     */
    fun learn(text: String, intentId: String, entities: Map<String, String>) {
        val utterance = Utterance(text, fillers)
        if (utterance.normalized.isEmpty()) return
        if (handlers.none { it.descriptor.id == intentId }) return
        understanding.learn(
            utterance,
            intentId,
            entities.filterKeys { it.startsWith(ACTION_ENTITY) },
        )
    }

    /** Up to [limit] intents [text] comes close to, closest first; for when nothing matched. */
    fun suggest(text: String, limit: Int = SUGGESTIONS): List<Candidate> {
        val utterance = Utterance(text, fillers)
        if (utterance.normalized.isEmpty()) return emptyList()
        return handlers
            .mapNotNull { handler ->
                handler.closeness(utterance).takeIf { it >= MIN_CLOSENESS }?.let { handler to it }
            }
            .sortedByDescending { it.second }
            .take(limit)
            .map { (handler, score) ->
                Candidate(handler, IntentMatch(handler.descriptor.id, score))
            }
    }

    /** Every action the user can pick to show Veya what a request meant, in no particular order. */
    fun everything(): List<Candidate> = handlers.flatMap { handler ->
        handler.teachable().map { Candidate(handler, it) }
    }

    /** The intents that can take [text] shared from another app, most fitting first. */
    fun offers(text: String): List<Candidate> {
        if (text.isBlank()) return emptyList()
        return handlers
            .mapNotNull { handler -> handler.share(text)?.let { Candidate(handler, it) } }
            .sortedByDescending { it.match.confidence }
    }

    private fun candidate(act: Verdict.Act): Candidate? =
        handlers
            .firstOrNull { it.descriptor.id == act.intentId }
            ?.let {
                Candidate(
                    it,
                    IntentMatch(act.intentId, act.confidence.coerceIn(0f, 1f), act.entities),
                )
            }

    fun resolve(intentId: String, entities: Map<String, String>): Resolution {
        val handler =
            handlers.firstOrNull { it.descriptor.id == intentId } ?: return Resolution.NoMatch
        return check(Candidate(handler, IntentMatch(intentId, 1f, entities)))
    }

    private fun check(candidate: Candidate): Resolution {
        val descriptor = candidate.handler.descriptor
        val missingParameter =
            descriptor.parameters.firstOrNull {
                it.required && candidate.match.entities[it.name].isNullOrBlank()
            } ?: candidate.handler.missing(candidate.match)
        if (missingParameter != null)
            return Resolution.MissingParameter(candidate, missingParameter)
        val missingPermissions = descriptor.requiredPermissions.filterNot(gate::isGranted).toSet()
        if (missingPermissions.isNotEmpty())
            return Resolution.NeedsPermission(candidate, missingPermissions)
        return Resolution.Matched(candidate)
    }

    companion object {
        const val DEFAULT_ACCEPT_THRESHOLD = 0.6f
        const val DEFAULT_AMBIGUITY_MARGIN = 0.1f
        const val SUGGESTIONS = 3
        const val MIN_CLOSENESS = 0.5f

        /** Starts the names of entities that say which action runs, such as an app's own. */
        const val ACTION_ENTITY = "@"
    }
}

data class Candidate(val handler: IntentHandler, val match: IntentMatch)

sealed interface Resolution {
    data class Matched(val candidate: Candidate) : Resolution

    data class Ambiguous(val candidates: List<Candidate>) : Resolution

    data class NeedsPermission(val candidate: Candidate, val permissions: Set<String>) : Resolution

    data class MissingParameter(val candidate: Candidate, val parameter: IntentParameter) :
        Resolution

    data object NoMatch : Resolution
}
