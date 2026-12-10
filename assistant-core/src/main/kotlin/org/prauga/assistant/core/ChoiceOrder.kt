// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.core

/**
 * Puts the choices Veya offers in the order the user most likely wants. It may only reorder: the
 * assistant ignores an answer that drops or adds a choice, so an order never decides for the user.
 */
fun interface ChoiceOrder {
    fun order(choices: List<IntentChoice>): List<IntentChoice>

    companion object {
        val NONE = ChoiceOrder { it }
    }
}

internal fun ChoiceOrder.reorder(choices: List<IntentChoice>): List<IntentChoice> {
    if (choices.size < 2) return choices
    val reordered = order(choices)
    val same = reordered.size == choices.size && reordered.toSet() == choices.toSet()
    return if (same) reordered else choices
}
