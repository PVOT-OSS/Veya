// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import org.prauga.assistant.context.ContextEngine
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.context.ContextQuery

/** Asks the connected apps the user turned on; empty when none are on or none answer in time. */
class ContextLookup(private val engine: ContextEngine, private val readiness: ContextReadiness) {
    suspend fun find(query: ContextQuery): List<ContextItem> {
        if (!readiness.anyEnabled() && engine.providers.value.isEmpty()) return emptyList()
        readiness.ensureConnected(CONNECT_TIMEOUT_MILLIS)
        return engine.query(query).items
    }

    private companion object {
        const val CONNECT_TIMEOUT_MILLIS = 300L
    }
}
