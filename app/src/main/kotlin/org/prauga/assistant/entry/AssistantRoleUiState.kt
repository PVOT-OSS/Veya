// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

/** [offer] is true when Veya isn't the phone's assistant, or Android can't say. */
data class AssistantRoleUiState(val offer: Boolean = false)
