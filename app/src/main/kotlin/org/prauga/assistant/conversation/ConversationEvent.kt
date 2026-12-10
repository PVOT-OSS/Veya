// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.conversation

import org.prauga.assistant.core.IntentChoice

sealed interface ConversationEvent {
    data class Submit(val text: String) : ConversationEvent

    /** Text shared from another app: starts a new conversation offering what to do with it. */
    data class Share(val text: String) : ConversationEvent

    /**
     * Opened over an app titled [title] that showed [text]: offers what Veya can do with it, and
     * requests may leave details out for the screen to fill. The text is never stored.
     */
    data class Screen(val title: String, val text: String) : ConversationEvent

    data class Choose(val choice: IntentChoice) : ConversationEvent

    /** Runs one of Veya's suggestions, in a new conversation when none is open. */
    data class Run(val choice: IntentChoice) : ConversationEvent

    /** List everything Veya can do, to show it what the last request meant. */
    data object ShowEverything : ConversationEvent

    data class PermissionResult(val choice: IntentChoice, val granted: Boolean) : ConversationEvent

    data object DismissPrompt : ConversationEvent

    data class Unlocked(val choice: IntentChoice) : ConversationEvent

    data object NewConversation : ConversationEvent

    data class Open(val conversationId: String) : ConversationEvent

    data object StartListening : ConversationEvent

    data object FinishListening : ConversationEvent

    data object CancelListening : ConversationEvent

    data object MicrophoneDenied : ConversationEvent

    data object DismissVoiceFailure : ConversationEvent
}
