// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.appfunctions

import android.content.Context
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
import org.prauga.assistant.platform.android.shortcuts.AppsIndex
import org.prauga.assistant.understanding.Lexicon

/**
 * Runs the app functions other apps declare ("create note in Notes") without opening them. The
 * functions are read off the request path, like apps' shortcuts.
 */
class AppFunctionHandler(
    private val context: Context,
    private val lexicon: Lexicon,
    private val functions: AppFunctions,
    background: Executor = Executors.newSingleThreadExecutor(),
    clock: () -> Long = System::currentTimeMillis,
) : IntentHandler {
    private class Entry(val function: DeclaredFunction, val label: String, val app: String)

    private class Index(val entries: List<Entry>, val matcher: PatternMatcher)

    private val index = AppsIndex(functions::read, background, clock, ::build)

    override val descriptor = IntentDescriptor(ID, context.getString(R.string.intent_app_function))

    override fun match(utterance: Utterance): IntentMatch? {
        val current = index.current() ?: return null
        val found = current.matcher.match(utterance) ?: return null
        val label = found.entities[LABEL] ?: return null
        val app = found.entities[APP]
        val fits = current.entries.filter { it.label == label && (app == null || it.app == app) }
        // Two apps offer the same function and none was named: let Veya ask rather than guess.
        val entry = fits.singleOrNull() ?: return null
        return IntentMatch(ID, found.confidence, entities(entry.function))
    }

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val function = find(match) ?: return IntentOutcome.Failed(descriptor.displayName)
        val app = function.appLabel
        return when (val result = functions.run(function)) {
            is FunctionResult.Done ->
                IntentOutcome.Reply(
                    result.said?.let { context.getString(R.string.app_function_said, app, it) }
                        ?: context.getString(R.string.app_function_done, function.label, app),
                )
            FunctionResult.NeedsMore ->
                IntentOutcome.Failed(context.getString(R.string.app_function_needs_more, app))
            FunctionResult.Refused ->
                IntentOutcome.Failed(context.getString(R.string.app_function_refused, app))
            FunctionResult.Gone,
            FunctionResult.Failed ->
                IntentOutcome.Failed(context.getString(R.string.app_function_failed, app))
        }
    }

    override fun label(match: IntentMatch): String {
        val function = find(match) ?: return descriptor.displayName
        return context.getString(R.string.app_function_choice, function.label, function.appLabel)
    }

    override fun teachable(): List<IntentMatch> =
        index.current()?.entries.orEmpty().map { IntentMatch(ID, 1f, entities(it.function)) }

    private fun find(match: IntentMatch): DeclaredFunction? =
        index
            .current()
            ?.entries
            ?.firstOrNull { entry ->
                entry.function.packageName == match.entities[APP_ENTITY] &&
                    entry.function.id == match.entities[FUNCTION_ENTITY]
            }
            ?.function

    private fun build(functions: List<DeclaredFunction>): Index {
        val entries = functions.map { Entry(it, normal(it.label), normal(it.appLabel)) }
        val lists =
            mapOf(
                LABELS to entries.map { it.label }.filter { it.isNotEmpty() }.distinct(),
                APPS to entries.map { it.app }.filter { it.isNotEmpty() }.distinct(),
            )
        return Index(entries, PatternMatcher.from(ID, lexicon.phrases(ID, lists)))
    }

    private fun normal(text: String): String = Utterance(text).normalized

    companion object {
        const val ID = "app.function"
        private const val LABEL = "label"
        private const val APP = "app"
        private const val LABELS = "function.label"
        private const val APPS = "function.app"
        const val APP_ENTITY = IntentEngine.ACTION_ENTITY + "app"
        const val FUNCTION_ENTITY = IntentEngine.ACTION_ENTITY + "function"

        fun entities(function: DeclaredFunction): Map<String, String> =
            mapOf(APP_ENTITY to function.packageName, FUNCTION_ENTITY to function.id)
    }
}
