// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.settings

import android.content.ActivityNotFoundException
import android.content.ComponentName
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
import org.prauga.assistant.platform.android.shortcuts.AppsIndex
import org.prauga.assistant.understanding.Lexicon
import timber.log.Timber

/**
 * Opens any setting by its name or keywords ("night light", "screen timeout") from the phone's
 * settings index, with the setting highlighted on its page.
 */
class SettingsSearchHandler(
    private val context: Context,
    private val lexicon: Lexicon,
    index: SettingsIndex,
    private val launch: (Intent) -> Unit = { context.startActivity(it) },
    background: Executor = Executors.newSingleThreadExecutor(),
    clock: () -> Long = System::currentTimeMillis,
) : IntentHandler {
    private class Built(
        val byTitle: Map<String, List<SettingEntry>>,
        val byKeyword: Map<String, List<SettingEntry>>,
        val byId: Map<String, SettingEntry>,
        val matcher: PatternMatcher,
    )

    private val settings = AppsIndex(index::read, background, clock, ::build)

    override val descriptor = IntentDescriptor(ID, context.getString(R.string.intent_settings_find))

    override fun match(utterance: Utterance): IntentMatch? {
        val built = settings.current() ?: return null
        val found = built.matcher.match(utterance) ?: return null
        val named = found.entities[SETTING] ?: return null
        val fits = built.byTitle[named] ?: built.byKeyword[named] ?: return null
        // Two pages with a setting of that name: let Veya ask rather than guess.
        val entry = fits.singleOrNull() ?: return null
        return IntentMatch(ID, found.confidence, mapOf(SETTING_ENTITY to id(entry)))
    }

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val entry = find(match) ?: return IntentOutcome.Failed(descriptor.displayName)
        val opened = intents(entry).any(::started)
        return if (opened)
            IntentOutcome.Reply(context.getString(R.string.setting_opening, entry.title))
        else IntentOutcome.Failed(context.getString(R.string.setting_failed, entry.title))
    }

    override fun label(match: IntentMatch): String {
        val entry = find(match) ?: return descriptor.displayName
        val screen = entry.screen ?: return entry.title
        return context.getString(R.string.setting_choice, entry.title, screen)
    }

    private fun find(match: IntentMatch): SettingEntry? =
        match.entities[SETTING_ENTITY]?.let { settings.current()?.byId?.get(it) }

    /** The setting's own intent first; a fragment opens through Settings' search trampoline. */
    private fun intents(entry: SettingEntry): List<Intent> = buildList {
        entry.action?.let { action ->
            val intent = Intent(action)
            val target = entry.targetPackage
            val cls = entry.targetClass
            if (target != null && cls != null) intent.component = ComponentName(target, cls)
            else if (target != null) intent.setPackage(target)
            add(intent)
        }
        entry.fragment?.let { fragment ->
            add(
                Intent(TRAMPOLINE).setPackage(entry.provider).putExtra(EXTRA_FRAGMENT, fragment),
            )
        }
    }
        .map { intent ->
            entry.key?.let { intent.putExtra(EXTRA_HIGHLIGHT, it) }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    private fun started(intent: Intent): Boolean =
        try {
            launch(intent)
            true
        } catch (e: ActivityNotFoundException) {
            Timber.d(e, "Setting's page gone")
            false
        } catch (e: SecurityException) {
            Timber.d(e, "Setting's page refused")
            false
        }

    private fun build(entries: List<SettingEntry>): Built {
        val byTitle = entries.groupBy { normal(it.title) }.filterKeys { it.isNotEmpty() }
        val byKeyword =
            entries
                .flatMap { entry -> entry.keywords.map { normal(it) to entry } }
                .filter { it.first.isNotEmpty() && it.first !in byTitle }
                .groupBy({ it.first }, { it.second })
        val lists = mapOf(TITLES to byTitle.keys, KEYWORDS to byKeyword.keys)
        return Built(
            byTitle.mapValues { (_, it) -> it.distinctBy(::place) },
            byKeyword.mapValues { (_, it) -> it.distinctBy(::place) },
            entries.associateBy(::id),
            PatternMatcher.from(ID, lexicon.phrases(ID, lists)),
        )
    }

    private fun normal(text: String): String = Utterance(text).normalized

    companion object {
        const val ID = "settings.find"
        private const val SETTING = "setting"
        private const val TITLES = "setting.title"
        private const val KEYWORDS = "setting.keyword"
        const val SETTING_ENTITY = IntentEngine.ACTION_ENTITY + "setting"

        /** Settings' own extras for opening a page and highlighting one of its preferences. */
        private const val TRAMPOLINE = "com.android.settings.SEARCH_RESULT_TRAMPOLINE"
        private const val EXTRA_FRAGMENT = ":settings:show_fragment"
        private const val EXTRA_HIGHLIGHT = ":settings:fragment_args_key"

        /** The same setting indexed twice opens the same page. */
        private fun place(entry: SettingEntry): List<String?> =
            listOf(entry.key, entry.action, entry.targetClass, entry.fragment)

        private fun id(entry: SettingEntry): String =
            listOf(entry.provider, entry.title, entry.key, entry.action, entry.fragment)
                .joinToString("|") { it.orEmpty() }
    }
}
