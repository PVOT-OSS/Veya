// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Apps choose the metadata Veya stores, so any of it, from fixed seeds, must come back as given.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MetadataCodecFuzzTest {
    @Test
    fun anyMetadataComesBackAsStored() {
        val random = Random(SEED)
        repeat(MAPS) {
            val metadata = List(random.nextInt(ENTRIES)) { random.text() to random.text() }.toMap()
            assertEquals(metadata, MetadataCodec.decode(MetadataCodec.encode(metadata)))
        }
    }

    @Test
    fun damagedTextDecodesToSomethingOrNothing() {
        val random = Random(SEED)
        repeat(MAPS) {
            val stored =
                MetadataCodec.encode(mapOf(random.text() to random.text(), "k" to random.text()))
            val cut = stored.take(random.nextInt(stored.length + 1))
            MetadataCodec.decode(cut)
            MetadataCodec.decode(random.text())
            MetadataCodec.decode("{" + random.text() + "}")
        }
    }

    private fun Random.text(): String = buildString {
        repeat(nextInt(MAX_CHARS)) {
            val point =
                when (nextInt(5)) {
                    0 -> nextInt(0x20, 0x7F)
                    1 -> "{}[]\":,\\/\n\t\u0000".random(this@text).code
                    2 -> nextInt(0x80, 0xD800)
                    3 -> nextInt(0xE000, 0x10000)
                    else -> nextInt(0x10000, 0x110000)
                }
            appendCodePoint(point)
        }
    }

    private companion object {
        const val SEED = 0x5EED_0003L
        const val MAPS = 2_000
        const val ENTRIES = 20
        const val MAX_CHARS = 60
    }
}
