// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.lockscreen

import android.os.Bundle
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.prauga.pvot.designsystem.platform.PvotBaseActivity
import com.prauga.pvot.designsystem.theme.PvotAppTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import org.prauga.assistant.conversation.ConversationScreen
import org.prauga.assistant.conversation.ConversationViewModel

/**
 * The ask screen shown over the lock screen, for the assistant gesture and the quick-settings tile.
 * While the phone stays locked, [LockScreenPolicy] decides what may run.
 */
@AndroidEntryPoint
class LockScreenActivity : PvotBaseActivity() {
    @Inject lateinit var settings: LockScreenSettings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!settings.enabled.value) requestUnlock(onUnlocked = {}, onCancelled = ::finish)
        setPvotContent { PvotAppTheme { LockScreenAsk(onClose = ::finish) } }
    }
}

@Composable
private fun LockScreenAsk(onClose: () -> Unit) {
    val conversation: ConversationViewModel = hiltViewModel()
    var focus by rememberSaveable { mutableStateOf(true) }
    Surface(
        Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        ConversationScreen(
            conversation,
            draft = null,
            onDraftTaken = {},
            onBack = onClose,
            onShowHistory = null,
            focusInput = focus,
            onFocusTaken = { focus = false },
        )
    }
}
