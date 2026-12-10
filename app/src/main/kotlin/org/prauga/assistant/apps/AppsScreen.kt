// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.coreui.PvotEmptyContent
import com.prauga.pvot.designsystem.components.PvotCard
import com.prauga.pvot.designsystem.navigation.PvotTopBar
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R

@Composable
fun AppsScreen(viewModel: AppsViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val connected = state.apps.filter { it.supportsVeya }
    val others = state.apps.filterNot { it.supportsVeya }
    Column(Modifier.fillMaxSize()) {
        PvotTopBar(title = stringResource(R.string.apps_title), onBack = onBack, backdrop = null)
        when {
            state.apps.isEmpty() && state.scanning ->
                PvotEmptyContent(stringResource(R.string.home_capabilities_scanning))
            state.apps.isEmpty() -> PvotEmptyContent(stringResource(R.string.apps_empty))
            else ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                    contentPadding = PaddingValues(PvotSpacing.L),
                    verticalArrangement = Arrangement.spacedBy(PvotSpacing.S),
                ) {
                    item {
                        Text(
                            stringResource(R.string.apps_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    item { Section(stringResource(R.string.apps_section_connected)) }
                    if (connected.isEmpty()) {
                        item { Hint(stringResource(R.string.apps_connected_none)) }
                    }
                    items(connected, key = { it.packageName }) { row ->
                        AppCard(row) { onOpen(row.packageName) }
                    }
                    if (others.isNotEmpty()) {
                        item { Section(stringResource(R.string.apps_section_other)) }
                        items(others, key = { it.packageName }) { row ->
                            AppCard(row) { onOpen(row.packageName) }
                        }
                    }
                }
        }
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
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun AppCard(row: AppRow, onClick: () -> Unit) {
    PvotCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Column(
            Modifier.padding(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.XS),
        ) {
            Text(
                row.label,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                summary(row),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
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
