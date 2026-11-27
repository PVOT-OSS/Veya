// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.search

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.prauga.assistant.capabilities.commands.AndroidContacts
import org.prauga.assistant.capabilities.commands.ContactDirectory
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.context.ContextQuery
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.PlatformGate
import org.prauga.assistant.platform.android.AndroidPlatformGate
import org.prauga.assistant.platform.android.handlers.InstalledApps
import org.prauga.assistant.understanding.Lexicon

object PhoneSearch {
    fun create(
        context: Context,
        lexicon: Lexicon,
        connected: suspend (ContextQuery) -> List<ContextItem>,
        contacts: ContactDirectory = AndroidContacts(context),
        gate: PlatformGate = AndroidPlatformGate(context),
        io: CoroutineDispatcher = Dispatchers.IO,
    ): IntentHandler =
        PhoneSearchHandler(
            context,
            lexicon,
            listOf(
                AppsSource(context, InstalledApps(context)::launchable),
                SettingsSource(context, lexicon),
                ContactsSource(context, contacts, gate),
                ConnectedAppsSource(context, connected),
            ),
            io,
        )
}
