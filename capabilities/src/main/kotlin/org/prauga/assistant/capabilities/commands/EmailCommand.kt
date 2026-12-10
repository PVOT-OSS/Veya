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
import org.prauga.assistant.understanding.Writer

/**
 * "Email Sam about the meeting tomorrow": finds Sam's address in the contacts, or takes a typed
 * address, and opens a mail app with the subject and text ready. Nothing is sent without the user.
 * One instance handles names (and needs the contacts), the other typed addresses and numbers, which
 * get told how to text instead. When an on-device [Writer] is loaded it words the text; otherwise
 * the user's own words fill a template.
 */
class EmailCommand
private constructor(
    private val context: Context,
    private val router: AppRouter,
    lexicon: Lexicon,
    private val directory: EmailDirectory,
    private val writer: Writer,
    private val address: Boolean,
    private val relations: SavedRelations?,
) : IntentHandler {
    private val id = if (address) ADDRESS_ID else CONTACT_ID

    override val descriptor =
        IntentDescriptor(
            id,
            context.getString(R.string.command_email),
            parameters =
                listOf(
                    IntentParameter(
                        TO,
                        required = true,
                        context.getString(R.string.command_email_question),
                    ),
                ),
            requiredPermissions =
                if (address) emptySet() else setOf(Manifest.permission.READ_CONTACTS),
        )

    private val matcher = PatternMatcher.from(id, lexicon.phrases(PHRASES))
    private val bodyLeads = lexicon.optional(BODY_LEAD)
    private val language = lexicon.languages.first()

    override fun match(utterance: Utterance): IntentMatch? {
        val found = matcher.match(utterance) ?: return null
        val to = found.entities[TO]
        if (address != (to != null && (Addresses.starts(to) || number(to)))) return null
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

    /** Only one of the pair counts, so a near miss suggests writing an email once. */
    override fun closeness(utterance: Utterance): Float =
        if (address) 0f else matcher.closeness(utterance)

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val said = match.entities[TO].orEmpty().trim()
        val to = relations?.leading(said)?.text ?: said
        if (number(to)) return IntentOutcome.Failed(context.getString(R.string.email_number, to))
        val first = to.substringBefore(' ').trimEnd(::notWord)
        val person =
            if (Addresses.starts(to)) {
                ContactMatch.Found.One("", first, to.substringAfter(' ', ""))
            } else {
                when (val found = ContactMatch.email(to, directory)) {
                    is ContactMatch.Found.One -> found
                    is ContactMatch.Found.Values ->
                        found.pick(match.entities[ADDRESS]) ?: return whichAddress(found, match)
                    is ContactMatch.Found.Several ->
                        return IntentOutcome.Failed(
                            context.getString(
                                R.string.contact_several,
                                to,
                                found.names.joinToString(", "),
                            ),
                        )
                    ContactMatch.Found.None ->
                        return IntentOutcome.Failed(context.getString(R.string.email_not_found, to))
                }
            }
        val about = match.entities[ABOUT]
        val body = match.entities[BODY] ?: body(person.rest)
        val draft = EmailDraft.of(context, person.name.substringBefore(' '), about, body)
        val written = if (writer.ready) written(person.name, about, body) else null
        val intent =
            Intent(Intent.ACTION_SENDTO, Uri.fromParts(MAILTO, person.value, null))
                .putExtra(Intent.EXTRA_EMAIL, arrayOf(person.value))
        draft.subject?.let { intent.putExtra(Intent.EXTRA_SUBJECT, it) }
        intent.putExtra(Intent.EXTRA_TEXT, written ?: draft.text)
        return when (
            val opened = router.open(intent, router.appsFor(intent), null, Capability.EMAIL)
        ) {
            is AppRouter.Opened.App ->
                IntentOutcome.Reply(
                    if (person.name.isEmpty())
                        context.getString(R.string.command_email_done, person.value, opened.label)
                    else
                        context.getString(
                            R.string.command_email_contact_done,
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

    /** Asks which of [person]'s equally good addresses to use, keeping the subject and text. */
    private fun whichAddress(person: ContactMatch.Found.Values, match: IntentMatch): IntentOutcome {
        val about = match.entities[ABOUT]
        val body = match.entities[BODY] ?: body(person.rest)
        return IntentOutcome.Choices(
            context.resources.getQuantityString(
                R.plurals.contact_addresses,
                person.values.size,
                person.name,
                person.values.size,
            ),
            context.getString(R.string.contact_which_address),
            person.values.map { address ->
                val entities = HashMap<String, String>(4)
                entities[TO] = person.name
                entities[ADDRESS] = address
                about?.let { entities[ABOUT] = it }
                body?.let { entities[BODY] = it }
                IntentOption(address, id, entities)
            },
        )
    }

    private suspend fun written(name: String, about: String?, body: String?): String? {
        if (about == null && body == null) return null
        val input = listOfNotNull(name.ifEmpty { null }, about, body).joinToString("\n")
        return writer.write(Writer.Task.DRAFT_EMAIL, input, language, MAX_WORDS)?.trim()?.ifEmpty {
            null
        }
    }

    /** A phone number given as the recipient; answered with how to text it instead. */
    private fun number(to: String): Boolean {
        val first = to.firstOrNull() ?: return false
        return first.isDigit() || first == '+'
    }

    /** The words after the name, without a leading "saying" or "that". */
    private fun body(rest: String): String? {
        val words = rest.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        val lead = bodyLeads.at(words.map { it.lowercase() }, 0)?.consumed ?: 0
        return words.drop(lead).joinToString(" ").trimStart(':', ' ').ifEmpty { null }
    }

    /** [fragment] as the user typed it, so names and addresses keep their capitals. */
    private fun original(raw: String, fragment: String): String {
        val start = raw.indexOf(fragment, ignoreCase = true)
        return if (start < 0) fragment else raw.substring(start, start + fragment.length)
    }

    companion object {
        const val CONTACT_ID = "compose.email"
        const val ADDRESS_ID = "compose.email.address"
        private const val PHRASES = "compose.email"
        private const val BODY_LEAD = "compose.body.lead"
        private const val TO = "to"
        private const val ABOUT = "about"
        private const val BODY = "body"
        private const val ADDRESS = "address"
        private const val MAILTO = "mailto"
        private const val MAX_WORDS = 150

        fun both(
            context: Context,
            router: AppRouter,
            lexicon: Lexicon,
            directory: EmailDirectory,
            writer: Writer = Writer.None,
            relations: SavedRelations? = null,
        ) =
            listOf(
                EmailCommand(
                    context,
                    router,
                    lexicon,
                    directory,
                    writer,
                    address = false,
                    relations,
                ),
                EmailCommand(
                    context,
                    router,
                    lexicon,
                    directory,
                    writer,
                    address = true,
                    relations,
                ),
            )
    }
}

/** True for a character that ends a name or an address without being part of it, like a comma. */
internal fun notWord(char: Char): Boolean = !char.isLetterOrDigit()

internal object Addresses {
    private val SHAPE = Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")

    /** True when [text] starts with an email address; the cheap check runs first. */
    fun starts(text: String): Boolean {
        var end = text.indexOf(' ').let { if (it < 0) text.length else it }
        while (end > 0 && notWord(text[end - 1])) end--
        val at = text.indexOf('@')
        if (at <= 0 || at >= end) return false
        return SHAPE.matches(text.subSequence(0, end))
    }
}

/** The subject and text of an email, from the user's own words. */
internal class EmailDraft(val subject: String?, val text: String) {
    companion object {
        fun of(context: Context, firstName: String, about: String?, body: String?): EmailDraft {
            val locale = context.resources.configuration.locales[0]
            val subject = (about ?: body?.let(::opening))?.replaceFirstChar { it.titlecase(locale) }
            val greeting =
                if (firstName.isEmpty()) context.getString(R.string.email_greeting_anyone)
                else context.getString(R.string.email_greeting, firstName)
            val content =
                body?.let { sentence(context, it.replaceFirstChar { c -> c.titlecase(locale) }) }
                    ?: about?.let { context.getString(R.string.email_about, it) }
            val text =
                if (content == null) greeting
                else context.getString(R.string.email_text, greeting, content)
            return EmailDraft(subject, text)
        }

        private fun opening(body: String): String {
            val words = body.split(' ').filter { it.isNotEmpty() }
            return words.take(SUBJECT_WORDS).joinToString(" ").trimEnd { !it.isLetterOrDigit() }
        }

        private fun sentence(context: Context, text: String): String =
            if (text.last().isLetterOrDigit()) context.getString(R.string.email_sentence, text)
            else text

        private const val SUBJECT_WORDS = 8
    }
}
