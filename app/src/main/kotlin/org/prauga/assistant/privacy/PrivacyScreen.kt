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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.designsystem.components.PvotDialog
import com.prauga.pvot.designsystem.components.PvotDialogAction
import com.prauga.pvot.designsystem.components.PvotDialogActionStyle
import com.prauga.pvot.designsystem.components.PvotSegmentedControl
import com.prauga.pvot.designsystem.components.list.PvotListGroup
import com.prauga.pvot.designsystem.components.list.PvotListRow
import com.prauga.pvot.designsystem.components.list.PvotPreferenceRow
import com.prauga.pvot.designsystem.navigation.PvotTopBar
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R
import org.prauga.assistant.memory.Retention
import org.prauga.assistant.ui.GroupHeading
import org.prauga.assistant.ui.GroupNote
import org.prauga.assistant.ui.destructiveRowColors

@Composable
fun PrivacyScreen(
    onBack: () -> Unit,
    onShowMyInformation: () -> Unit,
    onShowKnows: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PrivacyViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var deleting by rememberSaveable { mutableStateOf(false) }
    var forgetting by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxSize()) {
        PvotTopBar(title = stringResource(R.string.privacy_title), onBack = onBack, backdrop = null)
        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.L),
        ) {
            item(key = "intro") {
                Text(
                    stringResource(R.string.privacy_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = PvotSpacing.L),
                )
            }
            item(key = "kept") { Kept(onShowMyInformation, onShowKnows) }
            item(key = "history") {
                History(state, onEvent = viewModel::onEvent, onDelete = { deleting = true })
            }
            item(key = "habits") { Habits(state.habits, onForget = { forgetting = true }) }
        }
    }
    Confirm(
        visible = deleting,
        title = R.string.privacy_history_delete_title,
        body = R.string.privacy_history_delete_body,
        action = R.string.privacy_history_delete,
        onConfirm = { viewModel.onEvent(PrivacyEvent.DeleteHistory) },
        onDismiss = { deleting = false },
    )
    Confirm(
        visible = forgetting,
        title = R.string.privacy_habits_forget_title,
        body = R.string.privacy_habits_forget_body,
        action = R.string.privacy_habits_forget,
        onConfirm = { viewModel.onEvent(PrivacyEvent.ForgetHabits) },
        onDismiss = { forgetting = false },
    )
}

@Composable
private fun Kept(onShowMyInformation: () -> Unit, onShowKnows: () -> Unit) {
    PvotListGroup {
        item {
            PvotPreferenceRow(
                title = stringResource(R.string.me_title),
                summary = stringResource(R.string.privacy_me_summary),
                onClick = onShowMyInformation,
            )
        }
        item {
            PvotPreferenceRow(
                title = stringResource(R.string.knows_title),
                summary = stringResource(R.string.privacy_knows_summary),
                onClick = onShowKnows,
            )
        }
    }
}

@Composable
private fun History(state: PrivacyUiState, onEvent: (PrivacyEvent) -> Unit, onDelete: () -> Unit) {
    val periods = Retention.entries
    Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
        PvotListGroup(title = stringResource(R.string.privacy_history_title)) {
            item {
                PvotListRow(
                    title =
                        pluralStringResource(
                            R.plurals.privacy_history_count,
                            state.conversations,
                            state.conversations,
                        ),
                )
            }
            item {
                PvotListRow(
                    title = stringResource(R.string.privacy_history_delete),
                    onClick = onDelete,
                    enabled = state.conversations > 0,
                    colors = destructiveRowColors(),
                )
            }
        }
        GroupHeading(
            stringResource(R.string.privacy_keep),
            Modifier.padding(top = PvotSpacing.S),
        )
        PvotSegmentedControl(
            options = periods.map { stringResource(it.label()) },
            selectedIndex = periods.indexOf(state.retention),
            onSelect = { onEvent(PrivacyEvent.SetRetention(periods[it])) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Habits(habits: Int, onForget: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
        PvotListGroup(title = stringResource(R.string.knows_habits)) {
            item {
                PvotListRow(
                    title =
                        if (habits == 0) stringResource(R.string.knows_nothing)
                        else pluralStringResource(R.plurals.knows_habits_summary, habits, habits),
                )
            }
            item {
                PvotListRow(
                    title = stringResource(R.string.privacy_habits_forget),
                    onClick = onForget,
                    enabled = habits > 0,
                    colors = destructiveRowColors(),
                )
            }
        }
        GroupNote(stringResource(R.string.knows_habits_body))
    }
}

@Composable
private fun Confirm(
    visible: Boolean,
    title: Int,
    body: Int,
    action: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    PvotDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = stringResource(title),
        message = stringResource(body),
        destructive = true,
    ) {
        PvotDialogAction(
            stringResource(action),
            {
                onConfirm()
                onDismiss()
            },
            style = PvotDialogActionStyle.Destructive,
        )
        PvotDialogAction(stringResource(R.string.model_cancel), onDismiss)
    }
}

private fun Retention.label(): Int =
    when (this) {
        Retention.FOREVER -> R.string.privacy_keep_forever
        Retention.THREE_MONTHS -> R.string.privacy_keep_three_months
        Retention.THIRTY_DAYS -> R.string.privacy_keep_thirty_days
    }
