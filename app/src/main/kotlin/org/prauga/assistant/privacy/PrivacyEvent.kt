// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.privacy

import org.prauga.assistant.memory.Retention

sealed interface PrivacyEvent {
    data class SetRetention(val retention: Retention) : PrivacyEvent

    data object DeleteHistory : PrivacyEvent

    data object ForgetHabits : PrivacyEvent
}
