// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R
import org.prauga.assistant.entry.VeyaOrb

@Composable
fun ReminderCallScreen(
    state: ReminderCallUiState,
    onEvent: (ReminderCallEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(PvotSpacing.L),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                VeyaOrb(
                    level = state.level,
                    active = state.listening || state.stage == ReminderCallUiState.Stage.RINGING,
                    modifier = Modifier.size(ORB),
                )
                Spacer(Modifier.height(PvotSpacing.L))
                Text(
                    stringResource(
                        if (state.stage == ReminderCallUiState.Stage.RINGING)
                            R.string.reminder_call_incoming
                        else R.string.app_name,
                    ),
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                )
                if (state.time.isNotEmpty()) {
                    Text(
                        stringResource(R.string.reminder_call_time, state.time),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(PvotSpacing.L))
                Text(
                    state.reason,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag(REASON),
                )
                Heard(state)
            }
            Spacer(Modifier.height(PvotSpacing.L))
            if (state.stage == ReminderCallUiState.Stage.RINGING) Ringing(onEvent)
            else Talking(state, onEvent)
        }
    }
}

@Composable
private fun Heard(state: ReminderCallUiState) {
    val line =
        when {
            state.listening ->
                state.heard.ifEmpty { stringResource(R.string.reminder_call_listening) }
            state.unclear -> stringResource(R.string.reminder_call_hint)
            else -> return
        }
    Text(
        line,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = PvotSpacing.M),
    )
}

@Composable
private fun Ringing(onEvent: (ReminderCallEvent) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        Button(
            onClick = { onEvent(ReminderCallEvent.Decline) },
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            modifier = Modifier.heightIn(min = BUTTON_HEIGHT),
        ) {
            Text(stringResource(R.string.reminder_call_decline))
        }
        Button(
            onClick = { onEvent(ReminderCallEvent.Answer) },
            modifier = Modifier.heightIn(min = BUTTON_HEIGHT),
        ) {
            Text(stringResource(R.string.reminder_call_answer))
        }
    }
}

@Composable
private fun Talking(state: ReminderCallUiState, onEvent: (ReminderCallEvent) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalButton(
            onClick = { onEvent(ReminderCallEvent.Snooze) },
            modifier = Modifier.heightIn(min = BUTTON_HEIGHT),
        ) {
            Text(stringResource(R.string.reminder_call_snooze))
        }
        if (state.voice) {
            val (icon, label, event) =
                if (state.listening) {
                    Triple(
                        R.drawable.ic_stop,
                        R.string.action_stop_listening,
                        ReminderCallEvent.FinishListening,
                    )
                } else {
                    Triple(R.drawable.ic_mic, R.string.action_speak, ReminderCallEvent.Listen)
                }
            FilledIconButton(
                onClick = { onEvent(event) },
                modifier = Modifier.size(BUTTON_HEIGHT),
            ) {
                Icon(painterResource(icon), contentDescription = stringResource(label))
            }
        }
        Button(
            onClick = { onEvent(ReminderCallEvent.Done) },
            modifier = Modifier.heightIn(min = BUTTON_HEIGHT),
        ) {
            Text(stringResource(R.string.reminder_call_done_action))
        }
    }
}

internal const val REASON = "reminder_reason"
private val ORB = 160.dp
private val BUTTON_HEIGHT = 56.dp
