// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.core

/** Told of every action that ran; [action] holds only the entities that name the action. */
fun interface ActionLog {
    fun ran(intentId: String, action: Map<String, String>)

    companion object {
        val NONE = ActionLog { _, _ -> }
    }
}
