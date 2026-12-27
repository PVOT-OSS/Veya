// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import org.prauga.assistant.apps.AppDetailScreen
import org.prauga.assistant.apps.AppsScreen
import org.prauga.assistant.apps.AppsViewModel
import org.prauga.assistant.conversation.ConversationEvent
import org.prauga.assistant.conversation.ConversationScreen
import org.prauga.assistant.conversation.ConversationViewModel
import org.prauga.assistant.entry.Entry
import org.prauga.assistant.history.HistoryScreen
import org.prauga.assistant.home.CapabilitiesScreen
import org.prauga.assistant.home.HomeNavigation
import org.prauga.assistant.home.HomeScreen
import org.prauga.assistant.knows.KnowsScreen
import org.prauga.assistant.me.MyInformationScreen
import org.prauga.assistant.model.ModelScreen
import org.prauga.assistant.privacy.PrivacyScreen
import org.prauga.assistant.voice.VoiceSettingsScreen

/**
 * Veya's screens. An [entry] from outside opens the ask screen on its own, so going back leaves
 * Veya through [onExit] for the app the user came from.
 */
@Composable
fun AppScaffold(entry: Entry?, onEntryTaken: () -> Unit, onExit: () -> Unit) {
    val conversation: ConversationViewModel = hiltViewModel()
    val apps: AppsViewModel = hiltViewModel()
    val resources = LocalResources.current
    var stack by rememberSaveable { mutableStateOf(listOf(Screen.HOME)) }
    var draft by rememberSaveable { mutableStateOf<String?>(null) }
    var app by rememberSaveable { mutableStateOf<String?>(null) }
    var focusInput by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val micAllowed = {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }
    val leave: () -> Unit = { if (stack.size > 1) stack = stack.dropLast(1) else onExit() }
    LaunchedEffect(entry) {
        when (entry) {
            null -> return@LaunchedEffect
            Entry.Ask,
            is Entry.OnScreen -> {
                conversation.onEvent(ConversationEvent.NewConversation)
                focusInput = true
            }
            is Entry.Run -> {
                conversation.onEvent(ConversationEvent.NewConversation)
                conversation.onEvent(
                    ConversationEvent.Submit(resources.getString(entry.request.text)),
                )
            }
            is Entry.Share -> conversation.onEvent(ConversationEvent.Share(entry.text))
            is Entry.Suggested -> {
                conversation.onEvent(ConversationEvent.NewConversation)
                conversation.onEvent(ConversationEvent.Run(entry.choice))
            }
        }
        stack = listOf(Screen.ASK)
        onEntryTaken()
    }
    Surface(
        Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        PageStack(stack, onBack = leave) { page ->
            // A page still sliding away takes taps; they must not move the one now in front.
            val inFront = { page == stack.page() }
            val open: (Screen) -> Unit = { if (inFront()) stack = stack + it }
            val back: () -> Unit = { if (inFront()) leave() }
            when (page.screen) {
                Screen.HOME ->
                    HomeScreen(
                        HomeNavigation(
                            onAsk = { text ->
                                conversation.onEvent(ConversationEvent.NewConversation)
                                draft = text
                                focusInput = text == null
                                open(Screen.ASK)
                            },
                            onRun = { choice ->
                                conversation.onEvent(ConversationEvent.NewConversation)
                                conversation.onEvent(ConversationEvent.Run(choice))
                                open(Screen.ASK)
                            },
                            onAskNow = { text ->
                                conversation.onEvent(ConversationEvent.NewConversation)
                                conversation.onEvent(ConversationEvent.Submit(text))
                                open(Screen.ASK)
                            },
                            onListen = {
                                conversation.onEvent(ConversationEvent.NewConversation)
                                if (micAllowed())
                                    conversation.onEvent(ConversationEvent.StartListening)
                                else focusInput = true
                                open(Screen.ASK)
                            },
                            onShowCapabilities = { open(Screen.CAPABILITIES) },
                            onShowApps = { open(Screen.APPS) },
                            onShowHistory = { open(Screen.HISTORY) },
                            onShowModel = { open(Screen.MODEL) },
                            onShowPrivacy = { open(Screen.PRIVACY) },
                            onShowVoice = { open(Screen.VOICE) },
                        ),
                    )
                Screen.CAPABILITIES ->
                    CapabilitiesScreen(
                        onBack = back,
                        onAsk = { text ->
                            conversation.onEvent(ConversationEvent.NewConversation)
                            conversation.onEvent(ConversationEvent.Submit(text))
                            open(Screen.ASK)
                        },
                    )
                Screen.ASK ->
                    ConversationScreen(
                        conversation,
                        draft = draft,
                        onDraftTaken = { draft = null },
                        focusInput = focusInput,
                        onFocusTaken = { focusInput = false },
                        onBack = back,
                        onShowHistory = { open(Screen.HISTORY) },
                    )
                Screen.HISTORY ->
                    HistoryScreen(
                        onBack = back,
                        onOpen = { id ->
                            conversation.onEvent(ConversationEvent.Open(id))
                            stack = stack.dropLast(1).filter { it != Screen.ASK } + Screen.ASK
                        },
                    )
                Screen.APPS ->
                    AppsScreen(
                        apps,
                        onBack = back,
                        onOpen = { packageName ->
                            app = packageName
                            open(Screen.APP)
                        },
                    )
                Screen.APP -> AppDetailScreen(apps, app.orEmpty(), onBack = back)
                Screen.MODEL -> ModelScreen(onBack = back)
                Screen.PRIVACY ->
                    PrivacyScreen(
                        onBack = back,
                        onShowMyInformation = { open(Screen.MY_INFORMATION) },
                        onShowKnows = { open(Screen.KNOWS) },
                    )
                Screen.MY_INFORMATION -> MyInformationScreen(onBack = back)
                Screen.KNOWS -> KnowsScreen(onBack = back)
                Screen.VOICE -> VoiceSettingsScreen(onBack = back)
            }
        }
    }
}

internal enum class Screen {
    HOME,
    CAPABILITIES,
    ASK,
    HISTORY,
    APPS,
    APP,
    MODEL,
    PRIVACY,
    MY_INFORMATION,
    KNOWS,
    VOICE,
}
