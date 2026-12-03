// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.handlers

import android.content.Context
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.platform.android.ActivityLauncher
import org.prauga.assistant.platform.android.R
import org.prauga.assistant.understanding.Lexicon

/**
 * "Find my phone": opens the installed app that locates, rings or locks a lost device, the way
 * "open" opens any app, and says plainly when there is none. Veya works offline, so it can't find a
 * device itself, and searching this phone for the word "phone" would help no one.
 */
class FindDeviceHandler(
    private val context: Context,
    private val launcher: ActivityLauncher,
    lexicon: Lexicon,
) : IntentHandler {
    private val apps = InstalledApps(context)

    override val descriptor = IntentDescriptor(ID, context.getString(R.string.intent_find_device))

    private val matcher = PatternMatcher.from(ID, lexicon.phrases(ID))
    private val finders = lexicon.words(FINDERS).sortedByDescending { it.length }

    override fun match(utterance: Utterance): IntentMatch? = matcher.match(utterance)

    override fun closeness(utterance: Utterance): Float = matcher.closeness(utterance)

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val installed = apps.launchable()
        val app = finders.firstNotNullOfOrNull { AppMatcher.best(it, installed, wholeWords = true) }
        val intent = app?.let { context.packageManager.getLaunchIntentForPackage(it.packageName) }
        if (app == null || intent == null || !launcher.launch(intent)) {
            return IntentOutcome.Failed(context.getString(R.string.find_device_no_app))
        }
        return IntentOutcome.Reply(context.getString(R.string.app_opening, app.label))
    }

    companion object {
        const val ID = "device.find"
        private const val FINDERS = "device.find.app"
    }
}
