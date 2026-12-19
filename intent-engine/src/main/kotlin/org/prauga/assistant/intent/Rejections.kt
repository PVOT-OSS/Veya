// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.Phrase

/**
 * What the user says when the action Veya just ran isn't what they meant: "no", "that's wrong",
 * "not what I meant" ([Rejection.WRONG], the lexicon's `follow.wrong`), or when they call it off:
 * "cancel", "never mind" ([Rejection.CANCELLED], `follow.cancel`). Matched against the whole
 * request; a language without the phrases hears none.
 */
class Rejections(wrong: List<Phrase>, cancelled: List<Phrase> = emptyList()) {
    private val wrong = PatternMatcher.from(ID, wrong)
    private val cancelled = PatternMatcher.from(CANCEL_ID, cancelled)

    fun heard(utterance: Utterance): Rejection? =
        when {
            wrong.match(utterance) != null -> Rejection.WRONG
            cancelled.match(utterance) != null -> Rejection.CANCELLED
            else -> null
        }

    companion object {
        const val ID = "follow.wrong"
        const val CANCEL_ID = "follow.cancel"

        val NONE = Rejections(emptyList())

        fun of(lexicon: Lexicon) = Rejections(lexicon.phrases(ID), lexicon.phrases(CANCEL_ID))
    }
}
