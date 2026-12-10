// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.content.ActivityNotFoundException
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.prauga.pvot.designsystem.components.PvotCard
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R
import timber.log.Timber

/**
 * Asks for the assistant role when called: the system's dialog where there is one, else the
 * settings page where the user picks it. Checks the role again whenever the screen comes back.
 */
@Composable
fun rememberAssistantRoleRequest(viewModel: AssistantRoleViewModel): () -> Unit {
    rememberAssistantRoleEffects(viewModel)
    return { viewModel.onEvent(AssistantRoleEvent.Make) }
}

/**
 * Runs [viewModel]'s requests and settings pages, and checks the role whenever the screen resumes.
 */
@Composable
fun rememberAssistantRoleEffects(viewModel: AssistantRoleViewModel) {
    val context = LocalContext.current
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            viewModel.onEvent(AssistantRoleEvent.Requested)
        }
    LifecycleResumeEffect(viewModel) {
        viewModel.onEvent(AssistantRoleEvent.Check)
        onPauseOrDispose {}
    }
    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            when (effect) {
                is AssistantRoleEffect.Request ->
                    try {
                        launcher.launch(effect.intent)
                    } catch (e: ActivityNotFoundException) {
                        Timber.w(e, "No role request screen")
                        openSettings(context)
                    }
                AssistantRoleEffect.OpenSettings -> openSettings(context)
            }
        }
    }
}

private fun openSettings(context: Context) {
    for (intent in AssistantRole.settings) {
        try {
            context.startActivity(intent)
            return
        } catch (e: ActivityNotFoundException) {
            Timber.w(e, "No settings page for %s", intent.action)
        }
    }
}

@Composable
fun AssistantRoleCard(onMake: () -> Unit) {
    PvotCard(Modifier.fillMaxWidth(), onClick = onMake) {
        Column(
            Modifier.padding(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.XS),
        ) {
            Text(
                stringResource(R.string.assistant_role_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.assistant_role_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
