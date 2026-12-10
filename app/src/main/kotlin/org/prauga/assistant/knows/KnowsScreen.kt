// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.knows

import android.text.format.DateUtils
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.designsystem.components.PvotDialog
import com.prauga.pvot.designsystem.components.PvotDialogAction
import com.prauga.pvot.designsystem.components.PvotDialogActionStyle
import com.prauga.pvot.designsystem.components.list.PvotListGroup
import com.prauga.pvot.designsystem.components.list.PvotListRow
import com.prauga.pvot.designsystem.navigation.PvotTopBar
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R
import org.prauga.assistant.apps.AppIcon
import org.prauga.assistant.entry.ScreenSettings
import org.prauga.assistant.memory.PartOfDay
import org.prauga.assistant.ui.GroupHeading
import org.prauga.assistant.ui.GroupNote

/** Something kept that the user asked to delete, waiting for them to confirm. */
private class Deletion(val title: String, val body: String, val event: KnowsEvent)

@Composable
fun KnowsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: KnowsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pending by remember { mutableStateOf<Deletion?>(null) }
    val ask: (Deletion) -> Unit = { pending = it }
    Column(modifier.fillMaxSize()) {
        PvotTopBar(title = stringResource(R.string.knows_title), onBack = onBack, backdrop = null)
        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.L),
        ) {
            item(key = "intro") {
                Text(
                    stringResource(R.string.knows_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = PvotSpacing.L),
                )
            }
            item(key = "apps") { Apps(state.apps, ask) }
            item(key = "habits") { Habits(state.habits) }
            item(key = "stored") { Stored(state, ask) }
        }
    }
    Confirm(pending, onConfirm = viewModel::onEvent, onDismiss = { pending = null })
}

@Composable
private fun Apps(apps: List<AppKnowledge>, ask: (Deletion) -> Unit) {
    val title = stringResource(R.string.knows_apps_title)
    if (apps.isEmpty()) {
        Empty(title, stringResource(R.string.knows_apps_none))
        return
    }
    val body = stringResource(R.string.knows_forget_body)
    PvotListGroup(title = title) {
        apps.forEach { app ->
            item {
                val forget = stringResource(R.string.knows_forget_title, app.label)
                PvotListRow(
                    title = { Text(app.label) },
                    supportingText = { AppLines(app) },
                    leading = { AppIcon(app.packageName) },
                    trailing = {
                        DeleteButton(app.label) {
                            ask(Deletion(forget, body, KnowsEvent.ForgetApp(app.packageName)))
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun AppLines(app: AppKnowledge) {
    Column {
        app.reads.forEach { read ->
            val last = DateUtils.getRelativeTimeSpanString(read.lastReadAt).toString()
            Text(
                if (read.type == ScreenSettings.TYPE) {
                    stringResource(
                        R.string.knows_screen_line,
                        pluralStringResource(R.plurals.knows_times, read.reads, read.reads),
                        last,
                    )
                } else {
                    stringResource(
                        R.string.knows_read_line,
                        read.type,
                        pluralStringResource(R.plurals.knows_items, read.items, read.items),
                        last,
                    )
                },
            )
        }
        app.stored.forEach { stored ->
            Text(
                stringResource(
                    R.string.knows_stored_line,
                    stored.type,
                    pluralStringResource(R.plurals.knows_items, stored.items, stored.items),
                ),
            )
        }
        if (app.signals > 0) {
            Text(pluralStringResource(R.plurals.knows_signals_line, app.signals, app.signals))
        }
    }
}

@Composable
private fun Habits(habits: List<HabitShown>) {
    val title = stringResource(R.string.knows_habits_title)
    val body = stringResource(R.string.knows_habits_body)
    Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
        if (habits.isEmpty()) {
            Empty(title, stringResource(R.string.knows_habits_none))
        } else {
            PvotListGroup(title = title) {
                habits.forEach { habit ->
                    item {
                        PvotListRow(
                            title = habit.label ?: stringResource(R.string.knows_habit_unknown),
                            supportingText =
                                stringResource(
                                    R.string.knows_habit_line,
                                    pluralStringResource(
                                        R.plurals.knows_times,
                                        habit.count,
                                        habit.count,
                                    ),
                                    stringResource(partOfDayLabel(habit.usual)),
                                ),
                        )
                    }
                }
            }
        }
        GroupNote(body)
    }
}

@Composable
private fun Stored(state: KnowsUiState, ask: (Deletion) -> Unit) {
    val body = stringResource(R.string.knows_delete_body)
    val rows = storedRows(state)
    PvotListGroup(title = stringResource(R.string.knows_stored_title)) {
        rows.forEach { row ->
            item {
                val title = stringResource(R.string.knows_delete_title, row.title)
                PvotListRow(
                    title = row.title,
                    supportingText = row.summary,
                    trailing = {
                        if (row.kept) {
                            DeleteButton(row.title) { ask(Deletion(title, body, row.event)) }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun storedRows(state: KnowsUiState): List<StoredRow> {
    val me = state.myInformation
    return listOf(
        StoredRow(
            stringResource(R.string.knows_history),
            pluralStringResource(
                R.plurals.privacy_history_count,
                state.conversations,
                state.conversations,
            ),
            state.conversations > 0,
            KnowsEvent.DeleteHistory,
        ),
        StoredRow(
            stringResource(R.string.me_title),
            if (me.isEmpty) stringResource(R.string.knows_nothing)
            else
                pluralStringResource(
                    R.plurals.knows_me_summary,
                    me.relations.size,
                    me.card.name.ifBlank { stringResource(R.string.knows_no_name) },
                    me.relations.size,
                ),
            !me.isEmpty,
            KnowsEvent.DeleteMyInformation,
        ),
        StoredRow(
            stringResource(R.string.knows_preferred),
            counted(R.plurals.knows_preferred_summary, state.preferredApps),
            state.preferredApps > 0,
            KnowsEvent.ResetPreferredApps,
        ),
        StoredRow(
            stringResource(R.string.knows_habits),
            counted(R.plurals.knows_habits_summary, state.habits.size),
            state.habits.isNotEmpty(),
            KnowsEvent.ForgetHabits,
        ),
        StoredRow(
            stringResource(R.string.knows_learned),
            counted(R.plurals.knows_learned_summary, state.learned),
            state.learned > 0,
            KnowsEvent.ForgetLearned,
        ),
    )
}

private class StoredRow(
    val title: String,
    val summary: String,
    val kept: Boolean,
    val event: KnowsEvent,
)

@Composable
private fun counted(@PluralsRes plural: Int, count: Int): String =
    if (count == 0) stringResource(R.string.knows_nothing)
    else pluralStringResource(plural, count, count)

@Composable
private fun DeleteButton(what: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            painterResource(R.drawable.ic_delete),
            stringResource(R.string.knows_delete_what, what),
        )
    }
}

@Composable
private fun Empty(title: String, note: String) {
    Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
        GroupHeading(title)
        GroupNote(note)
    }
}

@Composable
private fun Confirm(pending: Deletion?, onConfirm: (KnowsEvent) -> Unit, onDismiss: () -> Unit) {
    PvotDialog(
        visible = pending != null,
        onDismissRequest = onDismiss,
        title = pending?.title,
        message = pending?.body,
        destructive = true,
    ) {
        PvotDialogAction(
            stringResource(R.string.knows_delete),
            {
                pending?.let { onConfirm(it.event) }
                onDismiss()
            },
            style = PvotDialogActionStyle.Destructive,
        )
        PvotDialogAction(stringResource(R.string.model_cancel), onDismiss)
    }
}

@StringRes
internal fun partOfDayLabel(part: PartOfDay): Int =
    when (part) {
        PartOfDay.MORNING -> R.string.habit_part_morning
        PartOfDay.AFTERNOON -> R.string.habit_part_afternoon
        PartOfDay.EVENING -> R.string.habit_part_evening
        PartOfDay.NIGHT -> R.string.habit_part_night
    }
