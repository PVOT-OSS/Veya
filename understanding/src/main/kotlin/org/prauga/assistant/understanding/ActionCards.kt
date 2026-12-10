// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding

import java.util.Locale

/** A slot of an action card: its name and the kind of value it holds (see [ActionCards.KINDS]). */
data class CardSlot(val name: String, val kind: String)

/**
 * The text the on-device model reads for one action. Built only by [ActionCards], so built-in and
 * app actions follow the same rules.
 */
data class ActionCard(
    val id: String,
    val says: String,
    val slots: List<CardSlot>,
    val examples: List<String>,
) {
    /**
     * Four lines, no line break at the end:
     * ```
     * action: <id>
     * says: <name>
     * slots: <slot> (<kind>), … | none
     * examples: <request> | <request> | …
     * ```
     */
    val text: String
        get() = buildString {
            append(ACTION).append(id).append('\n')
            append(SAYS).append(says).append('\n')
            append(SLOTS)
            if (slots.isEmpty()) append(NONE)
            slots.forEachIndexed { index, slot ->
                if (index > 0) append(", ")
                append(slot.name).append(" (").append(slot.kind).append(')')
            }
            append('\n')
            append(EXAMPLES).append(examples.joinToString(" | "))
        }

    private companion object {
        const val ACTION = "action: "
        const val SAYS = "says: "
        const val SLOTS = "slots: "
        const val EXAMPLES = "examples: "
        const val NONE = "none"
    }
}

/**
 * Builds action cards, for Veya's own actions from the lexicon's `[card]` sections and for the
 * actions apps declare. Every rule here is part of the model contract and mirrored byte for byte by
 * the model's training code; the golden files under `src/test/resources/action-cards/` pin it.
 * - Text: runs of space, tab, line feed, vertical tab, form feed and carriage return become one
 *   space; leading and trailing spaces go.
 * - Examples: also lowercased (root locale), `’` becomes `'`; empty ones, ones with `|`, and
 *   repeats are dropped; at most [MAX_EXAMPLES] are kept, in their order.
 * - Slot kinds outside [KINDS] become `text`.
 * - Built-in cards take the slots the intent's phrases capture, in order of first appearance, and
 *   are sorted by id.
 */
object ActionCards {
    const val TEXT = "text"
    val KINDS = setOf(TEXT, "number", "duration", "time", "date", "person", "place")
    const val MAX_EXAMPLES = 10

    /**
     * How Android names the built-in intents of App Actions, such as `actions.intent.GET_THING`.
     */
    const val APP_ACTIONS = "actions.intent."

    private val WHITESPACE = Regex("[ \\t\\n\\u000B\\f\\r]+")

    fun card(id: String, says: String, slots: List<CardSlot>, examples: List<String>): ActionCard =
        ActionCard(
            id = clean(id),
            says = clean(says),
            slots = slots.map { CardSlot(clean(it.name), it.kind.takeIf(KINDS::contains) ?: TEXT) },
            examples =
                examples
                    .asSequence()
                    .map { clean(it).lowercase(Locale.ROOT).replace('’', '\'') }
                    .filter { it.isNotEmpty() && '|' !in it }
                    .distinct()
                    .take(MAX_EXAMPLES)
                    .toList(),
        )

    /**
     * A card for every action [lexicon] has a `[card]` section for, sorted by id; App Actions other
     * apps declare are left out, since only installed apps bring them.
     */
    fun builtIn(lexicon: Lexicon): List<ActionCard> =
        lexicon.cardIds
            .filterNot { it.startsWith(APP_ACTIONS) }
            .sorted()
            .mapNotNull {
                ofLexicon(lexicon, it)
            }

    /** The card [lexicon] has for [id], such as an App Action's built-in intent; null without. */
    fun ofLexicon(lexicon: Lexicon, id: String): ActionCard? {
        val text = lexicon.card(id) ?: return null
        return card(
            id,
            text.says,
            lexicon.slots(id).map { CardSlot(it, text.kinds[it] ?: TEXT) },
            text.examples,
        )
    }

    /** Cards separated by a blank line, ending with a line break: the golden files' format. */
    fun join(cards: List<ActionCard>): String =
        cards.joinToString("\n\n", postfix = "\n") { it.text }

    private fun clean(text: String): String = WHITESPACE.replace(text, " ").trim(' ')
}
