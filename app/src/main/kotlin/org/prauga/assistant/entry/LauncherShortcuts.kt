// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.content.Context
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.prauga.assistant.ApplicationScope
import org.prauga.assistant.R
import timber.log.Timber

/**
 * The shortcuts a long press on Veya's launcher icon shows: ask, and the [ShortcutRequest]s. They
 * are published from the app, not the manifest, so debug builds' own package gets them too.
 */
class LauncherShortcuts
@Inject
constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
) {
    /** Replaces the published shortcuts, so their labels follow the phone's language. */
    fun publish() {
        scope.launch {
            val shortcuts = listOf(ask()) + ShortcutRequest.entries.map { run(it) }
            try {
                ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
            } catch (e: IllegalStateException) {
                Timber.w(e, "Shortcuts not published")
            }
        }
    }

    private fun ask(): ShortcutInfoCompat =
        ShortcutInfoCompat.Builder(context, ASK_ID)
            .setShortLabel(context.getString(R.string.shortcut_ask))
            .setLongLabel(context.getString(R.string.ask_title))
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_ask))
            .setIntent(Entries.ask(context))
            .build()

    private fun run(request: ShortcutRequest): ShortcutInfoCompat =
        ShortcutInfoCompat.Builder(context, request.key)
            .setShortLabel(context.getString(request.label))
            .setLongLabel(context.getString(request.text))
            .setIcon(IconCompat.createWithResource(context, request.icon))
            .setIntent(Entries.run(context, request))
            .build()

    private companion object {
        const val ASK_ID = "ask"
    }
}
