// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.random.Random
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.capabilities.commands.CapabilityCommands
import org.prauga.assistant.capabilities.commands.ContactDirectory
import org.prauga.assistant.intent.FollowUps
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.PlatformGate
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.platform.android.DeviceHandlers
import org.prauga.assistant.understanding.Lexicon
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Whatever is typed, said or shared reaches the lexicon's rules, so random text in every script,
 * from fixed seeds, must be understood or not without a crash and well within the speed budget.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UtteranceFuzzTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val lexicon = Lexicon.english()
    private val now = ZonedDateTime.of(2026, 11, 24, 10, 15, 0, 0, ZoneOffset.UTC)
    private val gate =
        object : PlatformGate {
            override val sdkInt = 35

            override fun isGranted(permission: String) = true
        }
    private val engine =
        IntentEngine(
            DeviceHandlers.create(context, lexicon, calendar = { _, _ -> emptyList() }) +
                CapabilityCommands.create(
                    context,
                    lexicon,
                    { now },
                    ContactDirectory { emptyList() },
                ),
            gate,
            Utterance.Fillers.of(lexicon),
            followUps = FollowUps.of(lexicon),
        )
    private val words = lexicon.cardIds.flatMap { it.split('.') } + COMMON

    @Test
    fun randomRequestsResolveQuickly() {
        val random = Random(SEED)
        repeat(WARM_UP) { engine.resolve(random.request()) }
        var slowest = 0L
        repeat(REQUESTS) {
            val request = random.request()
            val started = System.nanoTime()
            engine.resolve(request)
            Utterance(request, Utterance.Fillers.of(lexicon)).normalized
            slowest = maxOf(slowest, System.nanoTime() - started)
        }
        assertTrue("slowest request took ${slowest / NANOS_PER_MILLI} ms", slowest < BUDGET_NANOS)
    }

    @Test
    fun hugeRequestsResolveQuickly() {
        val random = Random(SEED)
        repeat(HUGE) {
            val request =
                when (it % 3) {
                    0 -> random.text(LONG)
                    1 -> List(LONG / 6) { words.random(random) }.joinToString(" ")
                    else -> "set a timer for " + "9".repeat(LONG)
                }
            val started = System.nanoTime()
            engine.resolve(request)
            assertTrue(System.nanoTime() - started < HUGE_BUDGET_NANOS)
        }
    }

    /** Real words mixed with noise, so rules get far enough to try their groups. */
    private fun Random.request(): String =
        List(nextInt(1, 10)) {
                when (nextInt(3)) {
                    0 -> words.random(this)
                    1 -> nextInt(-100, 10_000).toString()
                    else -> text(12)
                }
            }
            .joinToString(" ")

    private fun Random.text(max: Int): String = buildString {
        repeat(nextInt(max + 1)) {
            val point =
                when (nextInt(6)) {
                    0 -> nextInt(0x20, 0x7F)
                    1 -> nextInt(0x0600, 0x0700)
                    2 -> nextInt(0x4E00, 0x9FFF)
                    3 -> nextInt(0x0300, 0x0370)
                    4 -> nextInt(0xD800, 0xE000)
                    else -> nextInt(0x1F300, 0x1FAFF)
                }
            appendCodePoint(point)
        }
    }

    private companion object {
        const val SEED = 0x5EED_0004L
        const val WARM_UP = 200
        const val REQUESTS = 3_000
        const val HUGE = 30
        const val LONG = 4_000
        const val NANOS_PER_MILLI = 1_000_000L

        /** Far above the phone's budget: the JVM in tests is slower, and this catches runaways. */
        const val BUDGET_NANOS = 250_000_000L
        const val HUGE_BUDGET_NANOS = 2_000_000_000L
        val COMMON =
            listOf(
                "set",
                "a",
                "timer",
                "for",
                "minutes",
                "call",
                "text",
                "open",
                "turn",
                "on",
                "off",
                "what",
                "is",
                "the",
                "time",
                "in",
                "remind",
                "me",
                "to",
                "tomorrow",
                "at",
                "pm",
                "convert",
                "km",
                "to",
                "miles",
                "plus",
                "times",
                "battery",
                "and",
            )
    }
}
