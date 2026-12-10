// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.context.ContextRead
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoomAccessLogTest {
    private var now = TimeUnit.DAYS.toMillis(100)
    private val memory =
        MemoryEngine.inMemory(ApplicationProvider.getApplicationContext<Context>()) { now }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val log = memory.accessLog(scope)

    @After
    fun close() {
        scope.cancel()
        memory.close()
    }

    @Test
    fun sumsWhatWasReadPerAppAndTypeAndForgetsAnApp() = runTest {
        log.record(
            listOf(
                ContextRead("org.prauga.messages", "Messages", "message", 3),
                ContextRead("org.prauga.notes", "Notes", "note", 1),
            ),
        )
        log.summary.first { it.size == 2 }
        now += 1_000
        log.record(listOf(ContextRead("org.prauga.messages", "Messages", "message", 2)))
        val summary = log.summary.first { rows -> rows.any { it.reads == 2 } }
        assertEquals(
            AccessSummary("org.prauga.messages", "Messages", "message", 5, 2, now),
            summary.first(),
        )
        log.forget("org.prauga.messages")
        assertEquals(listOf("org.prauga.notes"), log.summary.first().map { it.packageName })
    }

    @Test
    fun keepsThirtyDays() = runTest {
        log.record(listOf(ContextRead("org.prauga.notes", "Notes", "note", 1)))
        log.summary.first { it.isNotEmpty() }
        now += TimeUnit.DAYS.toMillis(RoomAccessLog.KEEP_DAYS) + 1
        assertEquals(1, log.prune())
        assertEquals(emptyList<AccessSummary>(), log.summary.first())
    }
}
