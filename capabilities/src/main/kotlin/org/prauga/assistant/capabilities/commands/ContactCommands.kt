// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.commands

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import org.prauga.assistant.capabilities.Capability
import org.prauga.assistant.capabilities.R
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOption
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.IntentParameter
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.understanding.Lexicon

/**
 * "Call Sam" and "text Mom running late": finds the person in the phone's contacts and opens the
 * dialer or a messaging app ready to go. Nothing is placed or sent without the user.
 */
class ContactCommand
private constructor(
    private val context: Context,
    private val router: AppRouter,
    lexicon: Lexicon,
    private val directory: ContactDirectory,
    private val text: Boolean,
    private val relations: SavedRelations?,
) : IntentHandler {
    private val id = if (text) TEXT_ID else CALL_ID

    override val descriptor =
        IntentDescriptor(
            id,
            context.getString(
                if (text) R.string.command_text_contact else R.string.command_call_contact,
            ),
            parameters =
                listOfNotNull(
                    IntentParameter(SUBJECT, required = false),
                    IntentParameter(BODY, required = false, verbatim = true).takeIf { text },
                ),
            requiredPermissions = setOf(Manifest.permission.READ_CONTACTS),
        )

    private val matcher = PatternMatcher.from(id, lexicon.phrases(id))
    private val bodyLeads = lexicon.optional("text.body.lead")

    override fun match(utterance: Utterance): IntentMatch? {
        val found = matcher.match(utterance) ?: return null
        val subject = found.entities[SUBJECT] ?: return null
        if (!names(subject)) return null
        val start = utterance.raw.indexOf(subject, ignoreCase = true)
        val original =
            if (start < 0) subject else utterance.raw.substring(start, start + subject.length)
        return found.copy(entities = mapOf(SUBJECT to original))
    }

    override fun closeness(utterance: Utterance): Float = matcher.closeness(utterance)

    override fun reads(match: IntentMatch): Boolean = match.entities[SUBJECT]?.let(::names) == true

    /** False for a number, which [CallCommand] and [TextCommand] take. */
    private fun names(subject: String): Boolean {
        val first = subject.trimStart().firstOrNull() ?: return false
        return !first.isDigit() && first != '+'
    }

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val said = match.entities[SUBJECT].orEmpty()
        val saved = relations?.leading(said)
        if (saved != null) {
            PhoneNumbers.read(saved.relation.value)?.let { number ->
                return open(
                    ContactMatch.Found.One(saved.relation.name, number, saved.rest),
                    match,
                    saved = true,
                )
            }
        }
        val subject = saved?.text ?: said
        val person =
            when (val found = ContactMatch.find(subject, directory)) {
                is ContactMatch.Found.One -> found
                is ContactMatch.Found.Values ->
                    // A call takes no words after the name, as for a person with one number.
                    if (!text && found.rest.isNotEmpty())
                        return IntentOutcome.Failed(
                            context.getString(R.string.contact_not_found, subject),
                        )
                    else found.pick(match.entities[NUMBER]) ?: return whichNumber(found, match)
                is ContactMatch.Found.Several ->
                    return IntentOutcome.Failed(
                        context.getString(
                            R.string.contact_several,
                            subject,
                            found.names.joinToString(", "),
                        ),
                    )
                ContactMatch.Found.None ->
                    return IntentOutcome.Failed(
                        context.getString(R.string.contact_not_found, subject),
                    )
            }
        return open(person, match, saved = false)
    }

    /** Opens the dialer or a messaging app for [person]; [saved] when My information named them. */
    private fun open(
        person: ContactMatch.Found.One,
        match: IntentMatch,
        saved: Boolean,
    ): IntentOutcome {
        if (!text && person.rest.isNotEmpty()) {
            return IntentOutcome.Failed(
                context.getString(R.string.contact_not_found, match.entities[SUBJECT].orEmpty()),
            )
        }
        val intent =
            if (text) {
                Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", person.value, null)).also {
                    (match.entities[BODY] ?: body(person.rest))?.let { message ->
                        it.putExtra(SMS_BODY, message)
                    }
                }
            } else {
                Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", person.value, null))
            }
        val apps = router.appsFor(intent)
        return when (
            val opened =
                router.open(intent, apps, null, if (text) Capability.TEXT else Capability.DIAL)
        ) {
            is AppRouter.Opened.App ->
                IntentOutcome.Reply(
                    context.getString(
                        when {
                            saved && text -> R.string.command_text_saved_done
                            saved -> R.string.command_call_saved_done
                            text -> R.string.command_text_contact_done
                            else -> R.string.command_call_contact_done
                        },
                        person.name,
                        person.value,
                        opened.label,
                    ),
                )
            AppRouter.Opened.Chooser ->
                IntentOutcome.Reply(context.getString(R.string.command_choose))
            AppRouter.Opened.Nothing ->
                IntentOutcome.Failed(
                    context.getString(R.string.command_no_app, descriptor.displayName),
                )
        }
    }

    /** Asks which of [person]'s equally good numbers to use, keeping the message. */
    private fun whichNumber(person: ContactMatch.Found.Values, match: IntentMatch): IntentOutcome {
        val message = match.entities[BODY] ?: body(person.rest)
        return IntentOutcome.Choices(
            context.resources.getQuantityString(
                R.plurals.contact_numbers,
                person.values.size,
                person.name,
                person.values.size,
            ),
            context.getString(R.string.contact_which_number),
            person.values.map { number ->
                val entities = HashMap<String, String>(3)
                entities[SUBJECT] = person.name
                entities[NUMBER] = number
                message?.let { entities[BODY] = it }
                IntentOption(number, id, entities)
            },
        )
    }

    /** The message after the name, without a leading "saying" or "that". */
    private fun body(rest: String): String? {
        val words = rest.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        val lead = bodyLeads.at(words.map { it.lowercase() }, 0)?.consumed ?: 0
        return words.drop(lead).joinToString(" ").trimStart(':', ' ').ifEmpty { null }
    }

    companion object {
        const val CALL_ID = "command.call.contact"
        const val TEXT_ID = "command.text.contact"

        /** An optional entity holding the message, for requests that say it apart from the name. */
        const val BODY = "body"

        /** An optional entity holding the number the user picked when the contact has several. */
        const val NUMBER = "number"
        internal const val SUBJECT = "subject"
        private const val SMS_BODY = "sms_body"

        /**
         * Texting [to], a contact's name or a number as a messaging app shows it, with [body]: an
         * option to pick, run by this command or by [TextCommand].
         */
        fun textOption(to: String, body: String): IntentOption =
            if (PhoneNumbers.read(to) != null) {
                IntentOption(
                    body,
                    TextCommand.ID,
                    mapOf(TextCommand.NUMBER to to, CapabilityCommand.SUBJECT to body),
                )
            } else {
                IntentOption(body, TEXT_ID, mapOf(SUBJECT to to, BODY to body))
            }

        fun both(
            context: Context,
            router: AppRouter,
            lexicon: Lexicon,
            directory: ContactDirectory,
            relations: SavedRelations? = null,
        ) =
            listOf(
                ContactCommand(context, router, lexicon, directory, text = false, relations),
                ContactCommand(context, router, lexicon, directory, text = true, relations),
            )
    }
}
