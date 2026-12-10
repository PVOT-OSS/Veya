// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.commands

import android.content.Context
import androidx.annotation.StringRes
import org.prauga.assistant.capabilities.R
import org.prauga.assistant.context.MyCard
import org.prauga.assistant.context.MyInformationStore
import org.prauga.assistant.context.Relation
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.WordTable

/**
 * "Who am I", "what's my number", "who is my mom" and "remember that Sam is my brother": answers
 * from, and saves to, the user's own card and relations, all kept on the phone.
 */
class MyInformationCommand
private constructor(
    private val context: Context,
    lexicon: Lexicon,
    private val kind: Kind,
    private val store: MyInformationStore,
) : IntentHandler {
    enum class Kind(val id: String, @StringRes val label: Int) {
        NAME("me.name", R.string.command_me_name),
        NUMBER("me.number", R.string.command_me_number),
        EMAIL("me.email", R.string.command_me_email),
        RELATION("me.relation", R.string.command_me_relation),
        SAVE("me.relation.save", R.string.command_me_save),
    }

    override val descriptor = IntentDescriptor(kind.id, context.getString(kind.label))

    private val matcher = PatternMatcher.from(kind.id, lexicon.phrases(kind.id))
    private val nameFields = lexicon.optional(FIELD_NAME)
    private val phoneFields = lexicon.optional(FIELD_PHONE)
    private val emailFields = lexicon.optional(FIELD_EMAIL)

    override fun match(utterance: Utterance): IntentMatch? {
        val found = matcher.match(utterance) ?: return null
        val value = found.entities[VALUE] ?: return found
        val start = utterance.raw.indexOf(value, ignoreCase = true)
        val original =
            if (start < 0) value else utterance.raw.substring(start, start + value.length)
        return found.copy(entities = found.entities + (VALUE to original))
    }

    override fun closeness(utterance: Utterance): Float = matcher.closeness(utterance)

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val information = store.current.value
        val card = information.card
        return when (kind) {
            Kind.NAME -> known(card.name, R.string.me_name, R.string.me_name_unknown)
            Kind.NUMBER -> known(card.phone, R.string.me_number, R.string.me_number_unknown)
            Kind.EMAIL -> known(card.email, R.string.me_email, R.string.me_email_unknown)
            Kind.RELATION -> {
                val name = Relation.key(match.entities[RELATION].orEmpty())
                val relation =
                    information.relation(name)
                        ?: return IntentOutcome.Reply(
                            context.getString(R.string.me_relation_unknown, name),
                        )
                IntentOutcome.Reply(
                    context.getString(R.string.me_relation, relation.name, relation.value),
                )
            }
            Kind.SAVE -> save(match, card)
        }
    }

    private suspend fun save(match: IntentMatch, card: MyCard): IntentOutcome {
        val name = Relation.key(match.entities[RELATION].orEmpty())
        val value = match.entities[VALUE].orEmpty().trim()
        if (name.isEmpty() || value.isEmpty()) {
            return IntentOutcome.Failed(context.getString(R.string.me_save_unclear))
        }
        val words = name.split(' ')
        return when {
            nameFields.whole(words) -> {
                store.setCard(card.copy(name = value))
                IntentOutcome.Reply(context.getString(R.string.me_saved_name, value))
            }
            phoneFields.whole(words) -> {
                if (PhoneNumbers.read(value) == null) {
                    return IntentOutcome.Failed(
                        context.getString(R.string.me_save_not_number, value),
                    )
                }
                store.setCard(card.copy(phone = value))
                IntentOutcome.Reply(context.getString(R.string.me_saved_number, value))
            }
            emailFields.whole(words) -> {
                if (!Addresses.starts(value) || ' ' in value) {
                    return IntentOutcome.Failed(
                        context.getString(R.string.me_save_not_email, value),
                    )
                }
                store.setCard(card.copy(email = value))
                IntentOutcome.Reply(context.getString(R.string.me_saved_email, value))
            }
            else -> {
                val saved = store.saveRelation(name, value)
                IntentOutcome.Reply(
                    context.getString(R.string.me_saved_relation, saved.name, saved.value),
                )
            }
        }
    }

    private fun known(value: String, @StringRes found: Int, @StringRes unknown: Int) =
        IntentOutcome.Reply(
            if (value.isBlank()) context.getString(unknown) else context.getString(found, value),
        )

    private fun WordTable.whole(words: List<String>): Boolean = at(words, 0)?.consumed == words.size

    companion object {
        private const val RELATION = "relation"
        private const val VALUE = "value"
        private const val FIELD_NAME = "me.field.name"
        private const val FIELD_PHONE = "me.field.phone"
        private const val FIELD_EMAIL = "me.field.email"

        fun all(context: Context, lexicon: Lexicon, store: MyInformationStore) =
            Kind.entries.map { MyInformationCommand(context, lexicon, it, store) }
    }
}
