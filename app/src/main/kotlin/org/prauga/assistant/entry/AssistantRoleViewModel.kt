// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.prauga.assistant.IoDispatcher

@HiltViewModel
class AssistantRoleViewModel
@Inject
constructor(
    private val role: AssistantRole,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {
    private val current = MutableStateFlow(AssistantRoleUiState())
    val state: StateFlow<AssistantRoleUiState> = current.asStateFlow()

    private val effects = Channel<AssistantRoleEffect>(Channel.BUFFERED)
    val effect: Flow<AssistantRoleEffect> = effects.receiveAsFlow()

    fun onEvent(event: AssistantRoleEvent) {
        viewModelScope.launch {
            when (event) {
                AssistantRoleEvent.Check -> check()
                AssistantRoleEvent.Make -> {
                    val request = withContext(io) { role.request() }
                    effects.send(
                        request?.let(AssistantRoleEffect::Request)
                            ?: AssistantRoleEffect.OpenSettings,
                    )
                }
                AssistantRoleEvent.Change -> effects.send(AssistantRoleEffect.OpenSettings)
                AssistantRoleEvent.Requested ->
                    if (!check()) effects.send(AssistantRoleEffect.OpenSettings)
            }
        }
    }

    /** True when Veya holds the role. */
    private suspend fun check(): Boolean {
        val held = withContext(io) { role.isHeld() }
        current.value = AssistantRoleUiState(checked = true, held = held)
        return held == true
    }
}
