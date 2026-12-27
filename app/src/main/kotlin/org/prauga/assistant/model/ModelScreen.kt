// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.model

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.designsystem.components.PvotDialog
import com.prauga.pvot.designsystem.components.PvotDialogAction
import com.prauga.pvot.designsystem.components.PvotDialogActionStyle
import com.prauga.pvot.designsystem.components.PvotSubScreen
import com.prauga.pvot.designsystem.components.list.PvotListGroup
import com.prauga.pvot.designsystem.components.list.PvotListRow
import com.prauga.pvot.designsystem.components.list.PvotPreferenceRow
import com.prauga.pvot.designsystem.components.list.PvotSwitchRow
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R
import org.prauga.assistant.inference.api.ComputeBackend
import org.prauga.assistant.inference.api.ImportResult
import org.prauga.assistant.ui.GroupNote
import org.prauga.assistant.ui.Intro
import org.prauga.assistant.ui.destructiveRowColors
import org.prauga.assistant.ui.rememberLast
import org.prauga.assistant.understanding.model.Learning

@Composable
fun ModelScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ModelViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val learned by viewModel.learned.collectAsStateWithLifecycle()
    val learning by viewModel.learning.collectAsStateWithLifecycle()
    val learns by viewModel.learnsFromChoices.collectAsStateWithLifecycle()
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) viewModel.onEvent(ModelEvent.Import(uri))
        }
    PvotSubScreen(stringResource(R.string.model_title), onBack, modifier) {
        item(key = "intro") { Intro(stringResource(R.string.model_body)) }
        item(key = "models") {
            Models(
                state,
                onImport = { picker.launch(arrayOf(ANY_FILE)) },
                onRemove = { removing = it },
                onDismissOutcome = { viewModel.onEvent(ModelEvent.DismissOutcome) },
            )
        }
        if (state.models.isNotEmpty()) {
            item(key = "check") { Check(state.check) { viewModel.onEvent(ModelEvent.Check) } }
        }
        item(key = "learned") {
            Learned(learned, learning, learns, viewModel::onEvent)
        }
    }
    val target = state.models.firstOrNull { it.id == removing }
    val named = rememberLast(target)
    PvotDialog(
        visible = target != null,
        onDismissRequest = { removing = null },
        title = named?.let { stringResource(R.string.model_remove_title, it.name) },
        message = stringResource(R.string.model_remove_body),
        destructive = true,
    ) {
        PvotDialogAction(
            stringResource(R.string.model_remove),
            {
                target?.let { viewModel.onEvent(ModelEvent.Remove(it.id)) }
                removing = null
            },
            style = PvotDialogActionStyle.Destructive,
        )
        PvotDialogAction(stringResource(R.string.model_cancel), { removing = null })
    }
}

@Composable
private fun Models(
    state: ModelUiState,
    onImport: () -> Unit,
    onRemove: (String) -> Unit,
    onDismissOutcome: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
        PvotListGroup(title = stringResource(R.string.model_section)) {
            if (state.models.isEmpty() && !state.importing) {
                item { PvotListRow(title = stringResource(R.string.model_empty)) }
            }
            state.models.forEach { row -> item { ModelRow(row) { onRemove(row.id) } } }
            item {
                PvotPreferenceRow(
                    title = stringResource(R.string.model_import),
                    onClick = onImport,
                    enabled = !state.importing,
                    icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    showChevron = false,
                )
            }
        }
        if (state.importing) GroupNote(stringResource(R.string.model_importing))
        state.outcome?.let { Outcome(it, onDismissOutcome) }
        if (state.rejected > 0) {
            GroupNote(
                pluralStringResource(R.plurals.model_rejected, state.rejected, state.rejected),
            )
        }
    }
}

@Composable
private fun ModelRow(row: ModelRow, onRemove: () -> Unit) {
    val context = LocalContext.current
    val backend = row.backend?.let { stringResource(backendName(it)) }
    val status =
        when (row.status) {
            ModelStatus.NOT_LOADED -> stringResource(R.string.model_status_not_loaded)
            ModelStatus.LOADING ->
                backend?.let { stringResource(R.string.model_status_loading_on, it) }
                    ?: stringResource(R.string.model_status_loading)
            ModelStatus.LOADED ->
                backend?.let { stringResource(R.string.model_status_loaded_on, it) }
                    ?: stringResource(R.string.model_status_loaded)
            ModelStatus.FAILED -> stringResource(R.string.model_status_failed)
        }
    PvotListRow(
        title = { Text(row.name) },
        supportingText = {
            Column {
                Text(
                    stringResource(
                        R.string.model_size_status,
                        Formatter.formatShortFileSize(context, row.sizeBytes),
                        status,
                    ),
                    color =
                        if (row.status == ModelStatus.FAILED) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (row.onCpuInstead) Text(stringResource(R.string.model_cpu_instead))
                Text(
                    stringResource(
                        if (row.inUse) R.string.model_in_use else R.string.model_waiting,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
        trailing = {
            IconButton(onClick = onRemove) {
                Icon(
                    painterResource(R.drawable.ic_delete),
                    stringResource(R.string.model_remove_what, row.name),
                )
            }
        },
    )
}

@Composable
private fun Outcome(outcome: ImportResult, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val text =
        when (outcome) {
            is ImportResult.Imported -> stringResource(R.string.model_imported)
            ImportResult.UnsupportedFormat -> stringResource(R.string.model_unsupported)
            ImportResult.AlreadyExists -> stringResource(R.string.model_exists)
            is ImportResult.InsufficientSpace ->
                stringResource(
                    R.string.model_no_space,
                    Formatter.formatShortFileSize(context, outcome.requiredBytes),
                    Formatter.formatShortFileSize(context, outcome.availableBytes),
                )
            is ImportResult.Failed -> stringResource(R.string.model_failed)
        }
    Row(
        Modifier.padding(start = PvotSpacing.L),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color =
                if (outcome is ImportResult.Imported) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.dismiss)) }
    }
}

@Composable
private fun Check(check: ModelCheck, onCheck: () -> Unit) {
    val text =
        when (check) {
            ModelCheck.Idle -> null
            ModelCheck.Writing -> stringResource(R.string.model_check_writing)
            is ModelCheck.Written ->
                stringResource(R.string.model_check_written, check.text, check.millis)
            ModelCheck.Empty -> stringResource(R.string.model_check_nothing)
            ModelCheck.Rejected -> stringResource(R.string.model_check_rejected)
        }
    val failed = check == ModelCheck.Empty || check == ModelCheck.Rejected
    Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
        PvotListGroup {
            item {
                PvotPreferenceRow(
                    title = stringResource(R.string.model_check),
                    onClick = onCheck,
                    enabled = check != ModelCheck.Writing,
                    showChevron = false,
                )
            }
        }
        if (text != null) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color =
                    if (failed) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = PvotSpacing.L),
            )
        }
    }
}

/**
 * What Veya learned from the actions the user picked, whether it may learn more, and a way to
 * forget it.
 */
@Composable
private fun Learned(
    count: Int,
    learning: Learning?,
    learns: Boolean,
    onEvent: (ModelEvent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
        PvotListGroup(title = stringResource(R.string.model_learned_title)) {
            item {
                PvotSwitchRow(
                    title = stringResource(R.string.learn_from_choices),
                    summary = stringResource(R.string.learn_from_choices_summary),
                    checked = learns,
                    onCheckedChange = { onEvent(ModelEvent.LearnFromChoices(it)) },
                )
            }
            item {
                PvotListRow(
                    title = stringResource(R.string.model_forget),
                    onClick = { onEvent(ModelEvent.ForgetCorrections) },
                    enabled = count > 0 || learning != null,
                    colors = destructiveRowColors(),
                )
            }
        }
        GroupNote(
            if (count > 0) pluralStringResource(R.plurals.model_learned, count, count)
            else stringResource(R.string.model_learned_none),
        )
        learning?.let { GroupNote(learnedLine(it)) }
    }
}

@StringRes
private fun backendName(backend: ComputeBackend): Int =
    when (backend) {
        ComputeBackend.CPU -> R.string.model_backend_cpu
        ComputeBackend.GPU -> R.string.model_backend_gpu
        ComputeBackend.NPU -> R.string.model_backend_npu
    }

private const val ANY_FILE = "*/*"
