// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.handlers

import android.content.Context
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.IntentParameter
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.platform.android.ActivityLauncher
import org.prauga.assistant.platform.android.R
import org.prauga.assistant.understanding.Lexicon

class OpenAppHandler(
    private val context: Context,
    private val launcher: ActivityLauncher,
    lexicon: Lexicon,
) : IntentHandler {
    private val apps = InstalledApps(context)

    override val descriptor =
        IntentDescriptor(
            ID,
            context.getString(R.string.intent_open_app),
            parameters =
                listOf(
                    IntentParameter(APP, required = true, context.getString(R.string.app_question)),
                ),
        )

    private val matcher = PatternMatcher.from(ID, lexicon.phrases(ID))

    override fun match(utterance: Utterance): IntentMatch? = matcher.match(utterance)

    override fun closeness(utterance: Utterance): Float = matcher.closeness(utterance)

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val query = match.entities[APP].orEmpty()
        val app = AppMatcher.best(query, apps.launchable())
        val intent = app?.let { context.packageManager.getLaunchIntentForPackage(it.packageName) }
        if (app == null || intent == null || !launcher.launch(intent)) {
            return IntentOutcome.Failed(context.getString(R.string.app_not_found, query))
        }
        return IntentOutcome.Reply(context.getString(R.string.app_opening, app.label))
    }

    companion object {
        const val ID = "app.open"
        const val APP = "app"
    }
}
