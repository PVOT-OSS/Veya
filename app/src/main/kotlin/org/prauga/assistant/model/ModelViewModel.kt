// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.model

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class ModelViewModel @Inject constructor(private val library: ModelLibrary) : ViewModel() {
    val state: StateFlow<ModelUiState> =
        library.state.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            ModelUiState(),
        )

    fun onEvent(event: ModelEvent) {
        when (event) {
            is ModelEvent.Import -> library.import(event.uri)
            is ModelEvent.Remove -> library.remove(event.id)
            ModelEvent.DismissOutcome -> library.dismissOutcome()
            ModelEvent.Check -> library.check()
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
