// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.model

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.designsystem.components.PvotCard
import com.prauga.pvot.designsystem.components.PvotDialog
import com.prauga.pvot.designsystem.components.PvotDialogAction
import com.prauga.pvot.designsystem.components.PvotDialogActionStyle
import com.prauga.pvot.designsystem.navigation.PvotTopBar
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R
import org.prauga.assistant.inference.api.ComputeBackend
import org.prauga.assistant.inference.api.ImportResult

@Composable
fun ModelScreen(onBack: () -> Unit, viewModel: ModelViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val learned by viewModel.learned.collectAsStateWithLifecycle()
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) viewModel.onEvent(ModelEvent.Import(uri))
        }
    Column(Modifier.fillMaxSize()) {
        PvotTopBar(title = stringResource(R.string.model_title), onBack = onBack, backdrop = null)
        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.M),
        ) {
            item {
                Text(
                    stringResource(R.string.model_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.models.isEmpty() && !state.importing) {
                item {
                    Text(
                        stringResource(R.string.model_empty),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            items(state.models, key = { it.id }) { row -> ModelCard(row) { removing = row.id } }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
                    Button(
                        onClick = { picker.launch(arrayOf(ANY_FILE)) },
                        enabled = !state.importing,
                    ) {
                        Text(stringResource(R.string.model_import))
                    }
                    if (state.importing) {
                        Text(
                            stringResource(R.string.model_importing),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    state.outcome?.let {
                        Outcome(it) { viewModel.onEvent(ModelEvent.DismissOutcome) }
                    }
                    if (state.models.isNotEmpty()) {
                        Check(state.check) { viewModel.onEvent(ModelEvent.Check) }
                    }
                    if (state.rejected > 0) {
                        Text(
                            pluralStringResource(
                                R.plurals.model_rejected,
                                state.rejected,
                                state.rejected,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item { Learned(learned) { viewModel.onEvent(ModelEvent.ForgetCorrections) } }
        }
    }
    val target = state.models.firstOrNull { it.id == removing }
    PvotDialog(
        visible = target != null,
        onDismissRequest = { removing = null },
        title = target?.let { stringResource(R.string.model_remove_title, it.name) },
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
private fun ModelCard(row: ModelRow, onRemove: () -> Unit) {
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
    PvotCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(PvotSpacing.L), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(PvotSpacing.XS),
            ) {
                Text(row.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(
                        R.string.model_size_status,
                        Formatter.formatShortFileSize(context, row.sizeBytes),
                        status,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color =
                        if (row.status == ModelStatus.FAILED) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (row.onCpuInstead) {
                    Text(
                        stringResource(R.string.model_cpu_instead),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    stringResource(
                        if (row.inUse) R.string.model_in_use else R.string.model_waiting,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            TextButton(onClick = onRemove) { Text(stringResource(R.string.model_remove)) }
        }
    }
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
    Row(verticalAlignment = Alignment.CenterVertically) {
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
    OutlinedButton(onClick = onCheck, enabled = check != ModelCheck.Writing) {
        Text(stringResource(R.string.model_check))
    }
    val text =
        when (check) {
            ModelCheck.Idle -> null
            ModelCheck.Writing -> stringResource(R.string.model_check_writing)
            is ModelCheck.Written ->
                stringResource(R.string.model_check_written, check.text, check.millis)
            ModelCheck.Empty -> stringResource(R.string.model_check_nothing)
            ModelCheck.Rejected -> stringResource(R.string.model_check_rejected)
        }
    if (text != null) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color =
                if (check == ModelCheck.Empty || check == ModelCheck.Rejected)
                    MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** What Veya learned from the actions the user picked, and a way to forget it. */
@Composable
private fun Learned(count: Int, onForget: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
        Text(
            if (count > 0) pluralStringResource(R.plurals.model_learned, count, count)
            else stringResource(R.string.model_learned_none),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = onForget, enabled = count > 0) {
            Text(stringResource(R.string.model_forget))
        }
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
