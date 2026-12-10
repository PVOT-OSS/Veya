// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.shortcuts

import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

/**
 * What [build] makes of the apps [source] reads, built off the request path: started at once so the
 * first request finds it, and read again in the background when a minute old.
 */
class AppsIndex<T : Any>(
    private val source: () -> List<AppDeclared>,
    private val background: Executor,
    private val clock: () -> Long,
    private val build: (List<AppDeclared>) -> T,
) {
    private class Built<T>(val value: T, val at: Long)

    @Volatile private var built: Built<T>? = null
    private val refreshing = AtomicBoolean(false)

    init {
        refresh(clock())
    }

    /** Null until the first read finishes. */
    fun current(): T? {
        val now = clock()
        val known = built
        if (known == null || now - known.at > REFRESH_MILLIS) refresh(now)
        return built?.value
    }

    private fun refresh(now: Long) {
        if (!refreshing.compareAndSet(false, true)) return
        background.execute {
            try {
                built = Built(build(source()), now)
            } finally {
                refreshing.set(false)
            }
        }
    }

    private companion object {
        /** Apps change rarely; this keeps a new app's shortcuts at most a minute away. */
        const val REFRESH_MILLIS = 60_000L
    }
}
