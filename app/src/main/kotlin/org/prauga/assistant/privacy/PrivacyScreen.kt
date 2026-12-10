// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.privacy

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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.designsystem.components.PvotCard
import com.prauga.pvot.designsystem.components.PvotDialog
import com.prauga.pvot.designsystem.components.PvotDialogAction
import com.prauga.pvot.designsystem.components.PvotDialogActionStyle
import com.prauga.pvot.designsystem.components.PvotSegmentedControl
import com.prauga.pvot.designsystem.navigation.PvotTopBar
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R
import org.prauga.assistant.memory.Retention

@Composable
fun PrivacyScreen(
    onBack: () -> Unit,
    onShowMyInformation: () -> Unit,
    onShowKnows: () -> Unit,
    viewModel: PrivacyViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var deleting by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        PvotTopBar(title = stringResource(R.string.privacy_title), onBack = onBack, backdrop = null)
        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.S),
        ) {
            item {
                Text(
                    stringResource(R.string.privacy_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                LinkCard(
                    stringResource(R.string.me_title),
                    stringResource(R.string.privacy_me_summary),
                    onShowMyInformation,
                )
            }
            item {
                LinkCard(
                    stringResource(R.string.knows_title),
                    stringResource(R.string.privacy_knows_summary),
                    onShowKnows,
                )
            }
            item {
                HistoryCard(
                    state,
                    onRetention = { viewModel.onEvent(PrivacyEvent.SetRetention(it)) },
                    onDelete = { deleting = true },
                )
            }
            item { HabitsCard(state.habits) { viewModel.onEvent(PrivacyEvent.ForgetHabits) } }
        }
    }
    PvotDialog(
        visible = deleting,
        onDismissRequest = { deleting = false },
        title = stringResource(R.string.privacy_history_delete_title),
        message = stringResource(R.string.privacy_history_delete_body),
        destructive = true,
    ) {
        PvotDialogAction(
            stringResource(R.string.privacy_history_delete),
            {
                viewModel.onEvent(PrivacyEvent.DeleteHistory)
                deleting = false
            },
            style = PvotDialogActionStyle.Destructive,
        )
        PvotDialogAction(stringResource(R.string.model_cancel), { deleting = false })
    }
}

@Composable
private fun HistoryCard(
    state: PrivacyUiState,
    onRetention: (Retention) -> Unit,
    onDelete: () -> Unit,
) {
    val periods = Retention.entries
    val labels = periods.map {
        stringResource(
            when (it) {
                Retention.FOREVER -> R.string.privacy_keep_forever
                Retention.THREE_MONTHS -> R.string.privacy_keep_three_months
                Retention.THIRTY_DAYS -> R.string.privacy_keep_thirty_days
            },
        )
    }
    PvotCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.S),
        ) {
            Text(
                stringResource(R.string.privacy_history_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                pluralStringResource(
                    R.plurals.privacy_history_count,
                    state.conversations,
                    state.conversations,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.privacy_keep),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PvotSegmentedControl(
                labels,
                periods.indexOf(state.retention),
                { onRetention(periods[it]) },
            )
            TextButton(onClick = onDelete, enabled = state.conversations > 0) {
                Text(stringResource(R.string.privacy_history_delete))
            }
        }
    }
}

@Composable
private fun HabitsCard(habits: Int, onForget: () -> Unit) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    PvotCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.S),
        ) {
            Text(
                stringResource(R.string.knows_habits),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(R.string.knows_habits_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                if (habits == 0) stringResource(R.string.knows_nothing)
                else pluralStringResource(R.plurals.knows_habits_summary, habits, habits),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { confirming = true }, enabled = habits > 0) {
                Text(stringResource(R.string.privacy_habits_forget))
            }
        }
    }
    PvotDialog(
        visible = confirming,
        onDismissRequest = { confirming = false },
        title = stringResource(R.string.privacy_habits_forget_title),
        message = stringResource(R.string.privacy_habits_forget_body),
        destructive = true,
    ) {
        PvotDialogAction(
            stringResource(R.string.privacy_habits_forget),
            {
                onForget()
                confirming = false
            },
            style = PvotDialogActionStyle.Destructive,
        )
        PvotDialogAction(stringResource(R.string.model_cancel), { confirming = false })
    }
}

@Composable
internal fun LinkCard(title: String, summary: String, onClick: () -> Unit) {
    PvotCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Column(
            Modifier.padding(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.XS),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
