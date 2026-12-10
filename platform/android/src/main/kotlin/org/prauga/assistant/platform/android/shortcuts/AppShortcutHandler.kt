// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.shortcuts

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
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
 * Runs the static shortcuts other apps declare ("selfie" in Camera, "new tab" in Chrome). The apps
 * are read off the request path and read again when Veya hasn't looked for a while.
 */
class AppShortcutHandler(
    private val context: Context,
    private val lexicon: Lexicon,
    private val source: () -> List<AppDeclared> = InstalledShortcuts(context)::read,
    private val launch: (List<Intent>) -> Boolean = { intents ->
        context.startActivities(intents.toTypedArray())
        true
    },
    private val background: Executor = Executors.newSingleThreadExecutor(),
    private val clock: () -> Long = System::currentTimeMillis,
) : IntentHandler {
    private class Entry(val app: AppDeclared, val shortcut: DeclaredShortcut, val label: String)

    private class Index(val entries: List<Entry>, val matcher: PatternMatcher, val at: Long)

    @Volatile private var index: Index? = null
    private val refreshing = AtomicBoolean(false)

    override val descriptor = IntentDescriptor(ID, context.getString(R.string.intent_app_shortcut))

    init {
        // Read the apps now, so the first request already finds their shortcuts.
        refresh(clock())
    }

    override fun match(utterance: Utterance): IntentMatch? {
        val current = current() ?: return null
        val found = current.matcher.match(utterance) ?: return null
        val label = found.entities[LABEL] ?: return null
        val app = found.entities[APP]
        val fits =
            current.entries.filter { entry ->
                entry.label == label && (app == null || normal(entry.app.label) == app)
            }
        // Two apps with the same shortcut and no app named: let Veya ask rather than guess.
        val entry = fits.singleOrNull() ?: return null
        return IntentMatch(ID, found.confidence, entities(entry))
    }

    override fun closeness(utterance: Utterance): Float =
        current()?.matcher?.closeness(utterance) ?: 0f

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val entry = find(match) ?: return IntentOutcome.Failed(descriptor.displayName)
        val intents = entry.shortcut.intents.map(::intentOf)
        val opened =
            try {
                launch(intents)
            } catch (e: RuntimeException) {
                Timber.d(e, "Shortcut didn't start")
                false
            }
        val app = entry.app.label
        val label = entry.shortcut.label
        return if (opened)
            IntentOutcome.Reply(context.getString(R.string.shortcut_opening, label, app))
        else IntentOutcome.Failed(context.getString(R.string.shortcut_failed, app, label))
    }

    override fun label(match: IntentMatch): String {
        val entry = find(match) ?: return descriptor.displayName
        return context.getString(R.string.shortcut_choice, entry.shortcut.label, entry.app.label)
    }

    override fun teachable(): List<IntentMatch> =
        current()?.entries.orEmpty().map { IntentMatch(ID, 1f, entities(it)) }

    private fun find(match: IntentMatch): Entry? =
        current()?.entries?.firstOrNull { entry ->
            entry.app.packageName == match.entities[APP_ENTITY] &&
                entry.shortcut.id == match.entities[SHORTCUT_ENTITY]
        }

    private fun entities(entry: Entry) =
        mapOf(APP_ENTITY to entry.app.packageName, SHORTCUT_ENTITY to entry.shortcut.id)

    /** The index, read again in the background when it is old; null until first read. */
    private fun current(): Index? {
        val now = clock()
        val known = index
        if (known == null || now - known.at > REFRESH_MILLIS) refresh(now)
        return index
    }

    private fun refresh(now: Long) {
        if (!refreshing.compareAndSet(false, true)) return
        background.execute {
            try {
                index = build(source(), now)
            } finally {
                refreshing.set(false)
            }
        }
    }

    private fun build(apps: List<AppDeclared>, now: Long): Index {
        val entries =
            apps.flatMap { app -> app.actions.shortcuts.map { Entry(app, it, normal(it.label)) } }
        val lists =
            mapOf(
                LABELS to entries.map { it.label }.filter { it.isNotEmpty() }.distinct(),
                APPS to entries.map { normal(it.app.label) }.filter { it.isNotEmpty() }.distinct(),
            )
        return Index(entries, PatternMatcher.from(ID, lexicon.phrases(ID, lists)), now)
    }

    private fun normal(text: String): String = Utterance(text).normalized

    private fun intentOf(declared: DeclaredIntent): Intent {
        val intent = Intent(declared.action ?: Intent.ACTION_VIEW)
        declared.data?.let { intent.data = Uri.parse(it) }
        val target = declared.targetPackage
        val cls = declared.targetClass
        if (target != null && cls != null) intent.component = ComponentName(target, cls)
        else if (target != null) intent.setPackage(target)
        declared.extras.forEach { (key, value) -> intent.putExtra(key, value) }
        return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    companion object {
        const val ID = "app.shortcut"
        private const val LABEL = "label"
        private const val APP = "app"
        private const val LABELS = "shortcut.label"
        private const val APPS = "shortcut.app"
        const val APP_ENTITY = IntentEngine.ACTION_ENTITY + "app"
        const val SHORTCUT_ENTITY = IntentEngine.ACTION_ENTITY + "shortcut"

        /** Apps change rarely; this keeps a new app's shortcuts at most a minute away. */
        private const val REFRESH_MILLIS = 60_000L
    }
}
