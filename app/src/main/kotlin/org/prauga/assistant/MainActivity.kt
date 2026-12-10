// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.prauga.pvot.designsystem.platform.PvotBaseActivity
import com.prauga.pvot.designsystem.theme.PvotAppTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import org.prauga.assistant.entry.Entries
import org.prauga.assistant.entry.Entry
import org.prauga.assistant.entry.LauncherShortcuts
import org.prauga.assistant.suggest.SuggestionInbox

@AndroidEntryPoint
class MainActivity : PvotBaseActivity() {
    @Inject lateinit var shortcuts: LauncherShortcuts

    @Inject lateinit var suggestions: SuggestionInbox

    private var entry by mutableStateOf<Entry?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) shortcuts.publish()
        if (savedInstanceState == null) entry = Entries.of(intent, suggestions::take)
        setPvotContent {
            PvotAppTheme { AppScaffold(entry, onEntryTaken = { entry = null }, onExit = ::finish) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        entry = Entries.of(intent, suggestions::take)
    }
}
