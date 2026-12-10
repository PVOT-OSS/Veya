// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.commands

import android.Manifest
import android.content.Context
import org.prauga.assistant.capabilities.R
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.IntentParameter
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.understanding.Lexicon

/**
 * "Draft a text to Mom saying I'm late": texts a contact like [ContactCommand], but asks what the
 * message should say when the request doesn't, since a draft without words is no draft.
 */
class DraftMessageCommand(
    context: Context,
    lexicon: Lexicon,
    private val texting: IntentHandler,
    private val numbers: IntentHandler,
) : IntentHandler {
    override val descriptor =
        IntentDescriptor(
            ID,
            context.getString(R.string.command_draft_message),
            parameters =
                listOf(
                    IntentParameter(
                        TO,
                        required = true,
                        context.getString(R.string.command_draft_message_to),
                    ),
                    IntentParameter(
                        BODY,
                        required = true,
                        context.getString(R.string.command_draft_message_body),
                        verbatim = true,
                    ),
                ),
            requiredPermissions = setOf(Manifest.permission.READ_CONTACTS),
        )

    private val matcher = PatternMatcher.from(ID, lexicon.phrases(ID))

    override fun match(utterance: Utterance): IntentMatch? {
        val found = matcher.match(utterance) ?: return null
        val to = found.entities[TO]
        if (to != null && (to.first().isDigit() || to.first() == '+')) return null
        if (found.entities.isEmpty()) return found
        val entities = HashMap<String, String>(found.entities.size)
        found.entities.forEach { (name, value) ->
            entities[name] =
                when (name) {
                    BODY -> utterance.original(value)
                    TO -> original(utterance.raw, value.trimEnd(::notWord)).ifEmpty { value }
                    else -> original(utterance.raw, value)
                }
        }
        return found.copy(entities = entities)
    }

    override fun closeness(utterance: Utterance): Float = matcher.closeness(utterance)

    /** Shared text becomes the message; who it is for is asked once picked. */
    override fun share(text: String): IntentMatch = IntentMatch(ID, SHARED, mapOf(BODY to text))

    /** [numbers] texts a number given as the answer to "Who is the message for?". */
    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val to = match.entities[TO].orEmpty()
        val body = match.entities[BODY].orEmpty()
        if (PhoneNumbers.read(to) != null) {
            return numbers.execute(
                IntentMatch(
                    TextCommand.ID,
                    match.confidence,
                    mapOf(TextCommand.NUMBER to to, CapabilityCommand.SUBJECT to body),
                ),
            )
        }
        return texting.execute(
            IntentMatch(
                ContactCommand.TEXT_ID,
                match.confidence,
                mapOf(ContactCommand.SUBJECT to to, ContactCommand.BODY to body),
            ),
        )
    }

    private fun original(raw: String, fragment: String): String {
        val start = raw.indexOf(fragment, ignoreCase = true)
        return if (start < 0) fragment else raw.substring(start, start + fragment.length)
    }

    companion object {
        const val ID = "compose.message"
        private const val TO = "to"
        private const val BODY = "body"
        private const val SHARED = 0.7f
    }
}
