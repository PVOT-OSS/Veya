// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

class IntentEngine(
    handlers: List<IntentHandler>,
    private val gate: PlatformGate,
    internal val fillers: Utterance.Fillers = Utterance.Fillers.NONE,
    private val acceptThreshold: Float = DEFAULT_ACCEPT_THRESHOLD,
    private val ambiguityMargin: Float = DEFAULT_AMBIGUITY_MARGIN,
    internal val understanding: Understanding = Understanding.NONE,
    private val followUps: FollowUps = FollowUps.NONE,
    private val conversation: ConversationCues = ConversationCues.NONE,
    private val rejections: Rejections = Rejections.NONE,
    internal val joiners: Joiners = Joiners.NONE,
    /** What a detail naming something in the user's data names ("the place Sam sent"). */
    val references: References = References.NONE,
) {
    internal val handlers: List<IntentHandler> = handlers.filter {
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
            is Verdict.Act ->
                candidate(verdict)?.let { check(it, guessed = true) } ?: Resolution.NoMatch
            is Verdict.Ask -> {
                val options = verdict.options.mapNotNull(::candidate)
                when (options.size) {
                    0 -> Resolution.NoMatch
                    1 ->
                        if (verdict.confirm) Resolution.Ambiguous(options)
                        else check(options.first(), guessed = true)
                    else -> Resolution.Ambiguous(options)
                }
            }
            Verdict.Abstain -> Resolution.NoMatch
        }
    }

    /**
     * [text] said just after [last] ran. A follow-up ("make it 15", "no, dad") runs [last] again
     * with the new value in the one detail whose parser reads it, or asks which when several do. A
     * value that is a request of its own runs that; when no detail reads the value, [text] is read
     * on its own, and failing that Veya asks for the detail again.
     */
    fun follow(text: String, last: IntentMatch): Resolution {
        val said = followUps.read(Utterance(text, fillers)) ?: return resolve(text)
        val own = resolve(said.value, consult = false)
        if (own != Resolution.NoMatch) return own
        val handler =
            handlers.firstOrNull { it.descriptor.id == last.intentId } ?: return resolve(text)
        val parameters = handler.descriptor.parameters
        val known =
            (parameters.map { it.name } +
                    last.entities.keys.filterNot { it.startsWith(ACTION_ENTITY) })
                .distinct()
        // Free text such as a message reads anything, so only a follow-up that names it fills it.
        val verbatim = parameters.filter { it.verbatim }.map { it.name }.toSet()
        val slots =
            said.slot?.let { listOfNotNull(it.takeIf(known::contains)) } ?: (known - verbatim)
        val fits = slots.mapNotNull { slot ->
            val previous = last.entities[slot]
            listOfNotNull(said.value, previous?.let { followUps.renumber(it, said.value) })
                .firstNotNullOfOrNull { value ->
                    IntentMatch(last.intentId, 1f, last.entities + (slot to value))
                        .takeIf(handler::reads)
                }
        }
        return when (fits.size) {
            0 ->
                resolve(text).takeUnless { it == Resolution.NoMatch } ?: again(handler, last, slots)
            1 -> check(Candidate(handler, fits.single()))
            else -> Resolution.Ambiguous(fits.map { Candidate(handler, it) })
        }
    }

    private fun again(handler: IntentHandler, last: IntentMatch, slots: List<String>): Resolution {
        val parameter =
            handler.descriptor.parameters.firstOrNull { it.name in slots && it.question != null }
                ?: return Resolution.NoMatch
        return Resolution.MissingParameter(
            Candidate(handler, last.copy(entities = last.entities - parameter.name)),
            parameter,
        )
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

    /**
     * Whether [text], which nothing matched, reads as conversation rather than a command Veya
     * missed: by the lexicon's cues, else by [understanding].
     */
    fun converses(text: String): Boolean {
        val utterance = Utterance(text, fillers)
        if (utterance.normalized.isEmpty()) return false
        return conversation.heard(utterance) || understanding.converses(utterance)
    }

    /**
     * How [text] takes back the action Veya just ran, by the lexicon's phrases: it isn't what the
     * user meant ("no", "that's wrong") or they call it off ("cancel", "never mind"); null when it
     * doesn't.
     */
    fun rejects(text: String): Rejection? {
        val utterance = Utterance(text, fillers)
        return if (utterance.normalized.isEmpty()) null else rejections.heard(utterance)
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

    /**
     * What [intentId]'s handler calls it with [entities], or null when no habit-worthy handler is
     * registered for it any more.
     */
    fun label(intentId: String, entities: Map<String, String>): String? =
        handlers
            .firstOrNull { it.descriptor.id == intentId && it.descriptor.habit }
            ?.label(IntentMatch(intentId, 1f, entities))

    private fun candidate(act: Verdict.Act): Candidate? =
        handlers
            .firstOrNull { it.descriptor.id == act.intentId }
            ?.let {
                Candidate(
                    it,
                    IntentMatch(act.intentId, act.confidence.coerceIn(0f, 1f), act.entities),
                )
            }
            ?.takeIf { it.handler.allowed(it.match) }

    fun resolve(intentId: String, entities: Map<String, String>): Resolution {
        val handler =
            handlers.firstOrNull { it.descriptor.id == intentId } ?: return Resolution.NoMatch
        return check(Candidate(handler, IntentMatch(intentId, 1f, entities)))
    }

    private fun check(candidate: Candidate, guessed: Boolean = false): Resolution {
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
        return Resolution.Matched(candidate, guessed)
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

/** Whether the user lets [intentId] run with [entities]; see [IntentHandler.allowed]. */
fun IntentEngine.allows(intentId: String, entities: Map<String, String>): Boolean =
    handlers
        .firstOrNull { it.descriptor.id == intentId }
        ?.allowed(IntentMatch(intentId, 1f, entities)) == true

data class Candidate(val handler: IntentHandler, val match: IntentMatch)

sealed interface Resolution {
    /**
     * [candidate] runs as it is. [guessed] when the understanding model or a correction chose it,
     * rather than a phrase rule or the user's own pick.
     */
    data class Matched(val candidate: Candidate, val guessed: Boolean = false) : Resolution

    data class Ambiguous(val candidates: List<Candidate>) : Resolution

    data class NeedsPermission(val candidate: Candidate, val permissions: Set<String>) : Resolution

    data class MissingParameter(val candidate: Candidate, val parameter: IntentParameter) :
        Resolution

    data object NoMatch : Resolution
}
