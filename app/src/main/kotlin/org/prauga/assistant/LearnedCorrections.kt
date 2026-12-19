// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import org.prauga.assistant.understanding.model.Learning

/**
 * What Veya learned from the user's corrections, kept only on this phone: each time they picked an
 * action after Veya had no answer or asked. For screens that show what Veya knows.
 */
interface LearnedCorrections {
    /** How many corrections Veya keeps. */
    val learned: StateFlow<Int>

    /**
     * When Veya last learned the user's phrasings from them; null while it uses nothing learned.
     */
    val learning: StateFlow<Learning?>

    /** Each request the user taught Veya, oldest first. */
    val taught: Flow<List<Taught>>

    /** Forgets every correction and what Veya learned from them, here and in storage. */
    fun forget()

    /**
     * Forgets what the user taught for one request ([Taught.text]), here and in storage. The
     * phrasings Veya learned from all corrections go with it, and are learned again from the rest.
     */
    fun forget(text: String)
}

/**
 * One request the user taught Veya: its [text] as Veya normalised it, and the action they picked,
 * [intentId] with the [fixed] entities that name it. When [doubted], they called off Veya's guess
 * of that action instead, and Veya asks before acting on it.
 */
data class Taught(
    val text: String,
    val intentId: String,
    val fixed: Map<String, String>,
    val doubted: Boolean = false,
)
