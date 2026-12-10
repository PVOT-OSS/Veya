// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.coreui.PvotEmptyContent
import com.prauga.pvot.designsystem.components.list.PvotListGroup
import com.prauga.pvot.designsystem.components.list.PvotListRow
import com.prauga.pvot.designsystem.navigation.PvotTopBar
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R
import org.prauga.assistant.ui.GroupHeading
import org.prauga.assistant.ui.GroupNote

@Composable
fun AppsScreen(
    viewModel: AppsViewModel,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val connected = state.apps.filter { it.supportsVeya }
    val others = state.apps.filterNot { it.supportsVeya }
    Column(modifier.fillMaxSize()) {
        PvotTopBar(title = stringResource(R.string.apps_title), onBack = onBack, backdrop = null)
        when {
            state.apps.isEmpty() && state.scanning ->
                PvotEmptyContent(stringResource(R.string.home_capabilities_scanning))
            state.apps.isEmpty() -> PvotEmptyContent(stringResource(R.string.apps_empty))
            else ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                    contentPadding = PaddingValues(PvotSpacing.L),
                    verticalArrangement = Arrangement.spacedBy(PvotSpacing.L),
                ) {
                    item(key = "intro") {
                        Text(
                            stringResource(R.string.apps_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = PvotSpacing.L),
                        )
                    }
                    item(key = "connected") {
                        if (connected.isEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
                                GroupHeading(stringResource(R.string.apps_section_connected))
                                GroupNote(stringResource(R.string.apps_connected_none))
                            }
                        } else {
                            AppGroup(
                                stringResource(R.string.apps_section_connected),
                                connected,
                                onOpen,
                            )
                        }
                    }
                    if (others.isNotEmpty()) {
                        item(key = "others") {
                            AppGroup(stringResource(R.string.apps_section_other), others, onOpen)
                        }
                    }
                }
        }
    }
}

@Composable
private fun AppGroup(title: String, apps: List<AppRow>, onOpen: (String) -> Unit) {
    PvotListGroup(title = title) {
        apps.forEach { row ->
            item {
                PvotListRow(
                    title = row.label,
                    supportingText = summary(row),
                    leading = { AppIcon(row.packageName) },
                    onClick = { onOpen(row.packageName) },
                )
            }
        }
    }
}

@Composable
private fun summary(row: AppRow): String {
    val jobs = pluralStringResource(R.plurals.apps_row_jobs, row.jobs.size, row.jobs.size)
    if (!row.supportsVeya) return jobs
    if (!row.enabled) return stringResource(R.string.apps_row_off)
    return stringResource(R.string.apps_row_on, sensitivityLabel(row.limit))
}
