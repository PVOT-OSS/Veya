// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

/**
 * [held] is null where Android can't say whether Veya is the phone's assistant; [checked] is false
 * until Veya has asked, so nothing is offered or claimed before then.
 */
data class AssistantRoleUiState(val checked: Boolean = false, val held: Boolean? = null) {
    /** True when Veya isn't the phone's assistant, or Android can't say. */
    val offer: Boolean
        get() = checked && held != true
}
