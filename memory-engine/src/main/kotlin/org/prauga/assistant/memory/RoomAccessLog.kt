// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.prauga.assistant.context.ContextAccessLog
import org.prauga.assistant.context.ContextRead

/**
 * The log behind "What Veya knows": which kinds of data Veya read from each app, how many items and
 * when. It holds counts and types only, and keeps [KEEP_DAYS] days. [record] returns at once; the
 * write happens on [scope].
 */
class RoomAccessLog
internal constructor(
    private val dao: AccessLogDao,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
) : ContextAccessLog {
    val summary: Flow<List<AccessSummary>> = dao.summary()

    override fun record(reads: List<ContextRead>) {
        if (reads.isEmpty()) return
        val at = clock()
        val rows = reads.map { AccessLogEntity(0, it.packageName, it.label, it.type, it.count, at) }
        scope.launch { dao.insert(rows) }
    }

    suspend fun forget(packageName: String) {
        dao.delete(packageName)
    }

    suspend fun prune(): Int = dao.deleteOlderThan(clock() - TimeUnit.DAYS.toMillis(KEEP_DAYS))

    suspend fun clear() {
        dao.deleteAll()
    }

    companion object {
        const val KEEP_DAYS = 30L
    }
}
