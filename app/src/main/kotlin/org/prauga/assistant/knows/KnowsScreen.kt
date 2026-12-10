// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.knows

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import com.prauga.pvot.designsystem.navigation.PvotTopBar
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R
import org.prauga.assistant.entry.ScreenSettings
import org.prauga.assistant.memory.PartOfDay

@Composable
fun KnowsScreen(onBack: () -> Unit, viewModel: KnowsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var forgetting by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        PvotTopBar(title = stringResource(R.string.knows_title), onBack = onBack, backdrop = null)
        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.S),
        ) {
            item { Note(stringResource(R.string.knows_body)) }
            item { Section(stringResource(R.string.knows_apps_title)) }
            if (state.apps.isEmpty()) item { Note(stringResource(R.string.knows_apps_none)) }
            items(state.apps, key = { it.packageName }) { app ->
                AppCard(app) { forgetting = app.packageName }
            }
            item { Section(stringResource(R.string.knows_habits_title)) }
            item { Note(stringResource(R.string.knows_habits_body)) }
            if (state.habits.isEmpty()) item { Note(stringResource(R.string.knows_habits_none)) }
            items(state.habits, key = { it.key }) { HabitCard(it) }
            item { Section(stringResource(R.string.knows_stored_title)) }
            item {
                StoredRow(
                    stringResource(R.string.knows_history),
                    pluralStringResource(
                        R.plurals.privacy_history_count,
                        state.conversations,
                        state.conversations,
                    ),
                    enabled = state.conversations > 0,
                ) {
                    viewModel.onEvent(KnowsEvent.DeleteHistory)
                }
            }
            item {
                val me = state.myInformation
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
                    enabled = !me.isEmpty,
                ) {
                    viewModel.onEvent(KnowsEvent.DeleteMyInformation)
                }
            }
            item {
                StoredRow(
                    stringResource(R.string.knows_preferred),
                    if (state.preferredApps == 0) stringResource(R.string.knows_nothing)
                    else
                        pluralStringResource(
                            R.plurals.knows_preferred_summary,
                            state.preferredApps,
                            state.preferredApps,
                        ),
                    enabled = state.preferredApps > 0,
                ) {
                    viewModel.onEvent(KnowsEvent.ResetPreferredApps)
                }
            }
            item {
                StoredRow(
                    stringResource(R.string.knows_habits),
                    if (state.habits.isEmpty()) stringResource(R.string.knows_nothing)
                    else
                        pluralStringResource(
                            R.plurals.knows_habits_summary,
                            state.habits.size,
                            state.habits.size,
                        ),
                    enabled = state.habits.isNotEmpty(),
                ) {
                    viewModel.onEvent(KnowsEvent.ForgetHabits)
                }
            }
            item {
                StoredRow(
                    stringResource(R.string.knows_learned),
                    if (state.learned == 0) stringResource(R.string.knows_nothing)
                    else
                        pluralStringResource(
                            R.plurals.knows_learned_summary,
                            state.learned,
                            state.learned,
                        ),
                    enabled = state.learned > 0,
                ) {
                    viewModel.onEvent(KnowsEvent.ForgetLearned)
                }
            }
        }
    }
    val target = state.apps.firstOrNull { it.packageName == forgetting }
    PvotDialog(
        visible = target != null,
        onDismissRequest = { forgetting = null },
        title = target?.let { stringResource(R.string.knows_forget_title, it.label) },
        message = stringResource(R.string.knows_forget_body),
        destructive = true,
    ) {
        PvotDialogAction(
            stringResource(R.string.knows_delete),
            {
                target?.let { viewModel.onEvent(KnowsEvent.ForgetApp(it.packageName)) }
                forgetting = null
            },
            style = PvotDialogActionStyle.Destructive,
        )
        PvotDialogAction(stringResource(R.string.model_cancel), { forgetting = null })
    }
}

@Composable
private fun AppCard(app: AppKnowledge, onForget: () -> Unit) {
    PvotCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.XS),
        ) {
            Text(app.label, style = MaterialTheme.typography.titleMedium)
            app.reads.forEach { read ->
                val last = DateUtils.getRelativeTimeSpanString(read.lastReadAt).toString()
                Note(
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
                Note(
                    stringResource(
                        R.string.knows_stored_line,
                        stored.type,
                        pluralStringResource(R.plurals.knows_items, stored.items, stored.items),
                    ),
                )
            }
            if (app.signals > 0) {
                Note(pluralStringResource(R.plurals.knows_signals_line, app.signals, app.signals))
            }
            TextButton(onClick = onForget) { Text(stringResource(R.string.knows_delete)) }
        }
    }
}

@Composable
private fun HabitCard(habit: HabitShown) {
    PvotCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(horizontal = PvotSpacing.L, vertical = PvotSpacing.M),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.XS),
        ) {
            Text(
                habit.label ?: stringResource(R.string.knows_habit_unknown),
                style = MaterialTheme.typography.titleSmall,
            )
            Note(
                stringResource(
                    R.string.knows_habit_line,
                    pluralStringResource(R.plurals.knows_times, habit.count, habit.count),
                    stringResource(partOfDayLabel(habit.usual)),
                ),
            )
        }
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

@Composable
private fun StoredRow(title: String, summary: String, enabled: Boolean, onDelete: () -> Unit) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    PvotCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(start = PvotSpacing.L),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = PvotSpacing.M)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Note(summary)
            }
            TextButton(onClick = { confirming = true }, enabled = enabled) {
                Text(stringResource(R.string.knows_delete))
            }
        }
    }
    PvotDialog(
        visible = confirming,
        onDismissRequest = { confirming = false },
        title = stringResource(R.string.knows_delete_title, title),
        message = stringResource(R.string.knows_delete_body),
        destructive = true,
    ) {
        PvotDialogAction(
            stringResource(R.string.knows_delete),
            {
                onDelete()
                confirming = false
            },
            style = PvotDialogActionStyle.Destructive,
        )
        PvotDialogAction(stringResource(R.string.model_cancel), { confirming = false })
    }
}

@Composable
private fun Section(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = PvotSpacing.M).semantics { heading() },
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
