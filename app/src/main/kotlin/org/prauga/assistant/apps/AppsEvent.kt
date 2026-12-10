// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.apps

import org.prauga.assistant.capabilities.Capability
import org.prauga.assistant.context.Sensitivity

sealed interface AppsEvent {
    data class SetEnabled(val packageName: String, val enabled: Boolean) : AppsEvent

    data class SetActions(val packageName: String, val allowed: Boolean) : AppsEvent

    data class SetNotify(val packageName: String, val notify: Boolean) : AppsEvent

    data class SetSuggest(val packageName: String, val suggest: Boolean) : AppsEvent

    data class SetLimit(val packageName: String, val limit: Sensitivity) : AppsEvent

    data class SetPreferred(
        val packageName: String,
        val capability: Capability,
        val preferred: Boolean,
    ) : AppsEvent
}
