// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import org.prauga.assistant.context.ContextEngine
import org.prauga.assistant.core.ConversationStore

class MemoryEngine
private constructor(
    private val database: MemoryDatabase,
    preferences: SharedPreferences,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val conversations: ConversationStore = RoomConversationStore(database)

    val myInformation: RoomMyInformationStore =
        RoomMyInformationStore(database.myInformation(), clock)

    val retention: HistoryRetention = HistoryRetention(database.conversations(), preferences, clock)

    fun donatedContext(
        engine: ContextEngine,
        clock: () -> Long = System::currentTimeMillis,
    ): DonatedContextStore = DonatedContextStore(database.donations(), engine, clock)

    /** The access log; [scope] runs its writes so recording never waits for the disk. */
    fun accessLog(scope: CoroutineScope): RoomAccessLog =
        RoomAccessLog(database.accessLog(), scope, clock)

    /** The user's habits; [scope] runs their writes and keeps the latest in memory. */
    fun habits(scope: CoroutineScope, moment: (Long) -> Moment = { Moment.at(it) }): RoomHabits =
        RoomHabits(database.habits(), scope, clock, moment)

    internal fun databaseForTests(): MemoryDatabase = database

    fun close() {
        database.close()
    }

    companion object {
        /** The database of conversations, My information, shared items and the access log. */
        const val DATABASE = MemoryDatabase.NAME

        fun create(context: Context): MemoryEngine =
            MemoryEngine(MemoryDatabase.build(context), preferences(context))

        internal fun inMemory(
            context: Context,
            clock: () -> Long = System::currentTimeMillis,
        ): MemoryEngine =
            MemoryEngine(MemoryDatabase.inMemory(context), preferences(context), clock)

        private fun preferences(context: Context): SharedPreferences =
            context.getSharedPreferences(HistoryRetention.FILE, Context.MODE_PRIVATE)
    }
}
