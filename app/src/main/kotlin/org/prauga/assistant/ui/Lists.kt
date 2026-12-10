// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.prauga.pvot.designsystem.components.list.PvotListRowColors
import com.prauga.pvot.designsystem.components.list.PvotListRowDefaults
import com.prauga.pvot.designsystem.theme.PvotSpacing

@Composable
fun destructiveRowColors(): PvotListRowColors =
    PvotListRowDefaults.colors(
        MaterialTheme.colorScheme,
        titleColor = MaterialTheme.colorScheme.error,
    )

/** A quiet line under a group, lined up with the rows' text. */
@Composable
fun GroupNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = PvotSpacing.L),
    )
}

/** A heading for controls that sit outside a group, styled like a group's title. */
@Composable
fun GroupHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = PvotSpacing.L).semantics { heading() },
    )
}
