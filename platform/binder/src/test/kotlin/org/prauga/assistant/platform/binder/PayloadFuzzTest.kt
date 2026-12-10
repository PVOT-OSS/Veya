// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.os.Parcel
import android.os.Parcelable
import android.os.RemoteException
import kotlin.random.Random
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.context.ContextSource
import org.prauga.assistant.sdk.protocol.ActionParcel
import org.prauga.assistant.sdk.protocol.ContextItemParcel
import org.prauga.assistant.sdk.protocol.ContextTypeParcel
import org.prauga.assistant.sdk.protocol.Protocol
import org.prauga.assistant.sdk.protocol.SignalParcel
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Any app Veya talks to can send it anything, so random payloads, from fixed seeds, must be read
 * within the protocol's limits or refused as a [RemoteException], never crash Veya.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PayloadFuzzTest {
    private val source = ContextSource("org.example", "Example")

    @Test
    fun randomBytesAreReadOrRefused() {
        val random = Random(SEED)
        repeat(PARCELS) {
            val parcel = randomParcel(random)
            try {
                when (it % 4) {
                    0 -> read(parcel, ContextItemParcel.CREATOR)?.let(::checkItem)
                    1 -> read(parcel, ContextTypeParcel.CREATOR)?.let(::checkType)
                    2 -> read(parcel, ActionParcel.CREATOR)?.let(::checkAction)
                    else -> read(parcel, SignalParcel.CREATOR)
                }
            } finally {
                parcel.recycle()
            }
        }
    }

    @Test
    fun randomWellFormedPayloadsStayWithinTheLimits() {
        val random = Random(SEED)
        repeat(PAYLOADS) {
            val entries = random.nextInt(METADATA)
            checkItem(
                ContextItemParcel(
                    random.text(),
                    random.text(),
                    random.text(LONG),
                    random.text(LONG),
                    random.nextLong(),
                    random.nextLong(),
                    random.nextInt(),
                    random.holes(entries),
                    random.holes(entries),
                ),
            )
            val flags = random.nextInt(Protocol.MAX_FLAGS * 2)
            checkType(
                ContextTypeParcel(
                    random.text(),
                    random.text(),
                    random.holes(random.nextInt(Protocol.MAX_SYNONYMS * 2)),
                    Array(flags) { random.text() },
                    Array(flags) { random.holes(random.nextInt(Protocol.MAX_SYNONYMS)) },
                ),
            )
            val slots = random.nextInt(Protocol.MAX_SLOTS * 2)
            checkAction(
                ActionParcel(
                    if (random.nextBoolean()) "a." + random.word() else random.text(),
                    random.text(),
                    random.text(LONG),
                    Array(slots) { if (random.nextBoolean()) random.word() else random.text() },
                    Array(slots) { random.text() },
                    Array(random.nextInt(Protocol.MAX_EXAMPLES * 2)) { random.example() },
                ),
            )
        }
    }

    private fun <T> read(parcel: Parcel, creator: Parcelable.Creator<T>): T? =
        try {
            remoteCall { creator.createFromParcel(parcel) }
        } catch (e: RemoteException) {
            assertNotNull(e.cause)
            null
        }

    private fun checkItem(parcel: ContextItemParcel) {
        val item = parcel.toContextItem(source)
        assertTrue(item.id.length <= Protocol.MAX_ID_CHARS)
        assertTrue(item.title.length <= Protocol.MAX_TITLE_CHARS)
        assertTrue(item.content.length <= Protocol.MAX_CONTENT_CHARS)
        assertTrue(item.metadata.size <= Protocol.MAX_METADATA_ENTRIES)
        parcel.toDonation()
    }

    private fun checkType(parcel: ContextTypeParcel) {
        val info = parcel.toTypeInfo() ?: return
        assertTrue(info.id.length <= Protocol.MAX_TYPE_CHARS)
        assertTrue(info.synonyms.size <= Protocol.MAX_SYNONYMS)
        assertTrue(info.flags.size <= Protocol.MAX_FLAGS)
        assertTrue(info.synonyms.all { it.length <= Protocol.MAX_WORD_CHARS })
    }

    private fun checkAction(parcel: ActionParcel) {
        val action = parcel.toAppAction() ?: return
        assertTrue(action.id.length <= Protocol.MAX_ACTION_ID_CHARS)
        assertTrue(action.name.length <= Protocol.MAX_ACTION_NAME_CHARS)
        assertTrue(action.slots.size <= Protocol.MAX_SLOTS)
        assertTrue(action.examples.size in Protocol.MIN_EXAMPLES..Protocol.MAX_EXAMPLES)
        action.card
    }

    private fun randomParcel(random: Random): Parcel {
        val parcel = Parcel.obtain()
        repeat(random.nextInt(FIELDS)) {
            when (random.nextInt(5)) {
                0 -> parcel.writeInt(random.nextInt())
                1 -> parcel.writeInt(random.nextInt(-2, SMALL))
                2 -> parcel.writeString(random.text())
                3 -> parcel.writeLong(random.nextLong())
                else -> parcel.writeStringArray(random.holes(random.nextInt(SMALL)))
            }
        }
        parcel.setDataPosition(0)
        return parcel
    }

    private fun Random.word(): String =
        List(nextInt(1, 12)) { ('a'..'z').random(this) }.joinToString("")

    private fun Random.example(): String =
        when (nextInt(3)) {
            0 -> "do {${word()}} now"
            1 -> word() + " " + word() + " " + word()
            else -> text()
        }

    /** A string array as a parcel can hand it over: with nulls Kotlin's type doesn't admit. */
    @Suppress("UNCHECKED_CAST")
    private fun Random.holes(size: Int): Array<String> =
        arrayOfNulls<String>(size).also { array ->
            for (i in array.indices) if (nextInt(4) != 0) array[i] = text()
        } as Array<String>

    private fun Random.text(max: Int = SHORT): String = buildString {
        repeat(nextInt(max + 1)) {
            val point =
                when (nextInt(5)) {
                    0 -> nextInt(0x20, 0x7F)
                    1 -> "{}|\n\r\t ._-".random(this@text).code
                    2 -> nextInt(0x80, 0xD800)
                    3 -> nextInt(0xD800, 0xE000)
                    else -> nextInt(0x10000, 0x110000)
                }
            appendCodePoint(point)
        }
    }

    private companion object {
        const val SEED = 0x5EED_0002L
        const val PARCELS = 4_000
        const val PAYLOADS = 1_000
        const val FIELDS = 24
        const val SMALL = 12
        const val SHORT = 80
        const val LONG = 5_000
        const val METADATA = 40
    }
}
