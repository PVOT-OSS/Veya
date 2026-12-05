// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities =
        [
            ConversationEntity::class,
            MessageEntity::class,
            DonatedItemEntity::class,
            DonatedItemFts::class,
            MyCardEntity::class,
            RelationEntity::class,
            AccessLogEntity::class,
        ],
    version = 4,
    exportSchema = true,
    autoMigrations =
        [
            AutoMigration(from = 1, to = 2),
            AutoMigration(from = 2, to = 3),
            AutoMigration(from = 3, to = 4),
        ],
)
internal abstract class MemoryDatabase : RoomDatabase() {
    abstract fun conversations(): ConversationDao

    abstract fun donations(): DonatedItemDao

    abstract fun myInformation(): MyInformationDao

    abstract fun accessLog(): AccessLogDao

    companion object {
        const val NAME = "memory.db"

        fun build(context: Context): MemoryDatabase =
            Room.databaseBuilder(context, MemoryDatabase::class.java, NAME).build()

        fun inMemory(context: Context): MemoryDatabase =
            Room.inMemoryDatabaseBuilder(context, MemoryDatabase::class.java).build()
    }
}
