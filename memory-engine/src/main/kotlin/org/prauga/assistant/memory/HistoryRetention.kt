// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import android.content.SharedPreferences
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The user's choice of how long to keep conversations, and the pruning that applies it. A
 * conversation goes once its last message is older than the period.
 */
class HistoryRetention
internal constructor(
    private val dao: ConversationDao,
    private val preferences: SharedPreferences,
    private val clock: () -> Long,
) {
    private val state = MutableStateFlow(read())

    val period: StateFlow<Retention> = state.asStateFlow()

    val count: Flow<Int> = dao.count()

    fun set(retention: Retention) {
        state.value = retention
        preferences.edit().putString(KEY, retention.name).apply()
    }

    /** Deletes the conversations older than the period; how many went. */
    suspend fun prune(): Int {
        val days = state.value.days ?: return 0
        return dao.deleteOlderThan(clock() - TimeUnit.DAYS.toMillis(days))
    }

    suspend fun deleteEverything(): Int = dao.deleteAll()

    private fun read(): Retention {
        val name = preferences.getString(KEY, null)
        return Retention.entries.firstOrNull { it.name == name } ?: Retention.FOREVER
    }

    companion object {
        const val FILE = "history"
        private const val KEY = "retention"
    }
}
