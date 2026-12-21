// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalLayerTest {
    private val world = SyntheticWorld()
    private val directory = Files.createTempDirectory("adapter").toFile()
    private val file = File(directory, "adapter")
    private var now = DAY

    private fun layer() = PersonalLayer(AdapterFile(file), { now })

    private fun corrections(count: Int, example: (Int) -> Example = { world.phrasing(it % 4) }) =
        List(count) { world.correction(example(it), "request $it", now - 1) }

    private fun refit(layer: PersonalLayer, corrections: List<Correction>) =
        layer.refit(world.space, SyntheticWorld.VERSION, corrections, world.golden, emptyMap())

    @Test
    fun learnsWhenItPassesItsExamAndSavesTheAdapter() {
        val layer = layer()
        val refit = refit(layer, corrections(40))
        assertTrue("$refit", refit is Refit.Learned)
        val exam = (refit as Refit.Learned).exam
        assertEquals(0, exam.abstainsLost)
        assertEquals(0, exam.commandsLost)
        assertTrue(exam.heldOutAfter > exam.heldOutBefore)
        assertNotNull(layer.current)
        assertEquals(Learning(now, refit.adapter.examples), layer.learning.value)
        assertNotNull(layer().restore(SyntheticWorld.VERSION))
    }

    @Test
    fun doesNothingWithoutEnoughNewExamples() {
        val layer = layer()
        assertEquals(Refit.NotDue, refit(layer, corrections(PersonalLayer.MIN_NEW - 1)))
        assertNull(layer.current)
        assertFalse(file.exists())
        assertEquals(0L, AdapterFile(file).lastRun())
    }

    @Test
    fun aGuessCalledOffTeachesNoPhrasing() {
        val layer = layer()
        val doubts =
            corrections(40).map {
                with(it) { Correction(text, intentId, fixed, 0, learnedAt, version, vector) }
            }
        assertEquals(0, layer.newExamples(doubts))
        assertEquals(Refit.NotDue, refit(layer, doubts))
        assertNull(layer.current)
    }

    @Test
    fun runsAtMostOnceANight() {
        val layer = layer()
        val first = corrections(40)
        refit(layer, first)
        now += PersonalLayer.MIN_INTERVAL / 2
        assertEquals(Refit.NotDue, refit(layer, first + corrections(40)))
        now += PersonalLayer.MIN_INTERVAL
        assertEquals(Refit.NotDue, refit(layer, first))
    }

    @Test
    fun rejectsAnAdapterTrainedOnPoisonAndKeepsTheLastGoodOne() {
        val layer = layer()
        val good = refit(layer, corrections(40))
        val kept = (good as Refit.Learned).adapter
        now += DAY
        val junk = world.golden.filter { it.target == null }
        val poison =
            corrections(60) { junk[it % junk.size].let { j -> Example(j.vector, world.keys[0]) } }
        val refit = refit(layer, poison)
        assertTrue("$refit", refit is Refit.Rejected)
        val exam = (refit as Refit.Rejected).exam
        assertTrue(exam.beatsCurrent)
        assertFalse(exam.keepsAbstaining)
        assertEquals(kept, layer.current)
        assertEquals(kept.learnedAt, layer().restore(SyntheticWorld.VERSION)?.learnedAt)
    }

    @Test
    fun confidentCommandsSurviveCorrectionsThatRelabelThem() {
        val layer = layer()
        val relabelled =
            corrections(60) {
                world.command(it % 4).let { c -> Example(c.vector, world.keys[(it + 1) % 4]) }
            }
        val refit = refit(layer, relabelled)
        val exam =
            when (refit) {
                is Refit.Learned -> refit.exam
                is Refit.Rejected -> refit.exam
                Refit.NotDue -> error("due")
            }
        assertEquals(0, exam.commandsLost)
    }

    @Test
    fun rejectsWithoutEnoughHeldOutCorrections() {
        val layer = layer()
        val taught =
            generateSequence(0) { it + 1 }
                .map { world.correction(world.phrasing(it % 4), "request $it", now - 1) }
                .filterNot(PersonalLayer::heldOut)
                .take(40)
                .toList()
        val refit = refit(layer, taught)
        assertTrue("$refit", refit is Refit.Rejected)
        assertFalse((refit as Refit.Rejected).exam.beatsCurrent)
        assertNull(layer.current)
        assertFalse(file.exists())
    }

    @Test
    fun forgetDeletesTheAdapter() {
        val layer = layer()
        refit(layer, corrections(40))
        assertTrue(file.exists())
        layer.forget()
        assertNull(layer.current)
        assertNull(layer.learning.value)
        assertEquals(emptyList<String>(), directory.list()?.toList())
        assertNull(layer().restore(SyntheticWorld.VERSION))
    }

    @Test
    fun aFailedRunOnAnotherModelDoesNotHoldBackTheNext() {
        val taught = corrections(40)
        val withoutHeldOut = taught.filterNot(PersonalLayer::heldOut)
        assertTrue(refit(layer(), withoutHeldOut) is Refit.Rejected)
        assertFalse(file.exists())
        assertNull(layer().restore(SyntheticWorld.VERSION))
        assertEquals(0, layer().newExamples(withoutHeldOut))
        val updated = layer()
        assertNull(updated.restore("another"))
        assertEquals(withoutHeldOut.size, updated.newExamples(withoutHeldOut))
    }

    @Test
    fun anAdapterForAnotherModelIsDropped() {
        refit(layer(), corrections(40))
        val layer = layer()
        assertNull(layer.restore("another"))
        assertFalse(file.exists())
        assertEquals(40, layer.newExamples(corrections(40)))
    }

    @Test
    fun theGoldenRequestsShipWithBothKinds() {
        val golden = PersonalLayer.goldenRequests()
        assertTrue(golden.count { it.second != null } >= 50)
        assertTrue(golden.count { it.second == null } >= 20)
        assertTrue(golden.all { (text, _) -> text.isNotBlank() && '\t' !in text })
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
