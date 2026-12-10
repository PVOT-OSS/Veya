// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.apps

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.coreui.PvotEmptyContent
import com.prauga.pvot.designsystem.components.PvotCard
import com.prauga.pvot.designsystem.components.PvotSegmentedControl
import com.prauga.pvot.designsystem.navigation.PvotTopBar
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R
import org.prauga.assistant.context.Sensitivity

@Composable
fun AppDetailScreen(viewModel: AppsViewModel, packageName: String, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val row = state.apps.firstOrNull { it.packageName == packageName }
    Column(Modifier.fillMaxSize()) {
        PvotTopBar(
            title = row?.label ?: stringResource(R.string.apps_title),
            onBack = onBack,
            backdrop = null,
        )
        if (row == null) {
            PvotEmptyContent(stringResource(R.string.apps_gone))
            return@Column
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.S),
        ) {
            item { AccessCard(row, viewModel::onEvent) }
            item { JobsCard(row, viewModel::onEvent) }
            if (row.appActions.isNotEmpty()) {
                item {
                    ListCard(stringResource(R.string.apps_detail_app_actions_title), row.appActions)
                }
            }
            if (row.shortcuts.isNotEmpty()) {
                item {
                    ListCard(stringResource(R.string.apps_detail_shortcuts_title), row.shortcuts)
                }
            }
            if (row.supportsVeya) {
                item { ListCard(stringResource(R.string.apps_detail_types_title), row.dataTypes) }
                item { ListCard(stringResource(R.string.apps_detail_actions_title), row.actions) }
            }
        }
    }
}

@Composable
private fun AccessCard(row: AppRow, onEvent: (AppsEvent) -> Unit) {
    DetailCard {
        if (!row.supportsVeya) {
            Note(stringResource(R.string.apps_detail_not_sdk))
            return@DetailCard
        }
        SwitchRow(
            stringResource(R.string.apps_detail_data),
            stringResource(R.string.apps_detail_data_hint),
            row.enabled,
        ) {
            onEvent(AppsEvent.SetEnabled(row.packageName, it))
        }
        if (!row.enabled) return@DetailCard
        SwitchRow(
            stringResource(R.string.apps_detail_actions),
            stringResource(R.string.apps_detail_actions_hint),
            row.runsActions,
        ) {
            onEvent(AppsEvent.SetActions(row.packageName, it))
        }
        NotifyingSwitch(
            stringResource(R.string.apps_detail_notify),
            stringResource(R.string.apps_detail_notify_hint),
            row.notify,
        ) {
            onEvent(AppsEvent.SetNotify(row.packageName, it))
        }
        NotifyingSwitch(
            stringResource(R.string.apps_detail_suggest),
            stringResource(R.string.apps_detail_suggest_hint),
            row.suggest,
        ) {
            onEvent(AppsEvent.SetSuggest(row.packageName, it))
        }
        Text(
            stringResource(R.string.apps_detail_limit),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val levels = Sensitivity.entries
        PvotSegmentedControl(
            levels.map { sensitivityLabel(it) },
            levels.indexOf(row.limit),
            { index -> onEvent(AppsEvent.SetLimit(row.packageName, levels[index])) },
        )
        Note(
            row.declaredCeiling?.let {
                stringResource(R.string.apps_detail_declared_ceiling, sensitivityLabel(it))
            } ?: stringResource(R.string.apps_detail_ceiling_unknown),
        )
    }
}

/** A switch that, turned on, first asks for the notification permission where Android needs it. */
@Composable
private fun NotifyingSwitch(
    title: String,
    hint: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val askToNotify =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) onChange(true)
        }
    val context = LocalContext.current
    SwitchRow(title, hint, checked) { on ->
        val needsPermission =
            on &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        else onChange(on)
    }
}

@Composable
private fun JobsCard(row: AppRow, onEvent: (AppsEvent) -> Unit) {
    DetailCard {
        Title(stringResource(R.string.apps_detail_jobs_title))
        if (row.jobs.isEmpty()) {
            Note(stringResource(R.string.apps_detail_jobs_none))
            return@DetailCard
        }
        Note(stringResource(R.string.apps_detail_jobs_hint))
        row.jobs.forEach { job ->
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = ROW_MIN_HEIGHT)
                    .toggleable(
                        value = job.preferred,
                        role = Role.Checkbox,
                        onValueChange = {
                            onEvent(AppsEvent.SetPreferred(row.packageName, job.capability, it))
                        },
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(job.capability.label),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (job.phoneDefault) Note(stringResource(R.string.apps_detail_job_default))
                }
                Checkbox(checked = job.preferred, onCheckedChange = null)
            }
        }
    }
}

@Composable
private fun ListCard(title: String, lines: List<String>) {
    DetailCard {
        Title(title)
        if (lines.isEmpty()) {
            Note(stringResource(R.string.apps_detail_nothing_declared))
        } else {
            lines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
        }
    }
}

@Composable
private fun DetailCard(content: @Composable () -> Unit) {
    PvotCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.S),
        ) {
            content()
        }
    }
}

@Composable
private fun SwitchRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = ROW_MIN_HEIGHT)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Note(hint)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun Title(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { heading() },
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

@Composable
internal fun sensitivityLabel(sensitivity: Sensitivity): String =
    stringResource(
        when (sensitivity) {
            Sensitivity.PUBLIC -> R.string.sensitivity_public
            Sensitivity.PERSONAL -> R.string.sensitivity_personal
            Sensitivity.SENSITIVE -> R.string.sensitivity_sensitive
        },
    )

private val ROW_MIN_HEIGHT = 48.dp
