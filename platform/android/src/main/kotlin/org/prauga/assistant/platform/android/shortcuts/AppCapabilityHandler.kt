// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.shortcuts

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.IntentParameter
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.platform.android.R
import org.prauga.assistant.understanding.ActionCards
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.Phrase
import timber.log.Timber

/**
 * Runs the App Actions other apps declare for Google Assistant ("start a run in Strava"), with the
 * lexicon's phrases for each built-in intent and the values the request gives.
 */
class AppCapabilityHandler(
    private val context: Context,
    private val lexicon: Lexicon,
    source: () -> List<AppDeclared>,
    private val launch: (Intent) -> Unit = context::startActivity,
    background: Executor = Executors.newSingleThreadExecutor(),
    clock: () -> Long = System::currentTimeMillis,
    private val numbers: ContactNumbers = ContactNumbers.NONE,
) : IntentHandler {
    private class Declared(val app: AppDeclared, val capability: DeclaredCapability) {
        val parameters = capability.intents.flatMap { it.parameters }.distinctBy { it.name }

        /** The app's inventory for this capability: parameter, then each name as normalised. */
        val inventory: Map<String, Map<String, String>> =
            app.actions.inventory
                .filter { it.capability == capability.name }
                .groupBy { it.parameter }
                .mapValues { (_, items) ->
                    items
                        .flatMap { item -> item.names.map { normal(it) to item.id } }
                        .filter { it.first.isNotEmpty() }
                        .toMap()
                }

        fun stocked(parameter: String, value: String): String =
            inventory[parameter]?.get(normal(value)) ?: value

        fun lists(entities: Map<String, String>): Boolean = parameters.any { p ->
            val value = entities[slot(p.name)] ?: return@any false
            inventory[p.name]?.containsKey(normal(value)) == true
        }

        /**
         * The values [entities] give for the parameters, by parameter name; phrases and the model
         * name them by their lexicon slot.
         */
        fun values(entities: Map<String, String>): Map<String, String> =
            parameters
                .mapNotNull { p ->
                    (entities[p.name] ?: entities[slot(p.name)])
                        ?.takeIf { it.isNotBlank() }
                        ?.let { p.name to it }
                }
                .toMap()

        val keys: Map<String, String>
            get() = mapOf(APP_ENTITY to app.packageName, CAPABILITY_ENTITY to capability.name)
    }

    private class Kind(val name: String, val matcher: PatternMatcher, val apps: List<Declared>)

    private val index = AppsIndex(source, background, clock, ::build)

    override val descriptor =
        IntentDescriptor(ID, context.getString(R.string.intent_app_action_declared))

    override fun match(utterance: Utterance): IntentMatch? {
        val kinds = index.current() ?: return null
        var best: IntentMatch? = null
        for (kind in kinds) {
            val found = kind.matcher.match(utterance) ?: continue
            if (best != null && best.confidence >= found.confidence) continue
            val named = found.entities[APP]
            val fits = kind.apps.filter { named == null || normal(it.app.label) == named }
            // Several apps offer it and none was named: let Veya ask rather than guess, unless
            // only one of them lists the value asked for.
            val declared =
                fits.singleOrNull() ?: fits.filter { it.lists(found.entities) }.singleOrNull()
            if (declared == null) continue
            best =
                IntentMatch(ID, found.confidence, declared.values(found.entities) + declared.keys)
        }
        return best
    }

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val declared = find(match) ?: return IntentOutcome.Failed(descriptor.displayName)
        val given =
            declared.values(match.entities).mapValues { (name, value) ->
                declared.stocked(name, value)
            }
        val values =
            given +
                calling(declared, given).mapNotNull { (telephone, found) ->
                    found.singleOrNull()?.let { telephone to it }
                }
        val chosen = CapabilityIntent.pick(declared.capability, values)
        val app = declared.app.label
        val opened = chosen != null && started { launch(CapabilityIntent.build(chosen, values)) }
        return if (opened) IntentOutcome.Reply(context.getString(R.string.app_action_opening, app))
        else IntentOutcome.Failed(context.getString(R.string.app_action_failed, app))
    }

    override fun label(match: IntentMatch): String {
        val declared = find(match) ?: return descriptor.displayName
        val says = ActionCards.ofLexicon(lexicon, declared.capability.name)?.says
        return context.getString(
            R.string.shortcut_choice,
            says ?: descriptor.displayName,
            declared.app.label,
        )
    }

    /** The App Actions the lexicon names, so each can be told apart when offered. */
    override fun teachable(): List<IntentMatch> =
        index
            .current()
            .orEmpty()
            .flatMap { it.apps }
            .filter { it.capability.name in lexicon.cardIds }
            .map { IntentMatch(ID, 1f, it.keys) }

    /** Asks which number to use when the person named has several that fit; never guesses. */
    override fun missing(match: IntentMatch): IntentParameter? {
        val declared = find(match) ?: return null
        val values = declared.values(match.entities)
        val (telephone, found) =
            calling(declared, values).firstOrNull { it.second.size > 1 } ?: return null
        val name = values.getValue(telephone.removeSuffix(TELEPHONE) + NAME)
        return IntentParameter(
            telephone,
            required = true,
            question =
                context.getString(R.string.app_action_which_number, name, found.joinToString(", ")),
        )
    }

    /**
     * For each `….telephone` parameter the request left empty while naming the person (`….name`),
     * the numbers in the contacts that fit them.
     */
    private fun calling(
        declared: Declared,
        values: Map<String, String>,
    ): List<Pair<String, List<String>>> =
        declared.parameters.mapNotNull { p ->
            if (!p.name.endsWith(TELEPHONE) || values[p.name] != null) return@mapNotNull null
            val name = values[p.name.removeSuffix(TELEPHONE) + NAME] ?: return@mapNotNull null
            p.name to numbers.of(name)
        }

    private fun started(start: () -> Unit): Boolean =
        try {
            start()
            true
        } catch (e: ActivityNotFoundException) {
            Timber.d(e, "App Action target gone")
            false
        } catch (e: SecurityException) {
            Timber.d(e, "App Action refused")
            false
        }

    private fun find(match: IntentMatch): Declared? =
        index
            .current()
            .orEmpty()
            .flatMap { it.apps }
            .firstOrNull { declared ->
                declared.app.packageName == match.entities[APP_ENTITY] &&
                    declared.capability.name == match.entities[CAPABILITY_ENTITY]
            }

    private fun build(apps: List<AppDeclared>): List<Kind> {
        val byName =
            apps
                .flatMap { app -> app.actions.capabilities.map { Declared(app, it) } }
                .groupBy { it.capability.name }
        val builtIn = byName.mapNotNull { (name, declared) ->
            if (name !in lexicon.intentIds) return@mapNotNull null
            val labels = declared.map { normal(it.app.label) }.filter { it.isNotEmpty() }
            val stock =
                lexicon.slots(name).associate { wanted ->
                    INVENTORY + wanted to
                        declared
                            .flatMap { d ->
                                d.inventory
                                    .filterKeys { slot(it) == wanted }
                                    .values
                                    .flatMap { it.keys }
                            }
                            .distinct()
                }
            val phrases = lexicon.phrases(name, stock + (APPS to labels.distinct()))
            Kind(name, PatternMatcher.from(ID, phrases), declared)
        }
        val custom =
            byName.values.flatten().mapNotNull { declared ->
                if (declared.capability.name in lexicon.intentIds) return@mapNotNull null
                val phrases = declared.capability.queryPatterns.flatMap { phrases(it, declared) }
                if (phrases.isEmpty()) null
                else
                    Kind(
                        declared.capability.name,
                        PatternMatcher.from(ID, phrases),
                        listOf(declared),
                    )
            }
        return builtIn + custom
    }

    /**
     * Rules from one of an app's own example requests, where `$name` stands for a parameter: alone
     * it sits below Veya's own phrases, and naming the app after it lifts it above them.
     */
    private fun phrases(query: String, declared: Declared): List<Phrase> {
        if (query.isBlank()) return emptyList()
        val slots = ArrayList<String>()
        val body = StringBuilder()
        var at = 0
        for (parameter in PARAMETER.findAll(query)) {
            body.append(literal(query.substring(at, parameter.range.first)))
            val name = slot(parameter.value.drop(1))
            slots += name
            body.append("(?<").append(name).append(">.+?)")
            at = parameter.range.last + 1
        }
        body.append(literal(query.substring(at)))
        val links = lexicon.words(LINKS).joinToString("|") { Regex.escape(it) }
        val app = Regex.escape(normal(declared.app.label))
        return listOf(
            Phrase(Regex("$body (?:$links) (?<$APP>$app)"), NAMED, slots + APP),
            Phrase(Regex(body.toString()), ALONE, slots),
        )
    }

    /** [text] as the request will read once normalised, keeping the spaces around a parameter. */
    private fun literal(text: String): String {
        val words = normal(text)
        if (words.isEmpty()) return if (text.isBlank() && text.isNotEmpty()) " " else ""
        val lead = if (text.first().isWhitespace()) " " else ""
        val trail = if (text.last().isWhitespace()) " " else ""
        return Regex.escape(lead + words + trail)
    }

    companion object {
        const val ID = "app.capability"
        private const val APP = "app"
        private const val APPS = "capability.app"
        private const val LINKS = "capability.link"
        private const val INVENTORY = "capability.inventory."

        /** Schema.org's properties of a person, which App Actions parameters end with. */
        private const val TELEPHONE = ".telephone"
        private const val NAME = ".name"
        private const val NAMED = 0.9f
        private const val ALONE = 0.75f
        private val PARAMETER = Regex("""\$[A-Za-z][A-Za-z0-9.]*""")
        const val APP_ENTITY = IntentEngine.ACTION_ENTITY + "app"
        const val CAPABILITY_ENTITY = IntentEngine.ACTION_ENTITY + "capability"

        private fun normal(text: String): String = Utterance(text).normalized

        /** The lexicon's slot for a parameter: `exercise.name` is `exerciseName`. */
        fun slot(parameter: String): String =
            parameter
                .split('.')
                .mapIndexed { i, part ->
                    if (i == 0) part else part.replaceFirstChar { it.uppercaseChar() }
                }
                .joinToString("")
    }
}
