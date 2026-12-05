// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "relations")
internal data class RelationEntity(
    @PrimaryKey val name: String,
    val value: String,
    val savedAt: Long,
)
