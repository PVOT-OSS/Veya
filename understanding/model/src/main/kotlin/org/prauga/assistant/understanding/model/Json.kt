// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

/**
 * Reads the model's JSON files: objects become [Map]s (in file order), arrays [List]s, numbers
 * [Double]s. Only at load time, never per request; the JVM has no JSON reader of its own and
 * Android's `org.json` is not on a plain JVM module's class path.
 */
internal class Json private constructor(private val text: String) {
    private var at = 0

    private fun value(): Any? {
        space()
        if (at >= text.length) fail("value expected")
        return when (val c = text[at]) {
            '{' -> obj()
            '[' -> array()
            '"' -> string()
            't' -> literal("true", true)
            'f' -> literal("false", false)
            'n' -> literal("null", null)
            else -> if (c == '-' || c in '0'..'9') number() else fail("unexpected '$c'")
        }
    }

    private fun obj(): Map<String, Any?> {
        val map = LinkedHashMap<String, Any?>()
        at++
        space()
        if (peek() == '}') return map.also { at++ }
        while (true) {
            space()
            if (peek() != '"') fail("name expected")
            val name = string()
            space()
            expect(':')
            map[name] = value()
            space()
            when (next()) {
                ',' -> continue
                '}' -> return map
                else -> fail("',' or '}' expected")
            }
        }
    }

    private fun array(): List<Any?> {
        val list = ArrayList<Any?>()
        at++
        space()
        if (peek() == ']') return list.also { at++ }
        while (true) {
            list += value()
            space()
            when (next()) {
                ',' -> continue
                ']' -> return list
                else -> fail("',' or ']' expected")
            }
        }
    }

    private fun string(): String {
        at++
        val out = StringBuilder()
        while (true) {
            if (at >= text.length) fail("unterminated string")
            when (val c = text[at++]) {
                '"' -> return out.toString()
                '\\' -> {
                    when (val e = next()) {
                        '"',
                        '\\',
                        '/' -> out.append(e)
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            if (at + HEX > text.length) fail("bad escape")
                            out.append(text.substring(at, at + HEX).toInt(RADIX).toChar())
                            at += HEX
                        }
                        else -> fail("bad escape")
                    }
                }
                else -> out.append(c)
            }
        }
    }

    private fun number(): Double {
        val start = at
        while (at < text.length && text[at] in NUMBER) at++
        return text.substring(start, at).toDoubleOrNull() ?: fail("bad number")
    }

    private fun literal(word: String, value: Any?): Any? {
        if (!text.startsWith(word, at)) fail("bad literal")
        at += word.length
        return value
    }

    private fun space() {
        while (at < text.length && text[at] in SPACE) at++
    }

    private fun peek(): Char = if (at < text.length) text[at] else fail("unexpected end")

    private fun next(): Char = peek().also { at++ }

    private fun expect(c: Char) {
        if (next() != c) fail("'$c' expected")
    }

    private fun fail(message: String): Nothing =
        throw IllegalArgumentException("JSON: $message at $at")

    companion object {
        private const val HEX = 4
        private const val RADIX = 16
        private const val SPACE = " \t\n\r"
        private const val NUMBER = "+-0123456789.eE"

        fun parse(text: String): Any? {
            val json = Json(text)
            val value = json.value()
            json.space()
            if (json.at != text.length) json.fail("trailing text")
            return value
        }

        @Suppress("UNCHECKED_CAST")
        fun obj(value: Any?, what: String): Map<String, Any?> =
            value as? Map<String, Any?> ?: throw IllegalArgumentException("$what: object expected")

        fun list(value: Any?, what: String): List<Any?> =
            value as? List<Any?> ?: throw IllegalArgumentException("$what: array expected")

        fun string(value: Any?, what: String): String =
            value as? String ?: throw IllegalArgumentException("$what: string expected")

        fun number(value: Any?, what: String): Double =
            value as? Double ?: throw IllegalArgumentException("$what: number expected")
    }
}
