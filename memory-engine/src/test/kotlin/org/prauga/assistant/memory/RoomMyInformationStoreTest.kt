// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.context.MyCard
import org.prauga.assistant.context.Relation
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoomMyInformationStoreTest {
    private val memory = MemoryEngine.inMemory(ApplicationProvider.getApplicationContext())
    private val store = memory.myInformation

    @After
    fun close() {
        memory.close()
    }

    @Test
    fun startsEmptyAndKeepsTheCardTrimmed() = runTest {
        store.load()
        assertTrue(store.current.value.isEmpty)
        store.setCard(MyCard(" Alex Doe ", "+1 555 0100", ""))
        assertEquals(MyCard("Alex Doe", "+1 555 0100", ""), store.current.value.card)
    }

    @Test
    fun relationsAreKeyedByTheirNameInLowerCaseAndReplaced() = runTest {
        assertEquals(Relation("mom", "Jane Doe"), store.saveRelation(" Mom ", "Jane Doe"))
        store.saveRelation("MOM", "Janet Doe")
        store.saveRelation("my  office", "12 Main St")
        val information = store.current.value
        assertEquals(
            listOf(Relation("mom", "Janet Doe"), Relation("my office", "12 Main St")),
            information.relations,
        )
        assertEquals("Janet Doe", information.relation("Mom")?.value)
        store.removeRelation("mom")
        assertNull(store.current.value.relation("mom"))
    }

    @Test
    fun survivesAReloadAndClearsEverything() = runTest {
        store.setCard(MyCard("Alex", "", "alex@example.org"))
        store.saveRelation("brother", "Sam Lee")
        val reopened = MemoryEngineAccess.myInformation(memory)
        reopened.load()
        assertEquals(store.current.value, reopened.current.value)
        store.clear()
        reopened.load()
        assertTrue(reopened.current.value.isEmpty)
    }

    @Test
    fun anEmptyCardIsForgotten() = runTest {
        store.setCard(MyCard("Alex", "", ""))
        store.setCard(MyCard(" ", "", ""))
        assertTrue(store.current.value.card.isEmpty)
    }
}
