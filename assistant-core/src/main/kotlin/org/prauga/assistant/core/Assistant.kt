// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.core

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import org.prauga.assistant.intent.Candidate
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOption
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.Rejection
import org.prauga.assistant.intent.Resolution
import org.prauga.assistant.intent.doubt
import org.prauga.assistant.intent.rephrases
import org.prauga.assistant.intent.split

class Assistant(
    private val engines: () -> IntentEngine,
    private val store: ConversationStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val nanoTime: () -> Long = System::nanoTime,
    private val allows: (intentId: String) -> Boolean = { true },
    private val log: ActionLog = ActionLog.NONE,
    private val order: ChoiceOrder = ChoiceOrder.NONE,
    /**
     * What answers a request nothing matched that reads as conversation, such as the writer when
     * one is ready; null to answer it warmly instead.
     */
    private val chat: (request: String) -> IntentMatch? = { null },
) {
    constructor(
        engine: IntentEngine,
        store: ConversationStore,
        clock: () -> Long = System::currentTimeMillis,
        nanoTime: () -> Long = System::nanoTime,
        allows: (intentId: String) -> Boolean = { true },
        log: ActionLog = ActionLog.NONE,
        order: ChoiceOrder = ChoiceOrder.NONE,
        chat: (request: String) -> IntentMatch? = { null },
    ) : this({ engine }, store, clock, nanoTime, allows, log, order, chat)

    /**
     * Per conversation, the request Veya last answered with choices of what it may have meant, and
     * those choices: picking one of them is a correction Veya learns from.
     */
    private val corrections = ConcurrentHashMap<String, Correctable>()

    /**
     * Per conversation, the action Veya last ran and when, so a follow-up ("make it 15") can change
     * it. Kept in memory only.
     */
    private val last = ConcurrentHashMap<String, Ran>()

    /**
     * The conversation opened over another app and what that app showed. Only the latest is kept,
     * in memory: the screen is never stored.
     */
    @Volatile private var screen: Pair<String, String>? = null

    /**
     * Starts a conversation titled [title] over an app that showed [text], and offers what Veya can
     * do with it. Details a later request leaves out are read from [text] the way shared text is.
     */
    fun screen(title: String, text: String): Flow<AssistantEvent> = flow {
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { "Nothing on screen" }
        val id = store.startConversation(title.take(TITLE_LENGTH), clock())
        screen = id to trimmed
        emit(AssistantEvent.TurnStarted(id))
        emit(AssistantEvent.Offer(order.reorder(engines().offers(trimmed).map { it.toChoice() })))
    }

    fun submit(conversationId: String?, text: String): Flow<AssistantEvent> = flow {
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { "Nothing to submit" }
        val started = nanoTime()
        val id = conversationId ?: store.startConversation(trimmed.take(TITLE_LENGTH), clock())
        corrections.remove(id)
        emit(AssistantEvent.TurnStarted(id))
        store.append(id, StoredMessage(MessageKind.USER, trimmed, clock()))
        val engine = engines()
        val previous = last[id]?.takeIf { clock() - it.at <= FOLLOW_UP_MILLIS }
        val guess = previous?.request
        if (guess != null && takeBack(id, previous, guess, engine.rejects(trimmed))) return@flow
        val parts = engine.split(trimmed)
        if (parts != null) {
            parts.forEach { respond(id, it, started) }
            return@flow
        }
        val resolution =
            if (previous == null) engine.resolve(trimmed)
            else engine.follow(trimmed, previous.match)
        if (previous != null && resolution is Resolution.Matched) {
            relearn(engine, previous, trimmed, resolution)
        }
        // Choices between details of the last action teach nothing about what the words mean.
        val refilled =
            resolution is Resolution.Ambiguous &&
                resolution.candidates.all { it.match.intentId == previous?.match?.intentId }
        val read = Referrals.read(engine, trimmed, resolution)
        if (read == null) respond(id, resolution, started, trimmed.takeUnless { refilled })
        else referred(id, read, started)
    }

    /**
     * What a request whose detail names something in the user's data comes to: the value, said with
     * where it came from, then the request run with it; a question when several fit; or that
     * nothing did.
     */
    private suspend fun FlowCollector<AssistantEvent>.referred(
        id: String,
        read: Referrals.Read,
        started: Long,
    ) {
        when (read) {
            is Referrals.Read.Run -> {
                (read.resolution as? Resolution.Matched)?.let {
                    val intentId = it.candidate.match.intentId
                    store.append(
                        id,
                        StoredMessage(MessageKind.REPLY, read.label, clock(), intentId),
                    )
                    val elapsed = (nanoTime() - started) / NANOS_PER_MILLI
                    emit(AssistantEvent.Reply(read.label, intentId, elapsed))
                }
                respond(id, read.resolution, started)
            }
            is Referrals.Read.Ask ->
                emit(AssistantEvent.Clarify(order.reorder(read.choices), read.question))
            is Referrals.Read.Missing -> {
                store.append(
                    id,
                    StoredMessage(MessageKind.FAILURE, read.text, clock(), read.intentId),
                )
                emit(AssistantEvent.ActionFailed(read.text, read.intentId))
            }
        }
    }

    /**
     * Starts a turn with [text] the user shared from another app, kept as their message, and offers
     * what Veya can do with it.
     */
    fun share(conversationId: String?, text: String): Flow<AssistantEvent> = flow {
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { "Nothing to share" }
        val id = conversationId ?: store.startConversation(trimmed.take(TITLE_LENGTH), clock())
        emit(AssistantEvent.TurnStarted(id))
        store.append(id, StoredMessage(MessageKind.USER, trimmed, clock()))
        emit(AssistantEvent.Offer(order.reorder(engines().offers(trimmed).map { it.toChoice() })))
    }

    /**
     * The user's reply to a missing-detail question: fills [parameter] of [choice] with [text],
     * unless [text] is a request of its own, which then wins. A verbatim parameter always takes it.
     */
    fun answer(
        conversationId: String,
        choice: IntentChoice,
        parameter: String,
        text: String,
    ): Flow<AssistantEvent> = flow {
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { "Nothing to answer" }
        val started = nanoTime()
        corrections.remove(conversationId)
        emit(AssistantEvent.TurnStarted(conversationId))
        store.append(conversationId, StoredMessage(MessageKind.USER, trimmed, clock()))
        val engine = engines()
        val verbatim =
            engine.registered
                .firstOrNull { it.id == choice.intentId }
                ?.parameters
                ?.any { it.name == parameter && it.verbatim } == true
        // Only an exact phrase may take over a reply: the model would read "mom" or "at 5" as a
        // request of its own.
        val fresh = if (verbatim) Resolution.NoMatch else engine.resolve(trimmed, consult = false)
        val resolution =
            if (fresh != Resolution.NoMatch) fresh
            else engine.resolve(choice.intentId, choice.entities + (parameter to trimmed))
        respond(conversationId, resolution, started, trimmed)
    }

    /**
     * Runs [choice]. When it is one of the choices Veya offered for a request it had no answer for,
     * or could not decide, Veya learns that the request meant it.
     */
    fun choose(conversationId: String, choice: IntentChoice): Flow<AssistantEvent> = flow {
        val started = nanoTime()
        val engine = engines()
        val offered = corrections.remove(conversationId)
        if (offered != null && offered.choices.any { it.intentId == choice.intentId }) {
            engine.learn(offered.request, choice.intentId, choice.entities)
        }
        emit(AssistantEvent.TurnStarted(conversationId))
        respond(conversationId, engine.resolve(choice.intentId, choice.entities), started)
    }

    /**
     * Runs [choice] the user picked from Veya's suggestions, in a new conversation when
     * [conversationId] is null. Details it lacks are asked for as with any request.
     */
    fun run(conversationId: String?, choice: IntentChoice): Flow<AssistantEvent> = flow {
        val started = nanoTime()
        val id =
            conversationId
                ?: store.startConversation(choice.displayName.take(TITLE_LENGTH), clock())
        corrections.remove(id)
        emit(AssistantEvent.TurnStarted(id))
        store.append(id, StoredMessage(MessageKind.USER, choice.displayName, clock()))
        respond(id, engines().resolve(choice.intentId, choice.entities), started)
    }

    /**
     * Everything Veya can do, as choices; picking one after a request Veya missed or asked about
     * teaches Veya that the request meant it.
     */
    fun everything(conversationId: String): Flow<AssistantEvent> = flow {
        val choices = engines().everything().map { it.toChoice() }.sortedBy { it.displayName }
        corrections[conversationId]?.let {
            corrections[conversationId] = Correctable(it.request, choices)
        }
        emit(AssistantEvent.Clarify(choices))
    }

    private suspend fun FlowCollector<AssistantEvent>.respond(
        conversationId: String,
        resolution: Resolution,
        started: Long,
        asked: String? = null,
    ) {
        when (resolution) {
            is Resolution.Matched ->
                if (allows(resolution.candidate.match.intentId)) {
                    val request = asked.takeIf { resolution.guessed }
                    execute(conversationId, resolution.candidate, started, request)
                } else {
                    emit(AssistantEvent.NeedsUnlock(resolution.candidate.toChoice()))
                }
            is Resolution.Ambiguous -> {
                val choices = order.reorder(resolution.candidates.map { it.toChoice() })
                if (asked != null) corrections[conversationId] = Correctable(asked, choices)
                emit(AssistantEvent.Clarify(choices, more = asked != null))
            }
            is Resolution.NeedsPermission ->
                emit(
                    if (allows(resolution.candidate.match.intentId)) {
                        AssistantEvent.NeedsPermission(
                            resolution.candidate.toChoice(),
                            resolution.permissions,
                        )
                    } else {
                        AssistantEvent.NeedsUnlock(resolution.candidate.toChoice())
                    },
                )
            is Resolution.MissingParameter -> {
                val filled = fromScreen(conversationId, resolution.candidate)
                if (filled != null) {
                    respond(conversationId, filled, started)
                } else {
                    emit(
                        AssistantEvent.MissingDetail(
                            resolution.candidate.toChoice(),
                            resolution.parameter,
                        ),
                    )
                }
            }
            Resolution.NoMatch -> missed(conversationId, started, asked)
        }
    }

    /**
     * Nothing matched [asked]. A request that reads as conversation, and comes close to nothing
     * Veya does, goes to [chat] or gets a warm reply; anything else is a command Veya missed, with
     * the intents it comes close to.
     */
    private suspend fun FlowCollector<AssistantEvent>.missed(
        conversationId: String,
        started: Long,
        asked: String?,
    ) {
        val engine = engines()
        val choices = asked?.let {
            order.reorder(engine.suggest(it).map { candidate -> candidate.toChoice() })
        }
        if (asked != null && choices.isNullOrEmpty() && engine.converses(asked)) {
            val answer = chat(asked)?.let { engine.resolve(it.intentId, it.entities) }
            if (answer is Resolution.Matched) {
                respond(conversationId, answer, started)
            } else {
                store.append(conversationId, StoredMessage(MessageKind.CONVERSATION, "", clock()))
                emit(AssistantEvent.Unanswered(UnansweredReason.CONVERSATION))
            }
            return
        }
        store.append(conversationId, StoredMessage(MessageKind.UNANSWERED, "", clock()))
        emit(AssistantEvent.Unanswered(UnansweredReason.NO_LOCAL_MODEL))
        if (asked != null && choices != null) {
            corrections[conversationId] = Correctable(asked, choices)
            emit(AssistantEvent.Clarify(choices, more = true))
        }
    }

    /**
     * The user took back the action Veya guessed for [request] by [rejection]; false when they
     * didn't. Either way it was no habit. When it was wrong, Veya offers what else they may have
     * meant, and the one they pick teaches Veya, as after any question; when they called it off,
     * Veya asks before acting on that guess for the request again.
     */
    private suspend fun FlowCollector<AssistantEvent>.takeBack(
        conversationId: String,
        ran: Ran,
        request: String,
        rejection: Rejection?,
    ): Boolean {
        rejection ?: return false
        last.remove(conversationId)
        if (ran.logged) log.tookBack(ran.match.intentId, ran.match.entities.actionOnly())
        when (rejection) {
            Rejection.CANCELLED -> {
                engines().doubt(request, ran.match.intentId, ran.match.entities)
                store.append(conversationId, StoredMessage(MessageKind.CANCELLED, "", clock()))
                emit(AssistantEvent.Unanswered(UnansweredReason.CANCELLED))
            }
            Rejection.WRONG -> {
                val choices =
                    order.reorder(
                        engines()
                            .suggest(request)
                            .filterNot { it.match.intentId == ran.match.intentId }
                            .map { it.toChoice() },
                    )
                store.append(
                    conversationId,
                    StoredMessage(MessageKind.MISUNDERSTOOD, "", clock()),
                )
                emit(AssistantEvent.Unanswered(UnansweredReason.MISUNDERSTOOD))
                corrections[conversationId] = Correctable(request, choices)
                emit(AssistantEvent.Clarify(choices, more = true))
            }
        }
        return true
    }

    /**
     * [later], which [now] answers, said soon after Veya ran its guess [ran] for a request: when a
     * rule took [later] and it says that request again in other words, the guess was wrong. Veya
     * learns that the request meant [now]'s action, as when the user picks it after a question, and
     * the guess leaves the habits.
     */
    private fun relearn(engine: IntentEngine, ran: Ran, later: String, now: Resolution.Matched) {
        val request = ran.request ?: return
        if (now.guessed || clock() - ran.at > REPHRASE_MILLIS) return
        val meant = now.candidate.match
        if (!engine.rephrases(request, ran.match.intentId, later, meant.intentId)) return
        engine.learn(request, meant.intentId, meant.entities)
        if (ran.logged) log.tookBack(ran.match.intentId, ran.match.entities.actionOnly())
    }

    /**
     * [candidate] with the details it lacks read from the screen its conversation opened over, as
     * its handler reads shared text; null when there is no screen or it doesn't help. What the
     * request itself said wins.
     */
    private fun fromScreen(conversationId: String, candidate: Candidate): Resolution? {
        val (id, text) = screen ?: return null
        if (id != conversationId) return null
        val shared = candidate.handler.share(text) ?: return null
        if (shared.intentId != candidate.match.intentId) return null
        val resolution =
            engines()
                .resolve(
                    candidate.match.intentId,
                    shared.entities + candidate.match.entities.filterValues { it.isNotBlank() },
                )
        return resolution.takeUnless { it is Resolution.MissingParameter }
    }

    private suspend fun FlowCollector<AssistantEvent>.execute(
        conversationId: String,
        candidate: Candidate,
        started: Long,
        request: String? = null,
    ) {
        val intentId = candidate.match.intentId
        val now = clock()
        last.values.removeIf { now - it.at > FOLLOW_UP_MILLIS }
        last[conversationId] = Ran(candidate.match, now, request)
        when (val outcome = candidate.handler.execute(candidate.match)) {
            is IntentOutcome.Reply -> {
                val elapsed = (nanoTime() - started) / NANOS_PER_MILLI
                store.append(
                    conversationId,
                    StoredMessage(MessageKind.REPLY, outcome.text, clock(), intentId),
                )
                if (candidate.handler.descriptor.habit) {
                    log.ran(intentId, candidate.match.entities.actionOnly())
                    last[conversationId] = Ran(candidate.match, now, request, logged = true)
                }
                emit(AssistantEvent.Reply(outcome.text, intentId, elapsed))
                if (outcome.next.isNotEmpty()) {
                    emit(AssistantEvent.Next(outcome.next.map { it.toChoice() }))
                }
            }
            is IntentOutcome.Failed -> {
                store.append(
                    conversationId,
                    StoredMessage(MessageKind.FAILURE, outcome.text, clock(), intentId),
                )
                emit(AssistantEvent.ActionFailed(outcome.text, intentId))
            }
            is IntentOutcome.Choices -> {
                if (outcome.text.isNotEmpty()) {
                    val elapsed = (nanoTime() - started) / NANOS_PER_MILLI
                    store.append(
                        conversationId,
                        StoredMessage(MessageKind.REPLY, outcome.text, clock(), intentId),
                    )
                    emit(AssistantEvent.Reply(outcome.text, intentId, elapsed))
                }
                emit(
                    AssistantEvent.Clarify(
                        order.reorder(
                            outcome.options.map { it.toChoice() },
                        ),
                        outcome.question,
                    ),
                )
            }
        }
    }

    /**
     * An action that ran, and the [request] it was Veya's guess for (null when not a guess);
     * [logged] when it went into the [log].
     */
    private class Ran(
        val match: IntentMatch,
        val at: Long,
        val request: String?,
        val logged: Boolean = false,
    )

    private class Correctable(val request: String, val choices: List<IntentChoice>)

    private companion object {
        const val TITLE_LENGTH = 60
        const val NANOS_PER_MILLI = 1_000_000L

        // Long enough to read a reply and say "make it 15"; past it the user has likely moved on,
        // and a bare "and 10" changing something they no longer think of would surprise them.
        const val FOLLOW_UP_MILLIS = 120_000L

        // Someone who wasn't understood says it again at once; later, a new request is more
        // likely a new wish than the old one in other words.
        const val REPHRASE_MILLIS = 30_000L
    }
}

private fun Map<String, String>.actionOnly() = filterKeys {
    it.startsWith(IntentEngine.ACTION_ENTITY)
}

private fun IntentOption.toChoice() = IntentChoice(intentId, label, entities)

private fun Candidate.toChoice() =
    IntentChoice(match.intentId, handler.label(match), match.entities)
