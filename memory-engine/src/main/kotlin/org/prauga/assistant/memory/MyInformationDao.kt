// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

@Dao
internal interface MyInformationDao {
    @Query("SELECT * FROM my_card LIMIT 1") suspend fun card(): MyCardEntity?

    @Upsert suspend fun upsert(card: MyCardEntity)

    @Query("SELECT * FROM relations ORDER BY name") suspend fun relations(): List<RelationEntity>

    @Upsert suspend fun upsert(relation: RelationEntity)

    @Query("DELETE FROM relations WHERE name = :name") suspend fun deleteRelation(name: String)

    @Query("DELETE FROM my_card") suspend fun deleteCard()

    @Query("DELETE FROM relations") suspend fun deleteRelations()

    @Transaction
    suspend fun deleteAll() {
        deleteCard()
        deleteRelations()
    }
}
