// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.platform.android.shortcuts.AppCapabilityHandler
import org.prauga.assistant.platform.android.shortcuts.AppDeclared
import org.prauga.assistant.platform.android.shortcuts.AppShortcutHandler
import org.prauga.assistant.understanding.ActionCards
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.model.AppCard
import org.prauga.assistant.understanding.model.ModelAction

class InstalledActions(
    private val read: () -> List<AppDeclared>,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
) {
    private val state = MutableStateFlow<List<AppDeclared>>(emptyList())

    val apps: StateFlow<List<AppDeclared>> = state.asStateFlow()

    fun refresh() {
        scope.launch { state.value = withContext(io) { read() } }
    }

    companion object {
        /**
         * A card for every shortcut of [apps] and every App Action [lexicon] has a card for, one
         * per app, so the model reaches them by other words; the app's name in the examples tells
         * two apps' cards apart when the request names one.
         */
        fun cards(apps: List<AppDeclared>, lexicon: Lexicon): List<AppCard> =
            apps
                .sortedBy { it.packageName }
                .flatMap { app ->
                    val name = Utterance(app.label).normalized
                    shortcuts(app, name) + capabilities(app, name, lexicon)
                }

        private fun shortcuts(app: AppDeclared, name: String): List<AppCard> =
            app.actions.shortcuts.map { shortcut ->
                val card =
                    ActionCards.card(
                        shortcut.id,
                        shortcut.label,
                        emptyList(),
                        listOf(shortcut.label, "${shortcut.label} $name"),
                    )
                AppCard(
                    ModelAction(
                        AppShortcutHandler.ID,
                        emptySet(),
                        mapOf(
                            AppShortcutHandler.APP_ENTITY to app.packageName,
                            AppShortcutHandler.SHORTCUT_ENTITY to shortcut.id,
                        ),
                    ),
                    card.text,
                )
            }

        private fun capabilities(app: AppDeclared, name: String, lexicon: Lexicon): List<AppCard> =
            app.actions.capabilities.mapNotNull { capability ->
                val base = ActionCards.ofLexicon(lexicon, capability.name) ?: return@mapNotNull null
                val card =
                    ActionCards.card(
                        base.id,
                        base.says,
                        base.slots,
                        base.examples + base.examples.map { "$it $name" },
                    )
                AppCard(
                    ModelAction(
                        AppCapabilityHandler.ID,
                        base.slots.map { it.name }.toSet(),
                        mapOf(
                            AppCapabilityHandler.APP_ENTITY to app.packageName,
                            AppCapabilityHandler.CAPABILITY_ENTITY to capability.name,
                        ),
                    ),
                    card.text,
                )
            }
    }
}
