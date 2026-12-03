// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

/**
 * Word pieces and their ids, looked up straight from a range of a char buffer so that tokenizing
 * creates no strings. Open addressing with linear probing, at most half full.
 */
internal class PieceTable(entries: Map<String, Int>) {
    private val slots: Int
    private val keys: Array<String?>
    private val values: IntArray

    init {
        var capacity = MIN_CAPACITY
        while (capacity < entries.size * 2) capacity = capacity shl 1
        slots = capacity - 1
        keys = arrayOfNulls(capacity)
        values = IntArray(capacity)
        for ((key, value) in entries) {
            var slot = spread(key.hashCode()) and slots
            while (keys[slot] != null) slot = (slot + 1) and slots
            keys[slot] = key
            values[slot] = value
        }
    }

    /** The id of `buffer[from, to)`, or -1. */
    fun get(buffer: CharArray, from: Int, to: Int): Int {
        var hash = 0
        for (i in from until to) hash = HASH_MULTIPLIER * hash + buffer[i].code
        var slot = spread(hash) and slots
        while (true) {
            val key = keys[slot] ?: return -1
            if (key.length == to - from && same(key, buffer, from)) return values[slot]
            slot = (slot + 1) and slots
        }
    }

    private fun same(key: String, buffer: CharArray, from: Int): Boolean {
        for (i in key.indices) if (key[i] != buffer[from + i]) return false
        return true
    }

    private companion object {
        const val MIN_CAPACITY = 16
        const val HASH_MULTIPLIER = 31
        const val SPREAD_SHIFT = 16

        /** [String.hashCode] for the same characters, with its high bits folded in. */
        fun spread(hash: Int): Int = hash xor (hash ushr SPREAD_SHIFT)
    }
}
