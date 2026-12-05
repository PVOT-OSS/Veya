// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.core.MessageKind
import org.prauga.assistant.core.StoredMessage
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HistoryRetentionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val now = TimeUnit.DAYS.toMillis(400)
    private val memory = MemoryEngine.inMemory(context) { now }
    private val store = memory.conversations
    private val retention = memory.retention

    @After
    fun close() {
        memory.close()
    }

    private fun daysAgo(days: Long) = now - TimeUnit.DAYS.toMillis(days)

    private suspend fun titles() = store.conversations().first().map { it.title }

    @Test
    fun keepsEverythingUntilTheUserPicksAPeriod() = runTest {
        store.startConversation("old", daysAgo(365))
        assertEquals(Retention.FOREVER, retention.period.value)
        assertEquals(0, retention.prune())
        assertEquals(listOf("old"), titles())
    }

    @Test
    fun prunesByTheLastMessageNotTheStart() = runTest {
        store.startConversation("year", daysAgo(365))
        store.startConversation("two months", daysAgo(60))
        val revived = store.startConversation("revived", daysAgo(200))
        store.append(revived, StoredMessage(MessageKind.USER, "again", daysAgo(1)))
        retention.set(Retention.THREE_MONTHS)
        assertEquals(1, retention.prune())
        assertEquals(setOf("two months", "revived"), titles().toSet())
        retention.set(Retention.THIRTY_DAYS)
        assertEquals(1, retention.prune())
        assertEquals(listOf("revived"), titles())
    }

    @Test
    fun theChoiceIsKeptAndEverythingCanBeDeleted() = runTest {
        retention.set(Retention.THIRTY_DAYS)
        val reopened = MemoryEngine.inMemory(context)
        assertEquals(Retention.THIRTY_DAYS, reopened.retention.period.value)
        reopened.close()
        store.startConversation("a", now)
        store.startConversation("b", now)
        assertEquals(2, retention.count.first())
        assertEquals(2, retention.deleteEverything())
        assertEquals(emptyList<String>(), titles())
    }
}
