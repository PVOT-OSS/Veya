// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.prauga.assistant.context.MyCard
import org.prauga.assistant.context.MyInformation
import org.prauga.assistant.context.MyInformationStore
import org.prauga.assistant.context.Relation

/**
 * The user's card and relations in the memory database. [current] is read on the request path, so
 * it lives in memory: [load] fills it once at start and every write refreshes it.
 */
class RoomMyInformationStore
internal constructor(private val dao: MyInformationDao, private val clock: () -> Long) :
    MyInformationStore {
    private val mutex = Mutex()
    private val state = MutableStateFlow(MyInformation())

    override val current: StateFlow<MyInformation> = state.asStateFlow()

    suspend fun load() {
        mutex.withLock { refresh() }
    }

    override suspend fun setCard(card: MyCard) {
        val clean = MyCard(card.name.trim(), card.phone.trim(), card.email.trim())
        mutex.withLock {
            if (clean.isEmpty) {
                dao.deleteCard()
            } else {
                dao.upsert(
                    MyCardEntity(
                        name = clean.name,
                        phone = clean.phone,
                        email = clean.email,
                        updatedAt = clock(),
                    ),
                )
            }
            refresh()
        }
    }

    override suspend fun saveRelation(name: String, value: String): Relation {
        val relation = Relation(Relation.key(name), value.trim())
        require(relation.name.isNotEmpty() && relation.value.isNotEmpty()) {
            "A relation needs a name and a value"
        }
        mutex.withLock {
            dao.upsert(RelationEntity(relation.name, relation.value, clock()))
            refresh()
        }
        return relation
    }

    override suspend fun removeRelation(name: String) {
        mutex.withLock {
            dao.deleteRelation(Relation.key(name))
            refresh()
        }
    }

    override suspend fun clear() {
        mutex.withLock {
            dao.deleteAll()
            refresh()
        }
    }

    private suspend fun refresh() {
        val card = dao.card()?.let { MyCard(it.name, it.phone, it.email) } ?: MyCard()
        state.value = MyInformation(card, dao.relations().map { Relation(it.name, it.value) })
    }
}
