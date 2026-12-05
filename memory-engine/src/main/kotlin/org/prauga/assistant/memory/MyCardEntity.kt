// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import androidx.room.Entity
import androidx.room.PrimaryKey

/** The user's own card: a single row whose [id] is always [ONLY]. */
@Entity(tableName = "my_card")
internal data class MyCardEntity(
    @PrimaryKey val id: Int = ONLY,
    val name: String,
    val phone: String,
    val email: String,
    val updatedAt: Long,
) {
    companion object {
        const val ONLY = 0
    }
}
