// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.content.Intent

sealed interface AssistantRoleEffect {
    /** Ask for the role with the system's own dialog. */
    data class Request(val intent: Intent) : AssistantRoleEffect

    /** Let the user pick the assistant in [AssistantRole.settings]. */
    data object OpenSettings : AssistantRoleEffect
}
