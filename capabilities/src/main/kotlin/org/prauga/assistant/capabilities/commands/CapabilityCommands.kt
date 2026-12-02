// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.commands

import android.content.Context
import java.time.ZonedDateTime
import org.prauga.assistant.capabilities.Capability
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.Writer

object CapabilityCommands {
    fun create(
        context: Context,
        lexicon: Lexicon,
        now: () -> ZonedDateTime = ZonedDateTime::now,
        contacts: ContactDirectory = AndroidContacts(context),
        emails: EmailDirectory = AndroidContacts(context),
        writer: Writer = Writer.None,
        preferred: (Capability) -> String? = { null },
    ): List<IntentHandler> {
        val router = AppRouter(context, preferred)
        val people = ContactCommand.both(context, router, lexicon, contacts)
        val texting = people.first { it.descriptor.id == ContactCommand.TEXT_ID }
        val numbers = TextCommand(context, router, lexicon)
        return listOf(
            TimerCommand(context, router, lexicon),
            AlarmCommand(context, router, lexicon, now),
            ShowAlarmsCommand(context, router, lexicon),
            MapCommand(context, router, lexicon),
            WebSearchCommand(context, router, lexicon),
            PlayCommand(context, router, lexicon),
            LinkCommand(context, router, lexicon),
            EventCommand(context, router, lexicon, now),
            CallCommand(context, router, lexicon),
            numbers,
        ) +
            CaptureCommand.all(context, router, lexicon) +
            people +
            DraftMessageCommand(context, lexicon, texting, numbers) +
            EmailCommand.both(context, router, lexicon, emails, writer)
    }
}
