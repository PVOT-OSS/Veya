// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.context

import kotlinx.coroutines.flow.StateFlow

/** Kept on the phone only. Writes are suspend calls; [current] is always the latest state. */
interface MyInformationStore {
    val current: StateFlow<MyInformation>

    suspend fun setCard(card: MyCard)

    /** Saves [value] as the user's [name] relation, replacing an earlier one with that name. */
    suspend fun saveRelation(name: String, value: String): Relation

    suspend fun removeRelation(name: String)

    suspend fun clear()
}
