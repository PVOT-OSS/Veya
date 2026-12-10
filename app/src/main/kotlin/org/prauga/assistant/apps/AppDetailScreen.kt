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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.coreui.PvotEmptyContent
import com.prauga.pvot.designsystem.components.PvotSegmentedControl
import com.prauga.pvot.designsystem.components.list.PvotListGroup
import com.prauga.pvot.designsystem.components.list.PvotListRow
import com.prauga.pvot.designsystem.components.list.PvotSwitchRow
import com.prauga.pvot.designsystem.navigation.PvotTopBar
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.ui.GroupHeading
import org.prauga.assistant.ui.GroupNote

@Composable
fun AppDetailScreen(
    viewModel: AppsViewModel,
    packageName: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val row = state.apps.firstOrNull { it.packageName == packageName }
    Column(modifier.fillMaxSize()) {
        PvotTopBar(title = "", onBack = onBack, backdrop = null, compact = true)
        if (row == null) {
            PvotEmptyContent(stringResource(R.string.apps_gone))
            return@Column
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.L),
        ) {
            item(key = "header") { Header(row) }
            item(key = "access") { Access(row, viewModel::onEvent) }
            item(key = "jobs") { Jobs(row, viewModel::onEvent) }
            if (row.appActions.isNotEmpty()) {
                item(key = "appActions") {
                    Lines(stringResource(R.string.apps_detail_app_actions_title), row.appActions)
                }
            }
            if (row.shortcuts.isNotEmpty()) {
                item(key = "shortcuts") {
                    Lines(stringResource(R.string.apps_detail_shortcuts_title), row.shortcuts)
                }
            }
            if (row.supportsVeya) {
                item(key = "types") {
                    Lines(stringResource(R.string.apps_detail_types_title), row.dataTypes)
                }
                item(key = "actions") {
                    Lines(stringResource(R.string.apps_detail_actions_title), row.actions)
                }
            }
        }
    }
}

@Composable
private fun Header(row: AppRow) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(PvotSpacing.M),
    ) {
        AppIcon(row.packageName, size = HEADER_ICON)
        Text(
            row.label,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
    }
}

@Composable
private fun Access(row: AppRow, onEvent: (AppsEvent) -> Unit) {
    if (!row.supportsVeya) {
        GroupNote(stringResource(R.string.apps_detail_not_sdk))
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
        PvotListGroup {
            item {
                PvotSwitchRow(
                    title = stringResource(R.string.apps_detail_data),
                    summary = stringResource(R.string.apps_detail_data_hint),
                    checked = row.enabled,
                    onCheckedChange = { onEvent(AppsEvent.SetEnabled(row.packageName, it)) },
                )
            }
            if (row.enabled) {
                item {
                    PvotSwitchRow(
                        title = stringResource(R.string.apps_detail_actions),
                        summary = stringResource(R.string.apps_detail_actions_hint),
                        checked = row.runsActions,
                        onCheckedChange = { onEvent(AppsEvent.SetActions(row.packageName, it)) },
                    )
                }
                item {
                    NotifyingSwitch(
                        stringResource(R.string.apps_detail_notify),
                        stringResource(R.string.apps_detail_notify_hint),
                        row.notify,
                    ) {
                        onEvent(AppsEvent.SetNotify(row.packageName, it))
                    }
                }
                item {
                    NotifyingSwitch(
                        stringResource(R.string.apps_detail_suggest),
                        stringResource(R.string.apps_detail_suggest_hint),
                        row.suggest,
                    ) {
                        onEvent(AppsEvent.SetSuggest(row.packageName, it))
                    }
                }
            }
        }
        if (row.enabled) Limit(row, onEvent)
    }
}

@Composable
private fun Limit(row: AppRow, onEvent: (AppsEvent) -> Unit) {
    val levels = Sensitivity.entries
    Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
        GroupHeading(
            stringResource(R.string.apps_detail_limit),
            Modifier.padding(top = PvotSpacing.S),
        )
        PvotSegmentedControl(
            options = levels.map { sensitivityLabel(it) },
            selectedIndex = levels.indexOf(row.limit),
            onSelect = { onEvent(AppsEvent.SetLimit(row.packageName, levels[it])) },
            modifier = Modifier.fillMaxWidth(),
        )
        GroupNote(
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
    PvotSwitchRow(
        title = title,
        summary = hint,
        checked = checked,
        onCheckedChange = { on ->
            val needsPermission =
                on &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) != PackageManager.PERMISSION_GRANTED
            if (needsPermission) askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
            else onChange(on)
        },
    )
}

@Composable
private fun Jobs(row: AppRow, onEvent: (AppsEvent) -> Unit) {
    val title = stringResource(R.string.apps_detail_jobs_title)
    Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
        if (row.jobs.isEmpty()) {
            GroupHeading(title)
            GroupNote(stringResource(R.string.apps_detail_jobs_none))
            return@Column
        }
        PvotListGroup(title = title) {
            row.jobs.forEach { job ->
                item {
                    PvotListRow(
                        title = stringResource(job.capability.label),
                        supportingText =
                            if (job.phoneDefault) stringResource(R.string.apps_detail_job_default)
                            else null,
                        trailing = { Checkbox(checked = job.preferred, onCheckedChange = null) },
                        modifier =
                            Modifier.semantics {
                                role = Role.Checkbox
                                toggleableState = ToggleableState(job.preferred)
                            },
                        onClick = {
                            onEvent(
                                AppsEvent.SetPreferred(
                                    row.packageName,
                                    job.capability,
                                    !job.preferred,
                                ),
                            )
                        },
                    )
                }
            }
        }
        GroupNote(stringResource(R.string.apps_detail_jobs_hint))
    }
}

@Composable
private fun Lines(title: String, lines: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
        if (lines.isEmpty()) {
            GroupHeading(title)
            GroupNote(stringResource(R.string.apps_detail_nothing_declared))
            return@Column
        }
        PvotListGroup(title = title) {
            lines.forEach { line -> item { PvotListRow(title = line) } }
        }
    }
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

private val HEADER_ICON = 72.dp
