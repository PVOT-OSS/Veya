// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.privacy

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
import org.prauga.assistant.memory.HistoryRetention
import org.prauga.assistant.memory.RoomHabits

@HiltViewModel
class PrivacyViewModel
@Inject
constructor(
    private val retention: HistoryRetention,
    private val habits: RoomHabits,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {
    val state: StateFlow<PrivacyUiState> =
        combine(
                retention.period,
                retention.count.flowOn(io),
                habits.habits.map { it.size }.flowOn(io),
                ::PrivacyUiState,
            )
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                PrivacyUiState(loading = true),
            )

    fun onEvent(event: PrivacyEvent) {
        when (event) {
            is PrivacyEvent.SetRetention -> {
                retention.set(event.retention)
                viewModelScope.launch { withContext(io) { retention.prune() } }
            }
            PrivacyEvent.DeleteHistory ->
                viewModelScope.launch { withContext(io) { retention.deleteEverything() } }
            PrivacyEvent.ForgetHabits ->
                viewModelScope.launch { withContext(io) { habits.clear() } }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
