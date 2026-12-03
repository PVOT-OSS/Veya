// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding

/**
 * Example requests apps write for their actions, such as "add {item} to my shopping list", where
 * `{slot}` marks a slot's value.
 */
object ExamplePhrases {
    private val PLACEHOLDER = Regex("\\{([a-z][a-z0-9]*)\\}")

    /**
     * The slots [example] names, in order, or null when it is not a usable example: a slot it names
     * twice, a brace outside a `{slot}`, or nothing but slots.
     */
    fun slotsIn(example: String): List<String>? {
        val names = PLACEHOLDER.findAll(example).map { it.groupValues[1] }.toList()
        if (names.size != names.toSet().size) return null
        val rest = PLACEHOLDER.replace(example, " ")
        if ('{' in rest || '}' in rest || rest.none { it.isLetterOrDigit() }) return null
        return names
    }
}
