// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.core

import org.prauga.assistant.intent.IntentParameter

sealed interface AssistantEvent {
    data class TurnStarted(val conversationId: String) : AssistantEvent

    data class Reply(val text: String, val intentId: String, val elapsedMillis: Long) :
        AssistantEvent

    data class ActionFailed(val text: String, val intentId: String) : AssistantEvent

    /** [choice] may not run while the phone is locked; run it again once unlocked. */
    data class NeedsUnlock(val choice: IntentChoice) : AssistantEvent

    data class NeedsPermission(val choice: IntentChoice, val permissions: Set<String>) :
        AssistantEvent

    /**
     * Choices to pick from; [question] is null when Veya asks which request was meant. With [more],
     * the user may also ask for everything Veya can do, to show it what the request meant.
     */
    data class Clarify(
        val choices: List<IntentChoice>,
        val question: String? = null,
        val more: Boolean = false,
    ) : AssistantEvent

    /** What the user may do about the reply before it, such as open or undo it. */
    data class Next(val choices: List<IntentChoice>) : AssistantEvent

    /** What Veya can do with text the user shared from another app; empty when nothing fits. */
    data class Offer(val choices: List<IntentChoice>) : AssistantEvent

    data class MissingDetail(val choice: IntentChoice, val parameter: IntentParameter) :
        AssistantEvent

    data class Unanswered(val reason: UnansweredReason) : AssistantEvent
}

data class IntentChoice(
    val intentId: String,
    val displayName: String,
    val entities: Map<String, String>,
)

enum class UnansweredReason {
    NO_LOCAL_MODEL,
    CONVERSATION,
    MISUNDERSTOOD,

    /** The user called off the action Veya guessed; Veya asks before guessing it so again. */
    CANCELLED,
}
