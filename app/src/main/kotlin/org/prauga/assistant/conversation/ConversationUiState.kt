// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.conversation

import androidx.annotation.StringRes
import org.prauga.assistant.R
import org.prauga.assistant.core.IntentChoice
import org.prauga.assistant.speech.VoiceFailure

data class ConversationUiState(
    val conversationId: String? = null,
    val entries: List<ConversationEntry> = emptyList(),
    val prompt: ConversationPrompt? = null,
    val busy: Boolean = false,
    val lastReplyLatencyMillis: Long? = null,
    val voice: VoiceUiState = VoiceUiState(),
    val suggested: List<IntentChoice> = emptyList(),
)

data class VoiceUiState(
    val available: Boolean = false,
    val listening: Boolean = false,
    val heard: String = "",
    val failure: VoiceFailure? = null,
    /** How loud the user is while listening, 0 to 1. */
    val level: Float = 0f,
)

sealed interface ConversationEntry {
    val key: Long

    data class User(override val key: Long, val text: String) : ConversationEntry

    data class Reply(override val key: Long, val text: String) : ConversationEntry

    data class Failure(override val key: Long, val text: String) : ConversationEntry

    /** Veya had no answer; [text] says so warmly when the request read as conversation. */
    data class Unanswered(override val key: Long, @StringRes val text: Int = R.string.unanswered) :
        ConversationEntry
}

sealed interface ConversationPrompt {
    data class Permission(val choice: IntentChoice, val permissions: Set<String>) :
        ConversationPrompt

    /** With [more], a last choice lists everything Veya can do. */
    data class Clarify(
        val choices: List<IntentChoice>,
        val question: String? = null,
        val more: Boolean = false,
    ) : ConversationPrompt

    data class MissingDetail(
        val choice: IntentChoice,
        val parameter: String,
        val question: String?,
        val choices: List<String> = emptyList(),
    ) : ConversationPrompt

    /** What to do about the answer above, such as open or undo it. */
    data class Next(val choices: List<IntentChoice>) : ConversationPrompt

    /** What Veya can do with text the user shared from another app. */
    data class Offer(val choices: List<IntentChoice>) : ConversationPrompt

    data object PermissionDenied : ConversationPrompt

    data class Unlock(val choice: IntentChoice) : ConversationPrompt
}
