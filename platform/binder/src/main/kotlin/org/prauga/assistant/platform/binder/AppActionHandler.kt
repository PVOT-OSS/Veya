// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import java.time.ZonedDateTime
import java.util.UUID
import org.prauga.assistant.context.ContextGrant
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.IntentParameter
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.understanding.ExamplePhrases
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.Phrase

/**
 * Runs the actions connected apps declare. Until the on-device model ranks action cards, a request
 * matches an action when it is worded like one of the action's examples. Those matches are less
 * sure than any of Veya's own phrases, so a built-in action that also matches wins.
 */
class AppActionHandler(
    private val context: Context,
    lexicon: Lexicon,
    private val actions: ActionSource,
    private val grants: IntegrationGrants,
    private val performer: ActionPerformer,
    now: () -> ZonedDateTime = ZonedDateTime::now,
) : IntentHandler {
    override val descriptor = IntentDescriptor(ID, context.getString(R.string.intent_app_action))

    private class Entry(val app: AppActions, val action: AppAction, val phrase: Phrase) {
        /** How much of the example is its own words; wordier examples are more specific. */
        val literal = phrase.required.sumOf { group -> group.sumOf { it.length } }
    }

    private class Index(
        val apps: Map<String, AppActions>,
        val granted: Map<String, ContextGrant>,
        val enabled: List<AppActions>,
        val entries: List<Entry>,
        val matcher: PatternMatcher,
        val compiled: Map<AppAction, List<Phrase>>,
    )

    private val values = SlotValues(lexicon, now)
    private val replies = ActionReplies(context)
    private val fillers = Utterance.Fillers.of(lexicon)
    private val normalize = { text: String -> Utterance(text, fillers).normalized }

    @Volatile private var index: Index? = null

    override fun match(utterance: Utterance): IntentMatch? {
        val text = utterance.normalized
        for (entry in currentIndex().entries) {
            val phrase = entry.phrase
            if (!phrase.mayMatch(text)) continue
            val found = phrase.pattern.matchEntire(text) ?: continue
            val entities = HashMap<String, String>(phrase.slots.size + 2)
            for (name in phrase.slots) {
                val value = found.groups[name]?.value?.trim()
                if (!value.isNullOrEmpty()) entities[name] = original(utterance.raw, value)
            }
            entities[APP] = entry.app.packageName
            entities[ACTION] = entry.action.id
            return IntentMatch(ID, phrase.confidence, entities)
        }
        return null
    }

    override fun closeness(utterance: Utterance): Float =
        currentIndex().matcher.closeness(utterance)

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val packageName = match.entities[APP]
        val actionId = match.entities[ACTION]
        if (packageName == null || actionId == null) return offered()
        val app = actions.apps.value[packageName]
        val label = app?.label ?: packageName
        val action =
            app?.actions?.firstOrNull { it.id == actionId }
                ?: return IntentOutcome.Failed(context.getString(R.string.action_unknown, label))
        val texts = texts(action, match.entities)
        val ticket = Ticket.read(match.entities[Ticket.ENTITY], actionId, texts) ?: Ticket()
        if (action.confirm && !ticket.confirmed && ticket.undo == null) {
            return replies.confirm(packageName, label, action, texts, ticket)
        }
        val said = texts + ticket.extras
        val call =
            ActionCall(
                packageName,
                actionId,
                said,
                action.slots
                    .mapNotNull { slot ->
                        said[slot.name]?.let { values.read(slot.kind, it) }?.let { slot.name to it }
                    }
                    .toMap(),
                ticket.id.ifEmpty { UUID.randomUUID().toString() },
                ticket.confirmed,
                ticket.undo,
            )
        val run = performer.perform(call, TIMEOUT_MILLIS)
        return replies.outcome(ActionReplies.Asked(call, label, action, texts, ticket), run)
    }

    private fun texts(action: AppAction, entities: Map<String, String>): Map<String, String> =
        entities.filter { (key, value) ->
            value.isNotBlank() && action.slots.any { it.name == key }
        }

    /** A follow-up may change what the user said, never what a choice carried. */
    override fun reads(match: IntentMatch): Boolean =
        match.entities[Ticket.ENTITY]?.let(Ticket::isOne) ?: true

    /** An app action's slot the request left empty: Veya asks for it instead of the app failing. */
    override fun missing(match: IntentMatch): IntentParameter? {
        val app = actions.apps.value[match.entities[APP]] ?: return null
        val action = app.actions.firstOrNull { it.id == match.entities[ACTION] } ?: return null
        val slot =
            action.slots.firstOrNull {
                action.details[it.name]?.required != false &&
                    match.entities[it.name].isNullOrBlank()
            } ?: return null
        val detail = action.details[slot.name]
        return IntentParameter(
            slot.name,
            required = true,
            question =
                detail?.question
                    ?: context.getString(R.string.action_slot_question, action.name, slot.name),
            choices = detail?.choices.orEmpty(),
        )
    }

    /**
     * The app's own name for the action and the app's name, e.g. "Add to shopping list (Notes)".
     */
    override fun label(match: IntentMatch): String {
        val app = actions.apps.value[match.entities[APP]] ?: return descriptor.displayName
        val action =
            app.actions.firstOrNull { it.id == match.entities[ACTION] }
                ?: return descriptor.displayName
        return context.getString(R.string.action_choice, action.name, app.label)
    }

    override fun allowed(match: IntentMatch): Boolean =
        match.entities[APP]?.let(grants::runsActions) ?: true

    /** Each action of the apps the user turned on, named by [label]. */
    override fun teachable(): List<IntentMatch> =
        currentIndex().enabled.flatMap { app ->
            app.actions.map { action ->
                IntentMatch(ID, 1f, mapOf(APP to app.packageName, ACTION to action.id))
            }
        }

    /** What the apps the user turned on can do; for a suggestion picked without details. */
    private fun offered(): IntentOutcome {
        val enabled = currentIndex().enabled
        if (enabled.isEmpty()) return IntentOutcome.Reply(context.getString(R.string.action_none))
        val lines =
            enabled.joinToString("\n") { app ->
                app.actions.joinToString("\n") {
                    context.getString(R.string.action_list_line, it.name, app.label)
                }
            }
        return IntentOutcome.Reply(context.getString(R.string.action_list_header) + "\n" + lines)
    }

    private fun currentIndex(): Index {
        val apps = actions.apps.value
        val granted = grants.all.value
        val previous = index
        if (previous != null && previous.apps === apps && previous.granted === granted) {
            return previous
        }
        return build(apps, granted, previous?.compiled.orEmpty()).also { index = it }
    }

    /**
     * Reuses the phrases of actions [compiled] already holds, so turning an app on or off, or one
     * app declaring again, does not recompile every other app's examples on the request path.
     */
    private fun build(
        apps: Map<String, AppActions>,
        granted: Map<String, ContextGrant>,
        compiled: Map<AppAction, List<Phrase>>,
    ): Index {
        val entries = ArrayList<Entry>()
        val phrases = HashMap<AppAction, List<Phrase>>()
        val enabled =
            apps.values
                .filter { granted[it.packageName]?.runsActions == true }
                .sortedBy { it.label.lowercase() }
        enabled.forEach { app ->
            app.actions.forEach { action ->
                val own = phrases.getOrPut(action) { compiled[action] ?: compile(action) }
                own.forEach { entries += Entry(app, action, it) }
            }
        }
        entries.sortWith(SPECIFIC_FIRST)
        return Index(
            apps,
            granted,
            enabled,
            entries,
            PatternMatcher.from(ID, entries.map { it.phrase }),
            phrases,
        )
    }

    private fun compile(action: AppAction): List<Phrase> =
        action.examples.mapNotNull { example ->
            val exact = ExamplePhrases.slotsIn(example)?.isEmpty() == true
            ExamplePhrases.compile(example, if (exact) EXACT else WITH_SLOTS, normalize)
        }

    /** [value] as the user typed it, with its capitals, when it can be found in [raw]. */
    private fun original(raw: String, value: String): String {
        val start = raw.indexOf(value, ignoreCase = true)
        return if (start < 0) value else raw.substring(start, start + value.length)
    }

    companion object {
        const val ID = "app.action"
        /** Entity naming the app whose action runs. */
        const val APP = "@app"

        /** Entity naming the action that runs, as its app declared it. */
        const val ACTION = "@action"
        private const val EXACT = 0.68f
        private const val WITH_SLOTS = 0.64f
        private const val TIMEOUT_MILLIS = 5_000L
        private val SPECIFIC_FIRST =
            compareByDescending<Entry> { it.phrase.confidence }.thenByDescending { it.literal }
    }
}
