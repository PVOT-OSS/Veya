// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.apps

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import org.prauga.assistant.IoDispatcher
import org.prauga.assistant.capabilities.CapabilityRepository
import org.prauga.assistant.capabilities.PreferredApps
import org.prauga.assistant.context.ContextEngine
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.platform.android.shortcuts.AppDeclared
import org.prauga.assistant.platform.android.shortcuts.InstalledShortcuts
import org.prauga.assistant.platform.binder.ActionStore
import org.prauga.assistant.platform.binder.IntegrationGrants
import org.prauga.assistant.platform.binder.LiveProviders
import org.prauga.assistant.platform.binder.SignalNotificationSettings
import org.prauga.assistant.platform.binder.VocabularyStore
import org.prauga.assistant.understanding.ActionCards
import org.prauga.assistant.understanding.Lexicon

@HiltViewModel
class AppsViewModel
@Inject
constructor(
    capabilities: CapabilityRepository,
    private val live: LiveProviders,
    private val grants: IntegrationGrants,
    private val preferredApps: PreferredApps,
    private val notifications: SignalNotificationSettings,
    actions: ActionStore,
    vocabulary: VocabularyStore,
    engine: ContextEngine,
    shortcuts: InstalledShortcuts,
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher io: CoroutineDispatcher,
) : ViewModel() {
    private val installed = flow {
        emit(shortcuts.read() to appActionNames())
    }
        .flowOn(io)
        .onStart { emit(emptyList<AppDeclared>() to emptyMap()) }

    private val declared =
        combine(actions.apps, vocabulary.apps, engine.providers, installed) {
            declaredActions,
            types,
            providers,
            (declaredShortcuts, names) ->
            DeclaredByApps(
                declaredActions,
                types,
                providers.values.map { it.descriptor }.filter(live::isLive),
                declaredShortcuts,
                names,
            )
        }

    /** The names, in the phone's languages, of the App Actions Veya understands. */
    private fun appActionNames(): Map<String, String> {
        val locales = context.resources.configuration.locales
        val lexicon = Lexicon.load((0 until locales.size()).map { locales[it] })
        return lexicon.cardIds
            .filter { it.startsWith(ActionCards.APP_ACTIONS) }
            .mapNotNull { id -> ActionCards.ofLexicon(lexicon, id)?.let { id to it.says } }
            .toMap()
    }

    val state: StateFlow<AppsUiState> =
        combine(
                capabilities.map,
                live.available,
                grants.all,
                preferredApps.all,
                declared,
                ::appsState,
            )
            .combine(notifications.enabled) { state, notifying ->
                state.copy(apps = state.apps.map { it.copy(notify = it.packageName in notifying) })
            }
            .combine(notifications.suggesting) { state, suggesting ->
                state.copy(
                    apps = state.apps.map { it.copy(suggest = it.packageName in suggesting) },
                )
            }
            .combine(live.refusing) { state, refusing ->
                state.copy(
                    apps = state.apps.map { it.copy(refuses = it.packageName in refusing) },
                )
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                AppsUiState(),
            )

    fun onEvent(event: AppsEvent) {
        when (event) {
            is AppsEvent.SetEnabled -> {
                val current = grants.grant(event.packageName)
                val limit =
                    if (event.enabled) maxOf(current.maxSensitivity, Sensitivity.PERSONAL)
                    else current.maxSensitivity
                grants.set(
                    event.packageName,
                    current.copy(enabled = event.enabled, maxSensitivity = limit),
                )
                if (event.enabled) live.warmUp()
            }
            is AppsEvent.SetActions -> {
                val current = grants.grant(event.packageName)
                grants.set(event.packageName, current.copy(actions = event.allowed))
            }
            is AppsEvent.SetNotify -> notifications.set(event.packageName, event.notify)
            is AppsEvent.SetSuggest -> notifications.setSuggest(event.packageName, event.suggest)
            is AppsEvent.SetLimit -> {
                val current = grants.grant(event.packageName)
                grants.set(event.packageName, current.copy(maxSensitivity = event.limit))
                live.invalidate(event.packageName)
            }
            is AppsEvent.SetPreferred -> {
                val current = preferredApps.of(event.capability)
                val chosen =
                    when {
                        event.preferred -> event.packageName
                        current == event.packageName -> null
                        else -> current
                    }
                if (chosen != current) preferredApps.set(event.capability, chosen)
            }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
