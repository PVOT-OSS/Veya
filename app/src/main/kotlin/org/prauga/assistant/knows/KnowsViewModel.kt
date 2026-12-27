// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.knows

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.prauga.assistant.IoDispatcher
import org.prauga.assistant.LearnedCorrections
import org.prauga.assistant.capabilities.PreferredApps
import org.prauga.assistant.context.MyInformationStore
import org.prauga.assistant.context.ReminderStore
import org.prauga.assistant.intent.LanguageEngines
import org.prauga.assistant.memory.DonatedContextStore
import org.prauga.assistant.memory.HistoryRetention
import org.prauga.assistant.memory.RoomAccessLog
import org.prauga.assistant.memory.RoomHabits
import org.prauga.assistant.platform.binder.SignalStore
import org.prauga.assistant.platform.binder.VocabularyStore

@HiltViewModel
class KnowsViewModel
@Inject
constructor(
    private val accessLog: RoomAccessLog,
    private val donated: DonatedContextStore,
    private val retention: HistoryRetention,
    private val myInformation: MyInformationStore,
    private val preferredApps: PreferredApps,
    private val signals: SignalStore,
    private val learned: LearnedCorrections,
    private val habits: RoomHabits,
    private val reminders: ReminderStore,
    engines: LanguageEngines,
    vocabulary: VocabularyStore,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {
    private val apps =
        combine(accessLog.summary, donated.stored, vocabulary.apps, signals.signals, ::appKnowledge)
            .flowOn(io)

    val state: StateFlow<KnowsUiState> =
        combine(
                apps,
                retention.count.flowOn(io),
                myInformation.current,
                preferredApps.all,
                combine(learned.learned, learned.learning, ::Pair),
            ) { apps, conversations, me, preferred, (taught, learning) ->
                KnowsUiState(apps, conversations, me, preferred.size, taught, learning)
            }
            .combine(
                habits.habits
                    .map { list -> habitsShown(list) { engines().label(it.intentId, it.action) } }
                    .flowOn(io),
            ) { state, shown ->
                state.copy(habits = shown)
            }
            .combine(reminders.current) { state, list -> state.copy(reminders = list) }
            .combine(
                learned.taught
                    .map { list -> taughtShown(list) { engines().label(it.intentId, it.fixed) } }
                    .flowOn(io),
            ) { state, taught ->
                state.copy(taught = taught)
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                KnowsUiState(loading = true),
            )

    fun onEvent(event: KnowsEvent) {
        when (event) {
            is KnowsEvent.ForgetApp ->
                viewModelScope.launch {
                    withContext(io) {
                        accessLog.forget(event.packageName)
                        donated.removeAll(event.packageName)
                        signals.forget(event.packageName)
                    }
                }
            KnowsEvent.DeleteHistory ->
                viewModelScope.launch { withContext(io) { retention.deleteEverything() } }
            KnowsEvent.DeleteMyInformation ->
                viewModelScope.launch { withContext(io) { myInformation.clear() } }
            KnowsEvent.ResetPreferredApps -> preferredApps.clear()
            KnowsEvent.ForgetLearned ->
                viewModelScope.launch { withContext(io) { learned.forget() } }
            is KnowsEvent.ForgetTaught -> learned.forget(event.text)
            KnowsEvent.ForgetHabits -> viewModelScope.launch { withContext(io) { habits.clear() } }
            is KnowsEvent.DeleteReminder ->
                viewModelScope.launch { withContext(io) { reminders.remove(event.id) } }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
