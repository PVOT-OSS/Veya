// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.shortcuts

import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

/**
 * What [build] makes of the list [source] gives, built off the request path: started at once so the
 * first request finds it, and again only when [source] hands over another list. [source] must be
 * cheap, as every request asks it; nothing is read or built while the list stays the same.
 */
class AppsIndex<A, T : Any>(
    private val source: () -> List<A>,
    private val background: Executor,
    private val build: (List<A>) -> T,
) {
    private class Built<A, T>(val value: T, val from: List<A>)

    @Volatile private var built: Built<A, T>? = null
    private val refreshing = AtomicBoolean(false)

    init {
        refresh()
    }

    /** Null until the first build finishes; the last build while a newer one is made. */
    fun current(): T? {
        val known = built
        if (known == null || known.from !== source()) refresh()
        return built?.value
    }

    private fun refresh() {
        if (!refreshing.compareAndSet(false, true)) return
        background.execute {
            try {
                val apps = source()
                built = Built(build(apps), apps)
            } finally {
                refreshing.set(false)
            }
        }
    }

    companion object {
        /** What [read] gives the first time it is asked, for callers that don't follow changes. */
        fun <A> once(read: () -> List<A>): () -> List<A> {
            val list by lazy(read)
            return { list }
        }
    }
}
