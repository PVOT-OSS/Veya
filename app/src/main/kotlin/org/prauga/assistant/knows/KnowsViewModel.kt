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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.prauga.assistant.IoDispatcher
import org.prauga.assistant.capabilities.PreferredApps
import org.prauga.assistant.context.MyInformationStore
import org.prauga.assistant.memory.DonatedContextStore
import org.prauga.assistant.memory.HistoryRetention
import org.prauga.assistant.memory.RoomAccessLog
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
    vocabulary: VocabularyStore,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {
    private val apps =
        combine(accessLog.summary, donated.stored, vocabulary.apps, ::appKnowledge).flowOn(io)

    val state: StateFlow<KnowsUiState> =
        combine(apps, retention.count.flowOn(io), myInformation.current, preferredApps.all) {
                apps,
                conversations,
                me,
                preferred ->
                KnowsUiState(apps, conversations, me, preferred.size)
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                KnowsUiState(),
            )

    fun onEvent(event: KnowsEvent) {
        when (event) {
            is KnowsEvent.ForgetApp ->
                viewModelScope.launch {
                    withContext(io) {
                        accessLog.forget(event.packageName)
                        donated.removeAll(event.packageName)
                    }
                }
            KnowsEvent.DeleteHistory ->
                viewModelScope.launch { withContext(io) { retention.deleteEverything() } }
            KnowsEvent.DeleteMyInformation ->
                viewModelScope.launch { withContext(io) { myInformation.clear() } }
            KnowsEvent.ResetPreferredApps -> preferredApps.clear()
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
