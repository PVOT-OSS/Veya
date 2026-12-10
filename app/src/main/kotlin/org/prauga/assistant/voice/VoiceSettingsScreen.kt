// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.designsystem.components.PvotSegmentedControl
import com.prauga.pvot.designsystem.components.list.PvotListGroup
import com.prauga.pvot.designsystem.components.list.PvotListRow
import com.prauga.pvot.designsystem.components.list.PvotPreferenceRow
import com.prauga.pvot.designsystem.components.list.PvotSwitchRow
import com.prauga.pvot.designsystem.navigation.PvotTopBar
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R
import org.prauga.assistant.entry.AssistantRoleEvent
import org.prauga.assistant.entry.AssistantRoleViewModel
import org.prauga.assistant.entry.rememberAssistantRoleEffects
import org.prauga.assistant.speech.SpeakReplies

@Composable
fun VoiceSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: VoiceSettingsViewModel = hiltViewModel(),
    role: AssistantRoleViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val roleState by role.state.collectAsStateWithLifecycle()
    rememberAssistantRoleEffects(role)
    val onEvent = viewModel::onEvent
    Column(modifier.fillMaxSize()) {
        PvotTopBar(title = stringResource(R.string.voice_title), onBack = onBack, backdrop = null)
        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.L),
        ) {
            item(key = "assistant") {
                PvotListGroup(title = stringResource(R.string.assistant_role_section)) {
                    if (roleState.checked) {
                        item {
                            PvotPreferenceRow(
                                title = stringResource(R.string.assistant_role_row),
                                value =
                                    stringResource(
                                        if (roleState.held == true) R.string.assistant_role_veya
                                        else R.string.assistant_role_other,
                                    ),
                                summary = stringResource(R.string.assistant_role_body),
                                onClick = {
                                    role.onEvent(
                                        if (roleState.held == true) AssistantRoleEvent.Change
                                        else AssistantRoleEvent.Make,
                                    )
                                },
                            )
                        }
                    }
                    item {
                        PvotSwitchRow(
                            title = stringResource(R.string.screen_switch),
                            summary = stringResource(R.string.screen_on),
                            checked = state.screen,
                            onCheckedChange = { onEvent(VoiceSettingsEvent.SetScreen(it)) },
                        )
                    }
                }
            }
            item(key = "listening") {
                PvotListGroup(title = stringResource(R.string.voice_input_title)) {
                    item {
                        PvotListRow(
                            title = stringResource(R.string.voice_input_row),
                            supportingText =
                                stringResource(
                                    if (state.recognitionAvailable) R.string.voice_input_available
                                    else R.string.voice_input_missing,
                                ),
                        )
                    }
                    item {
                        PvotSwitchRow(
                            title = stringResource(R.string.lock_screen_switch),
                            summary =
                                stringResource(
                                    if (state.lockScreen) R.string.lock_screen_on
                                    else R.string.lock_screen_off,
                                ),
                            checked = state.lockScreen,
                            onCheckedChange = { onEvent(VoiceSettingsEvent.SetLockScreen(it)) },
                        )
                    }
                }
            }
            item(key = "replies") { Replies(state, onEvent) }
        }
    }
}

@Composable
private fun Replies(state: VoiceSettingsUiState, onEvent: (VoiceSettingsEvent) -> Unit) {
    val sample = stringResource(R.string.voice_sample)
    val modes = SpeakReplies.entries
    Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
        Text(
            stringResource(R.string.speak_replies_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = PvotSpacing.L).semantics { heading() },
        )
        PvotSegmentedControl(
            options = modes.map { stringResource(it.label()) },
            selectedIndex = modes.indexOf(state.speakReplies),
            onSelect = { onEvent(VoiceSettingsEvent.SetSpeakReplies(modes[it])) },
            modifier = Modifier.fillMaxWidth(),
        )
        PvotListGroup {
            item {
                PvotListRow(
                    title = stringResource(R.string.voice_choice_default),
                    selected = state.voice == null,
                    onClick = { onEvent(VoiceSettingsEvent.ChooseVoice(null, sample)) },
                )
            }
            state.voices.forEach { voice ->
                item {
                    PvotListRow(
                        title = voice.locale.displayName,
                        supportingText = voice.name,
                        selected = state.voice == voice.name,
                        onClick = { onEvent(VoiceSettingsEvent.ChooseVoice(voice.name, sample)) },
                    )
                }
            }
        }
        if (state.voices.isEmpty()) {
            Text(
                stringResource(R.string.voice_choice_none),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = PvotSpacing.L),
            )
        }
    }
}

private fun SpeakReplies.label(): Int =
    when (this) {
        SpeakReplies.ALWAYS -> R.string.speak_replies_always
        SpeakReplies.AFTER_VOICE -> R.string.speak_replies_after_voice
        SpeakReplies.NEVER -> R.string.speak_replies_never
    }
