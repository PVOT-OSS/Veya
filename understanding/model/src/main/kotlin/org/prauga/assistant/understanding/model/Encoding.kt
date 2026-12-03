// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

/**
 * One text as the model reads it, [length] tokens: `[CLS]`, the text's pieces, `[SEP]`, then
 * padding. [starts] and [ends] are each piece's place in the text (UTF-16 indices; 0 and 0 for the
 * special tokens and padding). Reused from request to request, so tokenizing allocates nothing once
 * its scratch space fits the longest text seen.
 */
class Encoding(val length: Int) {
    init {
        require(length >= 2) { "Room for [CLS] and [SEP] needed" }
    }

    val ids = IntArray(length)
    val mask = IntArray(length)
    val starts = IntArray(length)
    val ends = IntArray(length)

    /** Tokens in use, `[CLS]` and `[SEP]` included. */
    var size = 0
        internal set

    internal var chars = CharArray(INITIAL_SCRATCH)
    internal var from = IntArray(INITIAL_SCRATCH)
    internal var to = IntArray(INITIAL_SCRATCH)

    internal fun ensureScratch(capacity: Int) {
        if (chars.size >= capacity) return
        chars = CharArray(capacity)
        from = IntArray(capacity)
        to = IntArray(capacity)
    }

    private companion object {
        const val INITIAL_SCRATCH = 256
    }
}
