// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.core

import org.prauga.assistant.intent.Found
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.Referred
import org.prauga.assistant.intent.Resolution

/**
 * A request whose detail names something in the user's data, read again with that thing in its
 * place: "call the number Sam sent" becomes "call +1 555 0101", which a rule then reads as a call
 * to a number rather than to a contact named "the number Sam sent".
 */
internal object Referrals {
    sealed interface Read {
        /** Run [resolution], saying [label] first: the value used and where it came from. */
        data class Run(val resolution: Resolution, val label: String) : Read

        data class Ask(val choices: List<IntentChoice>, val question: String) : Read

        data class Missing(val text: String, val intentId: String) : Read
    }

    /** [resolution] of [text] read again, or null when none of its details names anything. */
    suspend fun read(engine: IntentEngine, text: String, resolution: Resolution): Read? {
        val match = matchOf(resolution) ?: return null
        for ((name, detail) in match.entities) {
            if (name.startsWith(IntentEngine.ACTION_ENTITY) || detail.isBlank()) continue
            val referred = engine.references.find(detail) ?: continue
            return when (referred) {
                is Referred.Missing -> Read.Missing(referred.text, match.intentId)
                is Referred.Values -> {
                    val read =
                        referred.values.map { found ->
                            found to swapped(engine, text, match, name, detail, found.value)
                        }
                    read.singleOrNull()?.let { (found, again) -> Read.Run(again, found.label) }
                        ?: Read.Ask(choices(read), referred.question)
                }
            }
        }
        return null
    }

    /**
     * What the rules read, also when it waits for a permission: the value read may change the
     * action to one that needs none ("call the number Sam sent" needs no contacts).
     */
    private fun matchOf(resolution: Resolution): IntentMatch? =
        when (resolution) {
            is Resolution.Matched -> resolution.candidate.match
            is Resolution.MissingParameter -> resolution.candidate.match
            is Resolution.NeedsPermission -> resolution.candidate.match
            is Resolution.Ambiguous,
            Resolution.NoMatch -> null
        }

    /**
     * [text] with [value] in place of [detail], read by the rules again, so the value can change
     * which action runs; when it can't be read that way, the same action with [value] as [name].
     */
    private fun swapped(
        engine: IntentEngine,
        text: String,
        match: IntentMatch,
        name: String,
        detail: String,
        value: String,
    ): Resolution {
        val at = text.indexOf(detail, ignoreCase = true)
        if (at >= 0) {
            val again = engine.resolve(text.replaceRange(at, at + detail.length, value), false)
            if (again is Resolution.Matched) return again
        }
        return engine.resolve(match.intentId, match.entities + (name to value))
    }

    private fun choices(read: List<Pair<Found, Resolution>>): List<IntentChoice> =
        read.mapNotNull { (found, resolution) ->
            val candidate =
                when (resolution) {
                    is Resolution.Matched -> resolution.candidate
                    is Resolution.NeedsPermission -> resolution.candidate
                    else -> null
                }
            candidate?.let { IntentChoice(it.match.intentId, found.label, it.match.entities) }
        }
}
