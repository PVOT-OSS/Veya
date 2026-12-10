// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.handlers

import android.content.Context
import android.content.Intent
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.platform.android.ActivityLauncher
import org.prauga.assistant.platform.android.R
import org.prauga.assistant.understanding.Lexicon

class OpenSettingsHandler(
    private val context: Context,
    private val launcher: ActivityLauncher,
    lexicon: Lexicon,
) : IntentHandler {
    override val descriptor = IntentDescriptor(ID, context.getString(R.string.intent_open_settings))

    private val pageWords: Map<String, SettingsPage> = SettingsPage.words(lexicon)

    private val matcher =
        PatternMatcher.from(ID, lexicon.phrases(ID, mapOf(PAGES to pageWords.keys)))

    override fun match(utterance: Utterance): IntentMatch? = matcher.match(utterance)

    override fun closeness(utterance: Utterance): Float = matcher.closeness(utterance)

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val page = match.entities[PAGE]?.let(::pageFor) ?: SettingsPage.MAIN
        val opened = launcher.launch(Intent(page.action))
        return if (opened) {
            IntentOutcome.Reply(
                context.getString(R.string.settings_opening, context.getString(page.label)),
            )
        } else {
            IntentOutcome.Failed(context.getString(R.string.settings_unavailable))
        }
    }

    private fun pageFor(word: String): SettingsPage? = pageWords[word]

    companion object {
        const val ID = "settings.open"
        private const val PAGE = "page"
        private const val PAGES = "pages"
    }
}
