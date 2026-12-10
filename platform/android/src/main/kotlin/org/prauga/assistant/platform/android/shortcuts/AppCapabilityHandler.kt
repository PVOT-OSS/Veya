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
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.platform.android.R
import org.prauga.assistant.understanding.Lexicon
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
) : IntentHandler {
    private class Declared(val app: AppDeclared, val capability: DeclaredCapability)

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
            // Several apps offer it and none was named: let Veya ask rather than guess.
            val declared = fits.singleOrNull() ?: continue
            val values =
                declared.capability.intents
                    .flatMap { it.parameters }
                    .mapNotNull { p -> found.entities[slot(p.name)]?.let { p.name to it } }
                    .toMap()
            best = IntentMatch(ID, found.confidence, values + keys(declared))
        }
        return best
    }

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val declared = find(match) ?: return IntentOutcome.Failed(descriptor.displayName)
        val values = match.entities.filterKeys { !it.startsWith(IntentEngine.ACTION_ENTITY) }
        val chosen = CapabilityIntent.pick(declared.capability, values)
        val app = declared.app.label
        val opened = chosen != null && started { launch(CapabilityIntent.build(chosen, values)) }
        return if (opened) IntentOutcome.Reply(context.getString(R.string.app_action_opening, app))
        else IntentOutcome.Failed(context.getString(R.string.app_action_failed, app))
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

    private fun keys(declared: Declared) =
        mapOf(APP_ENTITY to declared.app.packageName, CAPABILITY_ENTITY to declared.capability.name)

    private fun build(apps: List<AppDeclared>): List<Kind> {
        val byName =
            apps
                .flatMap { app -> app.actions.capabilities.map { Declared(app, it) } }
                .groupBy { it.capability.name }
        return byName.mapNotNull { (name, declared) ->
            if (name !in lexicon.intentIds) return@mapNotNull null
            val labels = declared.map { normal(it.app.label) }.filter { it.isNotEmpty() }
            val phrases = lexicon.phrases(name, mapOf(APPS to labels.distinct()))
            Kind(name, PatternMatcher.from(ID, phrases), declared)
        }
    }

    private fun normal(text: String): String = Utterance(text).normalized

    companion object {
        const val ID = "app.capability"
        private const val APP = "app"
        private const val APPS = "capability.app"
        const val APP_ENTITY = IntentEngine.ACTION_ENTITY + "app"
        const val CAPABILITY_ENTITY = IntentEngine.ACTION_ENTITY + "capability"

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
