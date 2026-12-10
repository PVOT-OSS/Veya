// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.designsystem.components.PvotBottomSheet
import com.prauga.pvot.designsystem.components.list.PvotListGroup
import com.prauga.pvot.designsystem.components.list.PvotListRow
import com.prauga.pvot.designsystem.components.list.PvotPreferenceRow
import com.prauga.pvot.designsystem.navigation.PvotTopBar
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R
import org.prauga.assistant.apps.AppIcon
import org.prauga.assistant.capabilities.Capability

/**
 * Everything Veya can hand to the phone's apps, one row each with an example to try and the app it
 * uses; a row opens the apps that can do it, to pick one.
 */
@Composable
fun CapabilitiesScreen(
    onBack: () -> Unit,
    onAsk: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var opened by rememberSaveable { mutableStateOf<Capability?>(null) }
    Column(modifier.fillMaxSize()) {
        PvotTopBar(
            title = stringResource(R.string.capabilities_title),
            onBack = onBack,
            backdrop = null,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(PvotSpacing.L),
        ) {
            item {
                when {
                    state.scanning -> Hint(stringResource(R.string.home_capabilities_scanning))
                    state.capabilities.isEmpty() ->
                        Hint(stringResource(R.string.home_capabilities_none))
                    else ->
                        PvotListGroup {
                            state.capabilities.forEach { tile ->
                                item {
                                    PvotPreferenceRow(
                                        title = stringResource(tile.capability.verb),
                                        summary =
                                            tile.example?.let {
                                                stringResource(
                                                    R.string.home_capability_example,
                                                    stringResource(it),
                                                )
                                            },
                                        value =
                                            tile.preferred?.label
                                                ?: tile.defaultApp
                                                ?: stringResource(R.string.home_capability_choose),
                                        onClick = { opened = tile.capability },
                                    )
                                }
                            }
                        }
                }
            }
        }
    }
    CapabilitySheet(
        tile = state.capabilities.firstOrNull { it.capability == opened },
        onDismiss = { opened = null },
        onTry = {
            opened = null
            onAsk(it)
        },
        onChoose = viewModel::choose,
    )
}

@Composable
private fun CapabilitySheet(
    tile: CapabilityTile?,
    onDismiss: () -> Unit,
    onTry: (String) -> Unit,
    onChoose: (Capability, AppChoice) -> Unit,
) {
    PvotBottomSheet(
        visible = tile != null,
        onDismissRequest = onDismiss,
        title = tile?.let { stringResource(it.capability.label) },
    ) {
        if (tile == null) return@PvotBottomSheet
        val example = tile.example?.let { stringResource(it) }
        Column(
            Modifier.fillMaxWidth().padding(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.L),
        ) {
            if (example != null) {
                PvotListGroup {
                    item {
                        PvotPreferenceRow(
                            title = stringResource(R.string.home_capability_example, example),
                            value = stringResource(R.string.home_capability_try),
                            onClick = { onTry(example) },
                        )
                    }
                }
            }
            PvotListGroup {
                tile.apps.forEach { app ->
                    item { AppRow(tile, app) { onChoose(tile.capability, app) } }
                }
            }
        }
    }
}

@Composable
private fun AppRow(tile: CapabilityTile, app: AppChoice, onClick: () -> Unit) {
    val chosen = app == tile.preferred
    val note =
        when {
            chosen -> R.string.home_capability_sheet_chosen
            tile.preferred == null && app.label == tile.defaultApp ->
                R.string.home_capability_sheet_default
            else -> null
        }
    PvotListRow(
        title = app.label,
        supportingText = note?.let { stringResource(it) },
        leading = { AppIcon(app.packageName) },
        trailing = { RadioButton(selected = chosen, onClick = null) },
        onClick = onClick,
        selected = chosen,
        modifier = Modifier.semantics { role = Role.RadioButton },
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
