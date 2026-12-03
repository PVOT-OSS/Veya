// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.context

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ValueResolverTest {
    private val messages = ContextSource("org.prauga.messages", "Messages")
    private val signal = ContextSource("org.example.chat", "Chat")
    private val calendar = ContextSource("org.example.calendar", "Calendar")
    private val contacts = ContextSource("com.android.contacts", "Contacts")

    private fun <T> used(choice: ValueChoice<T>): ValueCandidate<T> =
        (choice as ValueChoice.Use).candidate

    private fun <T> asked(choice: ValueChoice<T>): List<T> =
        (choice as ValueChoice.Ask).candidates.map { it.value }

    @Test
    fun nothingAndOneAreEasy() {
        assertEquals(ValueChoice.None, ValueResolver.resolve(emptyList<ValueCandidate<String>>()))
        val only = ValueCandidate("+15550100", "phone", contacts)
        assertEquals(only, used(ValueResolver.resolve(listOf(only))))
    }

    @Test
    fun aNumberCorrectedLaterInTheThreadWins() {
        val old = ValueCandidate("+15550101", "phone", messages, timestamp = 1_000)
        val corrected = ValueCandidate("+15550199", "phone", messages, timestamp = 5_000)
        val chatter = ValueCandidate("+15550101", "phone", messages, timestamp = 900)
        assertEquals(corrected, used(ValueResolver.resolve(listOf(old, chatter, corrected))))
    }

    @Test
    fun aMeetingMovedInChatBeatsTheOlderCalendarTime() {
        val booked = ValueCandidate("15:00", "meeting time", calendar, timestamp = 10_000)
        val moved = ValueCandidate("16:30", "meeting time", signal, timestamp = 20_000)
        val choice = used(ValueResolver.resolve(listOf(booked, moved)))
        assertEquals("16:30", choice.value)
        assertEquals(signal, choice.source)
    }

    @Test
    fun twoContactsInTheSameTradeAreAskedAbout() {
        val dave = ValueCandidate("Dave (plumber)", "Dave", contacts, key = "dave")
        val raj = ValueCandidate("Raj (plumber)", "Raj", contacts, key = "raj")
        assertEquals(
            listOf("Dave (plumber)", "Raj (plumber)"),
            asked(ValueResolver.resolve(listOf(dave, raj))),
        )
    }

    @Test
    fun theSameValueFromTwoAppsCountsOnceAndCitesTheNewest() {
        val inMessages = ValueCandidate("+1 555 0100", "phone", messages, 1_000, key = "5550100")
        val inChat = ValueCandidate("5550100", "phone", signal, 3_000, key = "5550100")
        val choice = used(ValueResolver.resolve(listOf(inMessages, inChat)))
        assertEquals(signal, choice.source)
    }

    @Test
    fun aMarkedValueBeatsUnmarkedOnes() {
        val home = ValueCandidate("+15550101", "home", contacts)
        val primary = ValueCandidate("+15550102", "work", contacts, rank = 2)
        val mobile = ValueCandidate("+15550103", "mobile", contacts, rank = 1)
        assertEquals(primary, used(ValueResolver.resolve(listOf(home, primary, mobile))))
        assertEquals(mobile, used(ValueResolver.resolve(listOf(home, mobile))))
    }

    @Test
    fun equallyGoodValuesAreAllOfferedNewestFirst() {
        val a = ValueCandidate("+15550101", "mobile", contacts, rank = 1)
        val b = ValueCandidate("+15550102", "mobile", contacts, rank = 1)
        assertEquals(listOf("+15550101", "+15550102"), asked(ValueResolver.resolve(listOf(a, b))))
        val older = ValueCandidate("Lunch?", "Sam Lee", messages, timestamp = 1_000)
        val newer = ValueCandidate("On my way", "Sam Park", signal, timestamp = 2_000)
        assertEquals(
            listOf("On my way", "Lunch?"),
            asked(ValueResolver.resolve(listOf(older, newer))),
        )
    }

    @Test
    fun twoValuesStatedAtTheSameMomentAreAskedAbout() {
        val a = ValueCandidate("15:00", "meeting time", calendar, timestamp = 7_000)
        val b = ValueCandidate("16:00", "meeting time", signal, timestamp = 7_000)
        assertEquals(2, asked(ValueResolver.resolve(listOf(a, b))).size)
    }

    @Test
    fun aValueWithoutATimeIsNotSupersededByGuesswork() {
        val saved = ValueCandidate("+15550101", "phone", contacts)
        val texted = ValueCandidate("+15550199", "phone", messages, timestamp = 9_000)
        assertEquals(2, asked(ValueResolver.resolve(listOf(saved, texted))).size)
    }

    @Test
    fun agesUseTheLargestWholeUnit() {
        val now = 10L * 24 * 3_600_000
        assertNull(ValueAge.of(null, now))
        assertNull(ValueAge.of(0, now))
        assertNull(ValueAge.of(now + 1, now))
        assertEquals(ValueAge(0, ValueAge.Scale.NOW), ValueAge.of(now - 59_000, now))
        assertEquals(ValueAge(5, ValueAge.Scale.MINUTES), ValueAge.of(now - 5 * 60_000, now))
        assertEquals(ValueAge(2, ValueAge.Scale.HOURS), ValueAge.of(now - 150 * 60_000, now))
        assertEquals(ValueAge(3, ValueAge.Scale.DAYS), ValueAge.of(now - 3 * 86_400_000, now))
    }
}
