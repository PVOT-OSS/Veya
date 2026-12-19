// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.intent.Verdict

class CorrectionMemoryTest {
    private var now = 0L
    private val memory = CorrectionMemory(setOf(CALL), capacity = 3, clock = { now++ })

    @Test
    fun learnsARequestAndRecallsItByItsText() {
        memory.learn("lamp on", TORCH, emptyMap())
        assertEquals(Verdict.Act(TORCH, 1f), memory.recall(Utterance("Lamp on!"), nearby = false))
        assertEquals(Verdict.Abstain, memory.recall(Utterance("lamp off"), nearby = false))
        assertEquals(1, memory.count.value)
    }

    @Test
    fun withoutAModelOneTypoStillCounts() {
        memory.learn("make the room brighter", TORCH, emptyMap())
        val typo = Utterance("make the room brigher")
        assertEquals(Verdict.Abstain, memory.recall(typo, nearby = false))
        assertEquals(Verdict.Act(TORCH, 1f), memory.recall(typo, nearby = true))
        assertEquals(
            Verdict.Abstain,
            memory.recall(Utterance("make the room darker"), nearby = true),
        )
    }

    @Test
    fun aShortRequestNeedsTheSameWords() {
        memory.learn("torch on", TORCH, emptyMap())
        assertEquals(Verdict.Abstain, memory.recall(Utterance("torch of"), nearby = true))
    }

    @Test
    fun keepsOnlyTheNewestAndDropsTheOldestFirst() {
        memory.learn("one", TORCH, emptyMap())
        memory.learn("two", TORCH, emptyMap())
        memory.learn("three", TORCH, emptyMap())
        memory.learn("four", TORCH, emptyMap())
        assertEquals(3, memory.count.value)
        assertEquals(listOf("two", "three", "four"), memory.all.map { it.text })
        assertEquals(Verdict.Abstain, memory.recall(Utterance("one"), nearby = false))
        memory.learn("two", TORCH, emptyMap())
        memory.learn("five", TORCH, emptyMap())
        assertEquals(listOf("four", "two", "five"), memory.all.map { it.text })
    }

    @Test
    fun theNewestCorrectionWins() {
        memory.learn("lamp", TORCH, emptyMap())
        memory.learn("lamp", BATTERY, emptyMap())
        assertEquals(listOf(BATTERY), memory.all.map { it.intentId })
        assertEquals(1, memory.all.single().picks)
    }

    @Test
    fun anActionThatCallsAsksUntilPickedTwice() {
        memory.learn("ring the shop", CALL, emptyMap())
        val once = memory.recall(Utterance("ring the shop"), nearby = false) as Verdict.Ask
        assertTrue(once.confirm)
        assertEquals(listOf(CALL), once.options.map { it.intentId })
        memory.learn("ring the shop", CALL, emptyMap())
        assertEquals(2, memory.all.single().picks)
        assertEquals(
            Verdict.Act(CALL, 1f),
            memory.recall(Utterance("ring the shop"), nearby = false),
        )
    }

    @Test
    fun aGuessCalledOffIsAskedAboutUntilPicked() {
        memory.learn("lamp", TORCH, emptyMap())
        memory.doubt("lamp", TORCH, emptyMap())
        val doubt = memory.all.single()
        assertTrue(doubt.doubted)
        assertTrue(memory.asks(doubt))
        val asked = memory.recall(Utterance("lamp"), nearby = false) as Verdict.Ask
        assertTrue(asked.confirm)
        assertEquals(listOf(TORCH), asked.options.map { it.intentId })
        memory.learn("lamp", TORCH, emptyMap())
        assertEquals(1, memory.all.single().picks)
        assertEquals(Verdict.Act(TORCH, 1f), memory.recall(Utterance("lamp"), nearby = false))
    }

    @Test
    fun theConfirmationListIsData() {
        val ids = CorrectionMemory.needsConfirmation()
        assertTrue(ids.containsAll(listOf("command.call", "compose.email", "app.action")))
        assertFalse(TORCH in ids)
        assertFalse(ids.any { it.startsWith("#") || it.isBlank() })
    }

    @Test
    fun keepsTheActionsOwnEntities() {
        val fixed = mapOf("@app" to "org.notes", "@action" to "add")
        memory.learn("jot it down", "app.action", fixed)
        assertEquals(
            Verdict.Act("app.action", 1f, fixed),
            memory.recall(Utterance("jot it down"), nearby = false),
        )
    }

    @Test
    fun aRequestTooCloseToAnotherIsTheSameRequest() {
        memory.learn("lamp", TORCH, emptyMap(), floatArrayOf(1f, 0f), VERSION)
        memory.learn("light", TORCH, emptyMap(), floatArrayOf(0.95f, 0.312f), VERSION)
        assertEquals(listOf("light"), memory.all.map { it.text })
        assertEquals(2, memory.all.single().picks)
        memory.learn("glow", TORCH, emptyMap(), floatArrayOf(0f, 1f), VERSION)
        assertEquals(2, memory.count.value)
    }

    @Test
    fun anOppositeRequestIsNeverTheSameRequest() {
        val guarded =
            CorrectionMemory(capacity = 3, clock = { now++ }, opposites = Opposites.load())
        guarded.learn("turn wifi on", WIFI_ON, emptyMap(), floatArrayOf(1f, 0f), VERSION)
        guarded.learn("turn wifi off", WIFI_OFF, emptyMap(), floatArrayOf(0.99f, 0.141f), VERSION)
        assertEquals(listOf(WIFI_ON, WIFI_OFF), guarded.all.map { it.intentId })
        assertEquals(1, guarded.all.last().picks)
    }

    @Test
    fun aTypoAwayFromAnOppositeIsNotRecalled() {
        val guarded =
            CorrectionMemory(capacity = 3, clock = { now++ }, opposites = Opposites.parse("on in"))
        guarded.learn("switch the lamp on", WIFI_ON, emptyMap())
        assertEquals(
            Verdict.Abstain,
            guarded.recall(Utterance("switch the lamp in"), nearby = true),
        )
        assertEquals(
            Verdict.Act(WIFI_ON, 1f),
            guarded.recall(Utterance("switch the lamp om"), nearby = true),
        )
    }

    @Test
    fun aNewModelDropsTheOldVectorsButKeepsTheWords() {
        memory.learn("lamp", TORCH, emptyMap(), floatArrayOf(1f, 0f), VERSION)
        memory.learn("glow", TORCH, emptyMap(), floatArrayOf(0f, 1f), "next")
        assertTrue(memory.keepVectorsOf("next"))
        assertNull(memory.all.first().vector)
        assertNull(memory.all.first().version)
        assertEquals("next", memory.all.last().version)
        assertFalse(memory.keepVectorsOf("next"))
        assertEquals(Verdict.Act(TORCH, 1f), memory.recall(Utterance("lamp"), false, unread = true))
        assertEquals(Verdict.Abstain, memory.recall(Utterance("glow"), false, unread = true))
    }

    @Test
    fun forgetsEverything() {
        memory.learn("lamp", TORCH, emptyMap())
        memory.forget()
        assertEquals(0, memory.count.value)
        assertEquals(Verdict.Abstain, memory.recall(Utterance("lamp"), nearby = true))
    }

    @Test
    fun forgetsOneCorrectionAndKeepsTheRest() {
        memory.learn("lamp", TORCH, emptyMap())
        memory.learn("juice left", BATTERY, emptyMap())
        assertTrue(memory.forget("lamp"))
        assertFalse(memory.forget("lamp"))
        assertEquals(listOf("juice left"), memory.corrections.value.map { it.text })
        assertEquals(1, memory.count.value)
        assertEquals(Verdict.Abstain, memory.recall(Utterance("lamp"), nearby = false))
        assertEquals(
            Verdict.Act(BATTERY, 1f),
            memory.recall(Utterance("juice left"), nearby = false),
        )
    }

    @Test
    fun oneEditApart() {
        assertTrue(CorrectionMemory.withinOneEdit("abc", "abc"))
        assertTrue(CorrectionMemory.withinOneEdit("abc", "abd"))
        assertTrue(CorrectionMemory.withinOneEdit("abc", "ac"))
        assertTrue(CorrectionMemory.withinOneEdit("ac", "abc"))
        assertFalse(CorrectionMemory.withinOneEdit("abc", "cba"))
        assertFalse(CorrectionMemory.withinOneEdit("abc", "a"))
    }

    @Test
    fun theFileKeepsWhatWasLearned() {
        val directory = Files.createTempDirectory("corrections").toFile()
        val file = CorrectionFile(File(directory, "corrections.bin"))
        assertEquals(emptyList<Correction>(), file.read())
        memory.learn("lamp", TORCH, mapOf("@app" to "org.lamp"), floatArrayOf(1f, 0f), VERSION)
        memory.learn("ring the shop", CALL, emptyMap())
        file.write(memory.all)
        val restored = CorrectionMemory(setOf(CALL), capacity = 1)
        restored.restore(file.read())
        val kept = restored.all.single()
        assertEquals("ring the shop", kept.text)
        assertNull(kept.vector)
        val again = file.read().first()
        assertEquals(mapOf("@app" to "org.lamp"), again.fixed)
        assertEquals(VERSION, again.version)
        assertEquals(listOf(1f, 0f), again.vector?.toList())
        File(directory, "corrections.bin").writeText("damaged")
        assertEquals(emptyList<Correction>(), file.read())
        file.write(emptyList())
        assertFalse(File(directory, "corrections.bin").exists())
        directory.deleteRecursively()
    }

    private companion object {
        const val TORCH = "device.torch.on"
        const val BATTERY = "device.battery"
        const val CALL = "command.call"
        const val WIFI_ON = "settings.wifi.on"
        const val WIFI_OFF = "settings.wifi.off"
        const val VERSION = "v1"
    }
}
