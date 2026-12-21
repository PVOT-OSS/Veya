// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdapterFileTest {
    private val file = File(Files.createTempDirectory("adapter").toFile(), "adapter")

    private fun adapter(learnedAt: Long) =
        Adapter(
            "v1",
            4,
            2,
            FloatArray(8) { it * 0.5f },
            FloatArray(8) { -it * 0.25f },
            mapOf(
                "time.now" to 0.01f,
                Adapter.key("app.action", mapOf("@app" to "org.notes")) to -0.02f,
            ),
            learnedAt,
            30,
        )

    @Test
    fun readsBackWhatItWrote() {
        val store = AdapterFile(file)
        store.write(adapter(5L))
        val read = requireNotNull(store.read())
        assertEquals("v1", read.version)
        assertEquals(5L, read.learnedAt)
        assertEquals(30, read.examples)
        assertArrayEquals(adapter(5L).down, read.down, 0f)
        assertArrayEquals(adapter(5L).up, read.up, 0f)
        assertEquals(adapter(5L).bias, read.bias)
    }

    @Test
    fun keepsTheAdapterItReplacedToRollBackTo() {
        val store = AdapterFile(file)
        store.write(adapter(1L))
        store.write(adapter(2L))
        assertEquals(2L, store.read()?.learnedAt)
        assertTrue(store.rollBack())
        assertEquals(1L, store.read()?.learnedAt)
        assertFalse(store.rollBack())
    }

    @Test
    fun aDamagedAdapterFallsBackToThePreviousOne() {
        val store = AdapterFile(file)
        store.write(adapter(1L))
        store.write(adapter(2L))
        file.writeBytes(byteArrayOf(1, 2, 3))
        assertEquals(1L, store.read()?.learnedAt)
    }

    @Test
    fun deleteRemovesEverything() {
        val store = AdapterFile(file)
        store.write(adapter(1L))
        store.write(adapter(2L))
        store.ran(9L, "0.2.6")
        assertEquals(9L, store.lastRun())
        store.delete()
        assertNull(store.read())
        assertEquals(0L, store.lastRun())
        assertEquals(emptyList<String>(), file.parentFile.list()?.toList())
    }

    @Test
    fun aRunKeepsItsReleaseUntilForgotten() {
        val store = AdapterFile(file)
        assertNull(store.lastRunRelease())
        store.ran(9L, "0.2.6")
        assertEquals("0.2.6", store.lastRunRelease())
        store.forgetRun()
        assertEquals(0L, store.lastRun())
        assertNull(store.lastRunRelease())
    }

    @Test
    fun aRunSavedBeforeReleasesWereKeepsItsTime() {
        File(file.path + ".last-run").writeBytes(ByteArray(Long.SIZE_BYTES).also { it[7] = 9 })
        val store = AdapterFile(file)
        assertEquals(9L, store.lastRun())
        assertNull(store.lastRunRelease())
    }
}
