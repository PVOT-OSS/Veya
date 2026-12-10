// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.designsystem.components.PvotCard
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
    viewModel: VoiceSettingsViewModel = hiltViewModel(),
    role: AssistantRoleViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val roleState by role.state.collectAsStateWithLifecycle()
    rememberAssistantRoleEffects(role)
    val onEvent = viewModel::onEvent
    val sample = stringResource(R.string.voice_sample)
    Column(Modifier.fillMaxSize()) {
        PvotTopBar(title = stringResource(R.string.voice_title), onBack = onBack, backdrop = null)
        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.S),
        ) {
            if (roleState.checked) {
                item(key = "assistant") {
                    AssistantSection(roleState.held, state.screen, role::onEvent) {
                        onEvent(VoiceSettingsEvent.SetScreen(it))
                    }
                }
            }
            item(key = "input") {
                Section(stringResource(R.string.voice_input_title)) {
                    Body(
                        stringResource(
                            if (state.recognitionAvailable) R.string.voice_input_available
                            else R.string.voice_input_missing,
                        ),
                    )
                }
            }
            item(key = "lock") {
                Section(stringResource(R.string.lock_screen_title)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.lock_screen_switch),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = state.lockScreen,
                            onCheckedChange = { onEvent(VoiceSettingsEvent.SetLockScreen(it)) },
                        )
                    }
                    Body(
                        stringResource(
                            if (state.lockScreen) R.string.lock_screen_on
                            else R.string.lock_screen_off,
                        ),
                    )
                }
            }
            item(key = "replies") {
                Section(stringResource(R.string.speak_replies_title)) {
                    Body(stringResource(R.string.speak_replies_body))
                    Column(Modifier.selectableGroup()) {
                        SpeakReplies.entries.forEach { mode ->
                            Choice(
                                stringResource(mode.label()),
                                selected = state.speakReplies == mode,
                            ) {
                                onEvent(VoiceSettingsEvent.SetSpeakReplies(mode))
                            }
                        }
                    }
                }
            }
            item(key = "voice") {
                Section(stringResource(R.string.voice_choice_title)) {
                    if (state.voices.isEmpty()) {
                        Body(stringResource(R.string.voice_choice_none))
                    } else {
                        Column(Modifier.selectableGroup()) {
                            Choice(
                                stringResource(R.string.voice_choice_default),
                                selected = state.voice == null,
                            ) {
                                onEvent(VoiceSettingsEvent.ChooseVoice(null, sample))
                            }
                            state.voices.forEach { voice ->
                                Choice(
                                    voice.locale.displayName,
                                    detail = voice.name,
                                    selected = state.voice == voice.name,
                                ) {
                                    onEvent(VoiceSettingsEvent.ChooseVoice(voice.name, sample))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AssistantSection(
    held: Boolean?,
    screen: Boolean,
    onEvent: (AssistantRoleEvent) -> Unit,
    onScreen: (Boolean) -> Unit,
) {
    Section(stringResource(R.string.assistant_role_section)) {
        Body(
            stringResource(
                when (held) {
                    true -> R.string.assistant_role_held
                    false -> R.string.assistant_role_not_held
                    null -> R.string.assistant_role_unknown
                },
            ),
        )
        if (held == true) {
            TextButton(onClick = { onEvent(AssistantRoleEvent.Change) }) {
                Text(stringResource(R.string.assistant_role_change))
            }
        } else {
            Button(onClick = { onEvent(AssistantRoleEvent.Make) }) {
                Text(stringResource(R.string.assistant_role_title))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.screen_switch),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = screen, onCheckedChange = onScreen)
        }
        Body(stringResource(if (screen) R.string.screen_on else R.string.screen_off))
    }
}

private fun SpeakReplies.label(): Int =
    when (this) {
        SpeakReplies.ALWAYS -> R.string.speak_replies_always
        SpeakReplies.AFTER_VOICE -> R.string.speak_replies_after_voice
        SpeakReplies.NEVER -> R.string.speak_replies_never
    }

@Composable
private fun Choice(label: String, selected: Boolean, detail: String? = null, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = CHOICE_MIN_HEIGHT)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.padding(start = PvotSpacing.M)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private val CHOICE_MIN_HEIGHT = 48.dp

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    PvotCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.S),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun Body(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
