// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.prauga.pvot.coreui.PvotLoadingContent
import com.prauga.pvot.designsystem.components.PvotCardDefaults
import com.prauga.pvot.designsystem.components.list.PvotListGroupDefaults
import com.prauga.pvot.designsystem.components.list.PvotListRowColors
import com.prauga.pvot.designsystem.components.list.PvotListRowDefaults
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R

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

@Composable
fun Intro(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = PvotSpacing.L),
    )
}

fun LazyListScope.centered(key: String, content: @Composable () -> Unit) {
    item(key = key, contentType = key) {
        Box(
            Modifier.fillMaxWidth().fillParentMaxHeight(CENTERED_HEIGHT).padding(PvotSpacing.L),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

@Composable
fun Scanning(modifier: Modifier = Modifier) {
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(PvotSpacing.L),
    ) {
        PvotLoadingContent()
        Text(
            stringResource(R.string.home_capabilities_scanning),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * A titled group whose rows are items of their own, so a long one composes only what is on screen.
 * Looks like a [com.prauga.pvot.designsystem.components.list.PvotListGroup]; the list must not
 * space its items.
 */
fun <T> LazyListScope.longGroup(
    key: String,
    title: String,
    rows: List<T>,
    rowKey: (T) -> String,
    row: @Composable (T) -> Unit,
) {
    item(key = key, contentType = "groupTitle") {
        GroupHeading(title, Modifier.padding(top = PvotSpacing.L, bottom = PvotSpacing.S))
    }
    itemsIndexed(
        rows,
        key = { _, item -> "$key/${rowKey(item)}" },
        contentType = { _, _ -> key },
    ) { index, item ->
        val first = index == 0
        val last = index == rows.lastIndex
        Column(
            Modifier.clip(segment(first, last))
                .background(
                    MaterialTheme.colorScheme.surfaceVariant.copy(PvotCardDefaults.ContainerAlpha),
                )
                .padding(
                    start = PvotSpacing.XS,
                    end = PvotSpacing.XS,
                    top = if (first) PvotSpacing.XS else 0.dp,
                    bottom = if (last) PvotSpacing.XS else 0.dp,
                ),
        ) {
            if (!first) {
                HorizontalDivider(
                    Modifier.padding(horizontal = PvotListGroupDefaults.DividerInset),
                    PvotListGroupDefaults.DividerThickness,
                    PvotListGroupDefaults.colors().dividerColor,
                )
            }
            row(item)
        }
    }
}

private fun segment(first: Boolean, last: Boolean): Shape {
    val top = if (first) CARD_CORNER else 0.dp
    val bottom = if (last) CARD_CORNER else 0.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

/** [value], or the last one there was, for a sheet or dialog that is still closing. */
@Composable
fun <T : Any> rememberLast(value: T?): T? {
    var last by remember { mutableStateOf(value) }
    if (value != null) last = value
    return value ?: last
}

private const val CENTERED_HEIGHT = 0.7f
private val CARD_CORNER = 16.dp
