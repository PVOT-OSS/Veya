// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.commands

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.prauga.assistant.context.MyCard
import org.prauga.assistant.context.MyInformation
import org.prauga.assistant.context.MyInformationStore
import org.prauga.assistant.context.Relation

class FakeMyInformationStore : MyInformationStore {
    private val state = MutableStateFlow(MyInformation())

    override val current: StateFlow<MyInformation> = state

    override suspend fun setCard(card: MyCard) {
        state.update { it.copy(card = card) }
    }

    override suspend fun saveRelation(name: String, value: String): Relation {
        val relation = Relation(Relation.key(name), value)
        state.update { information ->
            information.copy(
                relations = information.relations.filter { it.name != relation.name } + relation,
            )
        }
        return relation
    }

    override suspend fun removeRelation(name: String) {
        state.update { information ->
            information.copy(relations = information.relations.filter { it.name != name })
        }
    }

    override suspend fun clear() {
        state.value = MyInformation()
    }
}
