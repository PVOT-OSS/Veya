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

    /**
     * [example] as a phrase that matches requests worded like it, with each `{slot}` capturing
     * text. [normalize] is how requests are normalized, applied to the example's own words so both
     * read alike. Null when [example] is not usable (see [slotsIn]).
     */
    fun compile(example: String, confidence: Float, normalize: (String) -> String): Phrase? {
        val names = slotsIn(example) ?: return null
        var marked = example
        names.forEachIndexed { index, name ->
            marked = marked.replace("{$name}", "$MARK$index$MARK")
        }
        val parts = normalize(marked).split(MARK)
        if (parts.size != names.size * 2 + 1) return null
        val pattern = StringBuilder()
        val slots = ArrayList<String>(names.size)
        val required = ArrayList<List<String>>(names.size + 1)
        parts.forEachIndexed { index, part ->
            if (index % 2 == 0) {
                if (part.isNotEmpty()) pattern.append(Regex.escape(part))
                part.trim().takeIf { it.isNotEmpty() }?.let { required += listOf(it) }
            } else {
                val name = names.getOrNull(part.toIntOrNull() ?: -1) ?: return null
                slots += name
                pattern.append("(?<").append(name).append(">.+?)")
            }
        }
        if (required.isEmpty()) return null
        return Phrase(Regex(pattern.toString()), confidence, slots, required)
    }

    private const val MARK = '\u0001'
}
