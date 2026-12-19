// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

/**
 * The user called off [intentId] right after Veya guessed it for [text]: from then on Veya asks
 * before acting on that guess for the request, by [Understanding.doubt]. Like [IntentEngine.learn],
 * it keeps only the entities that name the action.
 */
fun IntentEngine.doubt(text: String, intentId: String, entities: Map<String, String>) {
    val utterance = Utterance(text, fillers)
    if (utterance.normalized.isEmpty()) return
    understanding.doubt(
        utterance,
        intentId,
        entities.filterKeys { it.startsWith(IntentEngine.ACTION_ENTITY) },
    )
}
