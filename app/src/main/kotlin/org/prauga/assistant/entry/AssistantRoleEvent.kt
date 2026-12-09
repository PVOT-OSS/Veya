// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

sealed interface AssistantRoleEvent {
    /** The screen is back in front: the user may have changed the assistant meanwhile. */
    data object Check : AssistantRoleEvent

    data object Make : AssistantRoleEvent

    /** Pick another assistant: only the system's settings can take the role away. */
    data object Change : AssistantRoleEvent

    /** The system's role request closed, granted or not. */
    data object Requested : AssistantRoleEvent
}
