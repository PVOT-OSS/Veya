// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.me

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.prauga.assistant.IoDispatcher
import org.prauga.assistant.context.MyCard
import org.prauga.assistant.context.MyInformation
import org.prauga.assistant.context.MyInformationStore

@HiltViewModel
class MyInformationViewModel
@Inject
constructor(
    private val store: MyInformationStore,
    private val contacts: ContactCardReader,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {
    val state: StateFlow<MyInformation> = store.current

    private val notices = Channel<MyInformationNotice>(Channel.BUFFERED)

    val notice: Flow<MyInformationNotice> = notices.receiveAsFlow()

    fun onEvent(event: MyInformationEvent) {
        viewModelScope.launch {
            withContext(io) {
                when (event) {
                    is MyInformationEvent.SaveCard -> store.setCard(event.card)
                    MyInformationEvent.UseProfile -> fill(contacts.profile())
                    is MyInformationEvent.UseContact -> fill(contacts.contact(event.contact))
                    is MyInformationEvent.SaveRelation -> {
                        if (event.name.isBlank() || event.value.isBlank()) {
                            notices.send(MyInformationNotice.RELATION_INCOMPLETE)
                        } else {
                            store.saveRelation(event.name, event.value)
                        }
                    }
                    is MyInformationEvent.RemoveRelation -> store.removeRelation(event.name)
                    MyInformationEvent.Clear -> store.clear()
                }
            }
        }
    }

    private suspend fun fill(card: MyCard?) {
        if (card == null) {
            notices.send(MyInformationNotice.NO_CARD)
            return
        }
        val current = store.current.value.card
        store.setCard(
            MyCard(
                name = card.name.ifBlank { current.name },
                phone = card.phone.ifBlank { current.phone },
                email = card.email.ifBlank { current.email },
            ),
        )
    }
}
