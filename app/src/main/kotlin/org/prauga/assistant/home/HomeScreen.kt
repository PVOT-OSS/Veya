// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.designsystem.components.PvotBottomSheet
import com.prauga.pvot.designsystem.components.list.PvotListGroup
import com.prauga.pvot.designsystem.components.list.PvotPreferenceRow
import com.prauga.pvot.designsystem.effects.pvotPressScale
import com.prauga.pvot.designsystem.navigation.PvotTopBarAction
import com.prauga.pvot.designsystem.navigation.PvotTopBarDefaults
import com.prauga.pvot.designsystem.theme.PvotSpacing
import java.time.LocalTime
import org.prauga.assistant.R
import org.prauga.assistant.core.IntentChoice
import org.prauga.assistant.entry.AssistantRoleViewModel
import org.prauga.assistant.entry.VeyaOrb
import org.prauga.assistant.entry.rememberAssistantRoleRequest
import org.prauga.assistant.suggest.SuggestedChips

/** Where Veya waits: its orb, a greeting, a few things to try, and a way to ask or speak. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    navigation: HomeNavigation,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
    role: AssistantRoleViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val roleState by role.state.collectAsStateWithLifecycle()
    val makeAssistant = rememberAssistantRoleRequest(role)
    val ask = { navigation.onAsk(null) }
    Column(modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(
            Modifier.fillMaxWidth()
                .height(PvotTopBarDefaults.BarHeight)
                .padding(horizontal = PvotSpacing.XS),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.weight(1f))
            HomeMenu(navigation)
        }
        Column(
            Modifier.weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PvotSpacing.L),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Presence(if (state.voice) navigation.onListen else ask, state.voice)
            Spacer(Modifier.size(HERO_GAP))
            SuggestedChips(
                state.suggested,
                navigation.onRun,
                navigation.onAskNow,
                horizontalArrangement =
                    Arrangement.spacedBy(PvotSpacing.S, Alignment.CenterHorizontally),
            )
            if (roleState.offer) {
                TextButton(onClick = makeAssistant) {
                    Text(stringResource(R.string.assistant_role_title))
                }
            }
        }
        AskBar(onAsk = ask, onListen = navigation.onListen.takeIf { state.voice })
    }
}

/**
 * The orb, which starts listening when tapped or, without [voice], opens the ask screen; a greeting
 * for the time of day and a privacy line.
 */
@Composable
internal fun Presence(onTap: () -> Unit, voice: Boolean = true) {
    val label = stringResource(if (voice) R.string.action_speak else R.string.ask_title)
    val touch = remember { MutableInteractionSource() }
    val orb = min(ORB_SIZE, LocalWindowInfo.current.containerDpSize.height * ORB_SHARE)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        VeyaOrb(
            level = 0f,
            active = false,
            modifier =
                Modifier.size(orb)
                    .pvotPressScale(touch)
                    .clickable(
                        interactionSource = touch,
                        indication = null,
                        role = Role.Button,
                        onClick = onTap,
                    )
                    .semantics { contentDescription = label },
        )
        Spacer(Modifier.size(HERO_GAP))
        Text(
            stringResource(greeting(LocalTime.now())),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.size(PvotSpacing.S))
        Text(
            stringResource(R.string.home_on_device),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Where the home screen leads. */
class HomeNavigation(
    val onAsk: (draft: String?) -> Unit,
    val onRun: (IntentChoice) -> Unit,
    val onAskNow: (String) -> Unit,
    val onListen: () -> Unit,
    val onShowCapabilities: () -> Unit,
    val onShowApps: () -> Unit,
    val onShowHistory: () -> Unit,
    val onShowModel: () -> Unit,
    val onShowPrivacy: () -> Unit,
    val onShowVoice: () -> Unit,
)

/** One button for everything beyond asking: a sheet of where to go. */
@Composable
private fun HomeMenu(navigation: HomeNavigation) {
    var open by rememberSaveable { mutableStateOf(false) }
    PvotTopBarAction(
        painterResource(R.drawable.ic_menu),
        stringResource(R.string.action_menu),
        { open = true },
    )
    val go: (() -> Unit) -> Unit = { target ->
        open = false
        target()
    }
    PvotBottomSheet(visible = open, onDismissRequest = { open = false }) {
        PvotListGroup {
            item {
                MenuRow(R.string.capabilities_title, R.drawable.ic_ask) {
                    go(navigation.onShowCapabilities)
                }
            }
            item { MenuRow(R.string.action_apps, R.drawable.ic_apps) { go(navigation.onShowApps) } }
            item {
                MenuRow(R.string.action_history, R.drawable.ic_history) {
                    go(navigation.onShowHistory)
                }
            }
            item {
                MenuRow(R.string.action_voice, R.drawable.ic_mic) { go(navigation.onShowVoice) }
            }
            item {
                MenuRow(R.string.action_model, R.drawable.ic_model) { go(navigation.onShowModel) }
            }
            item {
                MenuRow(R.string.action_privacy, R.drawable.ic_privacy) {
                    go(navigation.onShowPrivacy)
                }
            }
        }
    }
}

@Composable
private fun MenuRow(title: Int, icon: Int, onClick: () -> Unit) {
    PvotPreferenceRow(
        title = stringResource(title),
        onClick = onClick,
        icon = { Icon(painterResource(icon), contentDescription = null) },
    )
}

@Composable
private fun AskBar(onAsk: () -> Unit, onListen: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(PvotSpacing.M),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PvotSpacing.S),
    ) {
        Surface(
            onClick = onAsk,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).heightIn(min = BAR_HEIGHT),
        ) {
            Box(contentAlignment = Alignment.CenterStart) {
                Text(
                    stringResource(R.string.ask_pill),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier =
                        Modifier.padding(horizontal = PvotSpacing.L, vertical = PvotSpacing.S),
                )
            }
        }
        if (onListen != null) {
            FilledIconButton(onClick = onListen, modifier = Modifier.size(BAR_HEIGHT)) {
                Icon(painterResource(R.drawable.ic_mic), stringResource(R.string.action_speak))
            }
        }
    }
}

private fun greeting(time: LocalTime): Int =
    when (time.hour) {
        in MORNING until AFTERNOON -> R.string.home_greeting_morning
        in AFTERNOON until EVENING -> R.string.home_greeting_afternoon
        in EVENING until NIGHT -> R.string.home_greeting_evening
        else -> R.string.home_greeting_night
    }

private const val MORNING = 5
private const val AFTERNOON = 12
private const val EVENING = 17
private const val NIGHT = 23
private val ORB_SIZE = 200.dp

/** The most of the window's height the orb takes, so a short window keeps the greeting. */
private const val ORB_SHARE = 0.28f
private val HERO_GAP = 32.dp
private val BAR_HEIGHT = 56.dp
