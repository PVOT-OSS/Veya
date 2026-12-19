// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

/**
 * Whether [later], which a phrase rule took as [meant], is the user saying [earlier] again because
 * Veya's guess [guessed] for it was wrong; by the engine's understanding, and never when both name
 * the same action.
 */
fun IntentEngine.rephrases(
    earlier: String,
    guessed: String,
    later: String,
    meant: String,
): Boolean {
    if (guessed == meant) return false
    val first = Utterance(earlier, fillers)
    val second = Utterance(later, fillers)
    if (first.normalized.isEmpty() || second.normalized.isEmpty()) return false
    return understanding.rephrases(first, guessed, second, meant)
}
