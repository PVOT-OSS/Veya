// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.context

/**
 * [actions] lets Veya run the app's declared actions while [enabled] lets it use the app at all.
 */
data class ContextGrant(
    val enabled: Boolean,
    val maxSensitivity: Sensitivity,
    val actions: Boolean = true,
) {
    val runsActions: Boolean
        get() = enabled && actions

    companion object {
        val Denied = ContextGrant(enabled = false, maxSensitivity = Sensitivity.PUBLIC)
    }
}

fun interface ContextGrants {
    fun grantFor(provider: ContextProviderDescriptor): ContextGrant
}
