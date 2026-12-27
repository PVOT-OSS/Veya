// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.privacy

import org.prauga.assistant.memory.Retention

data class PrivacyUiState(
    val retention: Retention = Retention.FOREVER,
    val conversations: Int = 0,
    val habits: Int = 0,
    val loading: Boolean = false,
)
