// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.context.ContextSource
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ProvenanceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val now = 30 * DAY
    private val provenance = Provenance(context) { now }

    private fun at(timestamp: Long) =
        ContextItem(
            "1",
            "message",
            "Sam",
            "Call me on 555 0199",
            ContextSource("org.prauga.messages", "Messages"),
            timestamp,
        )

    @Test
    fun saysWhichAppAndHowLongAgo() {
        assertEquals("Messages, just now", provenance.of(at(now - 20_000)))
        assertEquals("Messages, 1 min ago", provenance.of(at(now - 61_000)))
        assertEquals("Messages, 2 h ago", provenance.of(at(now - 2 * HOUR - 5_000)))
        assertEquals("Messages, 1 day ago", provenance.of(at(now - DAY)))
        assertEquals("Messages, 12 days ago", provenance.of(at(now - 12 * DAY)))
    }

    @Test
    fun anUnknownOrFutureTimeShowsOnlyTheApp() {
        assertEquals("Messages", provenance.of(at(0)))
        assertEquals("Messages", provenance.of(at(now + HOUR)))
    }

    private companion object {
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
    }
}
