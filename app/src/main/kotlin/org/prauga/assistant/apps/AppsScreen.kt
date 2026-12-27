// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.coreui.PvotEmptyContent
import com.prauga.pvot.designsystem.components.PvotSubScreen
import com.prauga.pvot.designsystem.components.list.PvotListRow
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R
import org.prauga.assistant.ui.GroupHeading
import org.prauga.assistant.ui.GroupNote
import org.prauga.assistant.ui.Intro
import org.prauga.assistant.ui.Scanning
import org.prauga.assistant.ui.centered
import org.prauga.assistant.ui.longGroup

@Composable
fun AppsScreen(
    viewModel: AppsViewModel,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val (connected, others) = remember(state.apps) { state.apps.partition { it.supportsVeya } }
    val connectedTitle = stringResource(R.string.apps_section_connected)
    val othersTitle = stringResource(R.string.apps_section_other)
    PvotSubScreen(
        stringResource(R.string.apps_title),
        onBack,
        modifier,
        verticalArrangement = Arrangement.Top,
    ) {
        if (state.apps.isEmpty()) {
            centered("empty") {
                if (state.scanning) Scanning()
                else PvotEmptyContent(stringResource(R.string.apps_empty))
            }
            return@PvotSubScreen
        }
        item(key = "intro", contentType = "intro") { Intro(stringResource(R.string.apps_body)) }
        val row: @Composable (AppRow) -> Unit = { AppLine(it) { onOpen(it.packageName) } }
        if (connected.isEmpty()) {
            item(key = "none", contentType = "none") {
                Column(
                    Modifier.padding(top = PvotSpacing.L),
                    verticalArrangement = Arrangement.spacedBy(PvotSpacing.S),
                ) {
                    GroupHeading(connectedTitle)
                    GroupNote(stringResource(R.string.apps_connected_none))
                }
            }
        } else {
            longGroup("connected", connectedTitle, connected, AppRow::packageName, row)
        }
        if (others.isNotEmpty()) {
            longGroup("others", othersTitle, others, AppRow::packageName, row)
        }
    }
}

@Composable
private fun AppLine(row: AppRow, onOpen: () -> Unit) {
    PvotListRow(
        title = row.label,
        supportingText = summary(row),
        leading = { AppIcon(row.packageName) },
        onClick = onOpen,
    )
}

@Composable
private fun summary(row: AppRow): String {
    val jobs = pluralStringResource(R.plurals.apps_row_jobs, row.jobs.size, row.jobs.size)
    if (!row.supportsVeya) return jobs
    if (!row.enabled) return stringResource(R.string.apps_row_off)
    return stringResource(R.string.apps_row_on, sensitivityLabel(row.limit))
}
