// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One read: how many items of [type] Veya used from an app, and when. Never their content. */
@Entity(tableName = "access_log", indices = [Index("packageName", "type"), Index("readAt")])
internal data class AccessLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val label: String,
    val type: String,
    val count: Int,
    val readAt: Long,
)
