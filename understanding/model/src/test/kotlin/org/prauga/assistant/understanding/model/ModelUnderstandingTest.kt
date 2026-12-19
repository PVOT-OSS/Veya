// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.intent.Verdict

class ModelUnderstandingTest {
    private val tokenizerJson = resource("tokenizer.json")
    private val tokenizer = WordPiece.fromJson(tokenizerJson)

    /** Returns the vector and slot tags it is told to; counts the cards it embeds. */
    private class FakeEncoder(override val dimension: Int = DIMENSION) : Encoder {
        override val requestLength = 64
        override val cardLength = 128
        override val tags = TAGS.size
        var request = FloatArray(dimension)
        val requests = ArrayDeque<FloatArray>()
        var tagAt: (Int) -> Int = { 0 }
        var writes = 0f
        val cards = ArrayDeque<FloatArray>()
        var embeddedCards = 0

        override fun encodeRequest(
            ids: IntArray,
            mask: IntArray,
            embedding: FloatArray,
            slotLogits: FloatArray,
        ): Float {
            (requests.removeFirstOrNull() ?: request).copyInto(embedding)
            slotLogits.fill(0f)
            for (i in 0 until requestLength) slotLogits[i * tags + tagAt(i)] = 1f
            return writes
        }

        override fun encodeAction(ids: IntArray, mask: IntArray, embedding: FloatArray) {
            embeddedCards++
            cards.removeFirst().copyInto(embedding)
        }

        override fun close() = Unit
    }

    private fun model(
        encoder: FakeEncoder,
        threshold: Float = 0.6f,
        margin: Float = 0.1f,
        none: Float = 0.5f,
        contract: String = "0.4",
    ): ModelUnderstanding {
        val labels =
            """
            {"contract": "$contract", "tags": [${TAGS.joinToString { "\"$it\"" }}],
             "needs_writer_threshold": 0.5,
             "calibration": {"temperature": 0.05, "none_score": $none,
                             "abstain_threshold": $threshold, "clarify_margin": $margin}}
            """
        val actions =
            BUILT_IN.joinToString(",", "[", "]") { (id, slots, vector) ->
                val slotList = slots.joinToString(",") { "{\"name\": \"$it\", \"kind\": \"x\"}" }
                "{\"action\": \"$id\", \"slots\": [$slotList], \"embedding\": " +
                    vector.joinToString(",", "[", "]") +
                    "}"
            }
        return ModelUnderstanding.load(tokenizerJson, labels, actions, encoder, VERSION)
    }

    private fun correction(
        intentId: String,
        vector: FloatArray,
        picks: Int = 1,
        version: String = VERSION,
        fixed: Map<String, String> = emptyMap(),
    ) = Correction("learned", intentId, fixed, picks, 0L, version, vector)

    private val confirming = CorrectionMemory(setOf("compose.message"))

    /** Tags the tokens of [span] in [text] as one span of [slot]. */
    private fun tag(encoder: FakeEncoder, text: String, span: String, slot: String) {
        val encoding = Encoding(64)
        tokenizer.encode(Utterance(text).normalized, encoding)
        val from = Utterance(text).normalized.indexOf(span.lowercase())
        val first = (0 until encoding.size).first { encoding.starts[it] == from }
        val b = TAGS.indexOf("B-$slot")
        encoder.tagAt = { i ->
            when {
                i == first -> b
                i > first && i < encoding.size - 1 && encoding.ends[i] <= from + span.length ->
                    b + 1
                else -> 0
            }
        }
    }

    @Test
    fun aStrayPieceInsideAWordOpensNoSpan() {
        val encoder = FakeEncoder()
        encoder.request = vector(0)
        val text = "pls timer 10 min"
        val encoding = Encoding(64)
        tokenizer.encode(text, encoding)
        val begin = TAGS.indexOf("B-subject")
        val pieceOfPls = (1 until encoding.size).first { encoding.starts[it] == 2 }
        val ten = (1 until encoding.size).first { encoding.starts[it] == text.indexOf("10") }
        encoder.tagAt = { i ->
            when {
                i == pieceOfPls -> begin + 1
                i == ten -> begin
                i > ten && i < encoding.size - 1 -> begin
                else -> 0
            }
        }
        val verdict = model(encoder).understand(Utterance(text)) as Verdict.Act
        assertEquals(mapOf("subject" to "10 min"), verdict.entities)
    }

    @Test
    fun actsOnAClearWinnerWithTheSlotsItFound() {
        val encoder = FakeEncoder()
        encoder.request = vector(0)
        tag(encoder, "Pls timer 10 MIN", "10 MIN", "subject")
        val verdict = model(encoder).understand(Utterance("Pls timer 10 MIN")) as Verdict.Act
        assertEquals("command.timer", verdict.intentId)
        assertEquals(mapOf("subject" to "10 MIN"), verdict.entities)
        assertTrue(verdict.confidence > 0.99f)
    }

    @Test
    fun keepsOnlyTheSlotsOfThePickedAction() {
        val encoder = FakeEncoder()
        encoder.request = vector(1)
        tag(encoder, "battery for sam", "sam", "to")
        val verdict = model(encoder).understand(Utterance("battery for sam")) as Verdict.Act
        assertEquals("device.battery", verdict.intentId)
        assertEquals(emptyMap<String, String>(), verdict.entities)
    }

    @Test
    fun abstainsWhenNoneWins() {
        val encoder = FakeEncoder()
        encoder.request = vector(3)
        assertEquals(Verdict.Abstain, model(encoder).understand(Utterance("why is the sky blue")))
    }

    @Test
    fun givesTheWriterWhatNothingElseFits() {
        val encoder = FakeEncoder()
        encoder.request = vector(3)
        encoder.writes = 0.9f
        val verdict =
            model(encoder).understand(Utterance("Write me a poem about the sea")) as Verdict.Act
        assertEquals(ModelUnderstanding.WRITER_ACTION, verdict.intentId)
        assertEquals(
            mapOf(ModelUnderstanding.SUBJECT to "Write me a poem about the sea"),
            verdict.entities,
        )
    }

    @Test
    fun withoutAWriterAnOpenRequestAbstains() {
        val encoder = FakeEncoder()
        encoder.request = vector(3)
        encoder.writes = 0.9f
        val model = model(encoder)
        model.writerReady = { false }
        assertEquals(Verdict.Abstain, model.understand(Utterance("batry lvl pls")))
    }

    @Test
    fun anAdapterTurnsANearMissIntoAnActAsItsSpaceDecides() {
        val encoder = FakeEncoder()
        encoder.request = floatArrayOf(0f, 0.5f, 0f, 0.866f, 0f)
        val model = model(encoder)
        val utterance = Utterance("juice left")
        assertEquals(Verdict.Abstain, model.understand(utterance))
        val adapter = biasOnly(VERSION, "device.battery" to 1f)
        assertTrue(model.useAdapter(adapter))
        assertEquals("device.battery", (model.understand(utterance) as Verdict.Act).intentId)
        val space = model.space
        assertEquals(space.indexOf("device.battery"), space.decide(encoder.request, adapter))
        assertEquals(ActionSpace.NONE, space.decide(encoder.request, null))
        assertTrue(model.useAdapter(null))
        assertEquals(Verdict.Abstain, model.understand(utterance))
    }

    @Test
    fun refusesAnAdapterForAnotherRelease() {
        val encoder = FakeEncoder()
        encoder.request = floatArrayOf(0f, 0.5f, 0f, 0.866f, 0f)
        val model = model(encoder)
        assertFalse(model.useAdapter(biasOnly("v0", "device.battery" to 1f)))
        assertEquals(Verdict.Abstain, model.understand(Utterance("juice left")))
    }

    private fun biasOnly(version: String, vararg bias: Pair<String, Float>) =
        Adapter(
            version,
            DIMENSION,
            Adapter.RANK,
            FloatArray(DIMENSION * Adapter.RANK),
            FloatArray(DIMENSION * Adapter.RANK),
            bias.toMap(),
            0L,
            1,
        )

    @Test
    fun anOpenRequestReadsAsConversationWithOrWithoutAWriter() {
        val encoder = FakeEncoder()
        encoder.request = vector(3)
        encoder.writes = 0.9f
        val model = model(encoder)
        model.writerReady = { false }
        val utterance = Utterance("tell me how your day went")
        assertEquals(Verdict.Abstain, model.understand(utterance))
        assertTrue(model.converses(utterance))
        encoder.writes = 0.2f
        assertFalse(model.converses(Utterance("open the pod bay doors")))
        assertFalse(model.converses(Utterance("  ")))
    }

    @Test
    fun asksBeforeSendingOnTheModelsGuessAlone() {
        val encoder = FakeEncoder()
        encoder.request = vector(2)
        val verdict = model(encoder).understand(Utterance("msg sam")) as Verdict.Ask
        assertTrue(verdict.confirm)
        assertEquals(listOf("compose.message"), verdict.options.map { it.intentId })
    }

    @Test
    fun anActionBeatsTheWriter() {
        val encoder = FakeEncoder()
        encoder.request = vector(0)
        encoder.writes = 0.9f
        val verdict = model(encoder).understand(Utterance("timer 10 min")) as Verdict.Act
        assertEquals("command.timer", verdict.intentId)
    }

    @Test
    fun abstainsWhenTheBestIsBelowTheThresholdAndNothingIsClose() {
        val encoder = FakeEncoder()
        encoder.request = floatArrayOf(0.52f, 0.5f, 0f, 0f, 0f)
        assertEquals(Verdict.Abstain, model(encoder).understand(Utterance("battery timer")))
    }

    @Test
    fun asksWhenTheBestTwoAreClose() {
        val encoder = FakeEncoder()
        encoder.request = mix(0, 1)
        val verdict = model(encoder, threshold = 0.3f).understand(Utterance("battery timer"))
        assertEquals(
            listOf("command.timer", "device.battery"),
            (verdict as Verdict.Ask).options.map { it.intentId },
        )
    }

    @Test
    fun aTieIsAskedAboutWhenNeitherAloneClearsTheThreshold() {
        val encoder = FakeEncoder()
        encoder.request = mix(0, 1)
        val verdict = model(encoder, threshold = 0.6f).understand(Utterance("battery timer"))
        assertEquals(
            setOf("command.timer", "device.battery"),
            (verdict as Verdict.Ask).options.map { it.intentId }.toSet(),
        )
    }

    @Test
    fun twoCardsThatTieAreAskedAboutEvenWithoutAMargin() {
        val encoder = FakeEncoder()
        encoder.request = mix(0, 1)
        val verdict =
            model(encoder, threshold = 0.3f, margin = 0f).understand(Utterance("battery timer"))
        assertEquals(
            setOf("command.timer", "device.battery"),
            (verdict as Verdict.Ask).options.map { it.intentId }.toSet(),
        )
    }

    @Test
    fun neverOffersNothingAsAChoice() {
        val encoder = FakeEncoder()
        encoder.request = mix(0, 3)
        val verdict =
            model(encoder, threshold = 0.3f, none = 0.7f).understand(Utterance("timer or not"))
        assertEquals("command.timer", (verdict as Verdict.Act).intentId)
    }

    @Test
    fun appCardsAreEmbeddedOnceAndForgottenWhenGone() {
        val encoder = FakeEncoder()
        val model = model(encoder)
        val action =
            ModelAction(
                "app.action",
                setOf("subject"),
                mapOf("@app" to "org.notes", "@action" to "add"),
            )
        val card =
            AppCard(action, "action: add\nsays: Add a note\nslots: subject (text)\nexamples:")
        encoder.cards += vector(4)
        model.useAppCards(listOf(card))
        model.useAppCards(listOf(card))
        assertEquals(1, encoder.embeddedCards)
        assertEquals(BUILT_IN.size + 1, model.actionCount)
        encoder.request = vector(4)
        tag(encoder, "note buy milk", "buy milk", "subject")
        val asked = model.understand(Utterance("note buy milk")) as Verdict.Ask
        assertTrue("an app's action runs on the model's guess only once confirmed", asked.confirm)
        val verdict = asked.options.single()
        assertEquals("app.action", verdict.intentId)
        assertEquals(
            mapOf("@app" to "org.notes", "@action" to "add", "subject" to "buy milk"),
            verdict.entities,
        )
        model.useAppCards(emptyList())
        assertEquals(BUILT_IN.size, model.actionCount)
        assertEquals(Verdict.Abstain, model.understand(Utterance("note buy milk")))
    }

    @Test
    fun aRequestSaidAgainCloseByMeansAnActionTheFirstCameCloseTo() {
        val encoder = FakeEncoder()
        val model = model(encoder)
        val cards =
            listOf("light.on" to vector(3), "light.off" to vector(4)).map { (id, vector) ->
                encoder.cards += vector
                AppCard(ModelAction(id, emptySet()), "action: $id")
            }
        model.useAppCards(cards)
        fun rephrases(
            earlier: FloatArray,
            later: FloatArray,
            meant: String,
            guessed: String = "command.timer",
            words: Pair<String, String> = "juice left" to "battery",
        ): Boolean {
            encoder.requests.clear()
            encoder.requests += later
            encoder.requests += earlier
            return model.rephrases(Utterance(words.first), guessed, Utterance(words.second), meant)
        }
        assertTrue(rephrases(near(1), vector(1), "device.battery"))
        assertFalse(rephrases(vector(0), vector(1), "device.battery"))
        val spread = floatArrayOf(0.1f, 0.8f, 0.4f, 0.3f, 0.3f)
        assertTrue(rephrases(spread, spread, "device.battery"))
        assertFalse("four actions are closer", rephrases(spread, spread, "command.timer"))
        assertFalse("no card", rephrases(spread, spread, "app.unknown"))
        assertFalse(
            rephrases(
                vector(1),
                vector(1),
                "device.battery",
                words = "turn wifi on" to "turn wifi off",
            ),
        )
        assertTrue(rephrases(vector(4), vector(4), "light.off"))
        assertFalse(rephrases(vector(4), vector(4), "light.off", guessed = "light.on"))
    }

    @Test
    fun recallsWhatTheUserPickedForARequestThisClose() {
        val encoder = FakeEncoder()
        encoder.request = vector(3)
        val model = model(encoder)
        assertEquals(Verdict.Abstain, model.understand(Utterance("lamp please")))
        model.useCorrections(listOf(correction("device.battery", near(3))), confirming::asks)
        val verdict = model.understand(Utterance("lamp please")) as Verdict.Act
        assertEquals("device.battery", verdict.intentId)
        assertTrue(verdict.confidence >= CorrectionMemory.RECALL)
        encoder.request = vector(4)
        assertEquals(Verdict.Abstain, model.understand(Utterance("something else")))
    }

    @Test
    fun aCorrectionPickedOnceAsksWhenTheCardsClearlyPickAnother() {
        val encoder = FakeEncoder()
        encoder.request = floatArrayOf(0.6f, 0f, 0f, 0.8f, 0f)
        val model = model(encoder)
        assertEquals("command.timer", (model.understand(Utterance("lamp")) as Verdict.Act).intentId)
        model.useCorrections(
            listOf(correction("device.battery", encoder.request)),
            confirming::asks,
        )
        val ask = model.understand(Utterance("lamp")) as Verdict.Ask
        assertTrue(ask.confirm)
        assertEquals(listOf("device.battery", "command.timer"), ask.options.map { it.intentId })
        model.useCorrections(
            listOf(
                correction(
                    "device.battery",
                    encoder.request,
                    picks = CorrectionMemory.CONFIRMED,
                ),
            ),
            confirming::asks,
        )
        assertEquals(
            "device.battery",
            (model.understand(Utterance("lamp")) as Verdict.Act).intentId,
        )
    }

    @Test
    fun aCorrectionIsNeverRecalledForItsOpposite() {
        val encoder = FakeEncoder()
        encoder.request = vector(3)
        val model = model(encoder)
        model.useCorrections(
            listOf(
                Correction("lamp on", "device.battery", emptyMap(), 1, 0L, VERSION, near(3)),
            ),
            confirming::asks,
        )
        assertEquals(
            "device.battery",
            (model.understand(Utterance("lamp on please")) as Verdict.Act).intentId,
        )
        assertEquals(Verdict.Abstain, model.understand(Utterance("lamp off please")))
    }

    @Test
    fun aRecalledActionReadsItsDetailsFromTheNewRequest() {
        val encoder = FakeEncoder()
        encoder.request = vector(3)
        tag(encoder, "countdown 3 min", "3 min", "subject")
        val model = model(encoder)
        model.useCorrections(listOf(correction("command.timer", vector(3))), confirming::asks)
        val verdict = model.understand(Utterance("countdown 3 min")) as Verdict.Act
        assertEquals("command.timer", verdict.intentId)
        assertEquals(mapOf("subject" to "3 min"), verdict.entities)
    }

    @Test
    fun aLearnedActionThatSendsAsksFirstUntilConfirmed() {
        val encoder = FakeEncoder()
        encoder.request = mix(3, 0)
        val model = model(encoder, threshold = 0.3f, none = 0.3f)
        model.useCorrections(listOf(correction("compose.message", mix(3, 0))), confirming::asks)
        val ask = model.understand(Utterance("tell them")) as Verdict.Ask
        assertTrue(ask.confirm)
        assertEquals(listOf("compose.message", "command.timer"), ask.options.map { it.intentId })
        model.useCorrections(
            listOf(correction("compose.message", mix(3, 0), picks = CorrectionMemory.CONFIRMED)),
            confirming::asks,
        )
        assertEquals(
            "compose.message",
            (model.understand(Utterance("tell them")) as Verdict.Act).intentId,
        )
    }

    @Test
    fun anotherModelsVectorsAreNeverCompared() {
        val encoder = FakeEncoder()
        encoder.request = vector(3)
        val model = model(encoder)
        model.useCorrections(
            listOf(correction("device.battery", vector(3), version = "older")),
            confirming::asks,
        )
        assertEquals(Verdict.Abstain, model.understand(Utterance("lamp please")))
    }

    @Test
    fun embedsARequestToRemember() {
        val encoder = FakeEncoder()
        encoder.request = vector(2)
        val model = model(encoder)
        assertEquals(vector(2).toList(), model.embed(Utterance("Hi there"))?.toList())
        assertEquals(null, model.embed(Utterance("  ")))
        assertEquals(VERSION, model.version)
    }

    @Test
    fun aRequestThatAbstainsAllocatesNothingWithCorrectionsToCompare() {
        val encoder = FakeEncoder()
        encoder.request = vector(3)
        val model = model(encoder)
        model.useCorrections(
            List(CorrectionMemory.CAPACITY) { correction("device.battery", mix(it % 3, 4)) },
            confirming::asks,
        )
        val utterance = Utterance("why is the sky blue")
        repeat(WARM_UP) { model.understand(utterance) }
        val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
        val thread = Thread.currentThread().threadId()
        val before = threads.getThreadAllocatedBytes(thread)
        repeat(RUNS) { model.understand(utterance) }
        val bytes = threads.getThreadAllocatedBytes(thread) - before
        assertTrue("$bytes bytes for $RUNS requests", bytes < RUNS)
    }

    @Test(expected = IllegalArgumentException::class)
    fun refusesAnotherContract() {
        model(FakeEncoder(), contract = "9.0")
    }

    @Test
    fun aRequestThatAbstainsAllocatesNothing() {
        val encoder = FakeEncoder()
        encoder.request = vector(3)
        val model = model(encoder)
        val utterance = Utterance("why is the sky blue")
        repeat(WARM_UP) { model.understand(utterance) }
        val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
        val thread = Thread.currentThread().threadId()
        val before = threads.getThreadAllocatedBytes(thread)
        repeat(RUNS) { model.understand(utterance) }
        val bytes = threads.getThreadAllocatedBytes(thread) - before
        assertTrue("$bytes bytes for $RUNS requests", bytes < RUNS)
    }

    private fun vector(axis: Int) = FloatArray(DIMENSION).also { it[axis] = 1f }

    private fun mix(a: Int, b: Int) =
        FloatArray(DIMENSION).also {
            it[a] = HALF
            it[b] = HALF
        }

    /** Close to [axis], but not on it. */
    private fun near(axis: Int) =
        FloatArray(DIMENSION).also {
            it[axis] = NEAR
            it[(axis + 1) % DIMENSION] = 0.3f
        }

    private fun resource(name: String): String =
        requireNotNull(ModelUnderstandingTest::class.java.getResource(name)) { "Missing $name" }
            .readText()

    private companion object {
        const val DIMENSION = 5
        const val HALF = 0.7071f
        const val NEAR = 0.954f
        const val VERSION = "v1"
        const val WARM_UP = 2_000
        const val RUNS = 10_000
        val TAGS = listOf("O", "B-subject", "I-subject", "B-to", "I-to")
        val BUILT_IN =
            listOf(
                Triple("command.timer", listOf("subject"), floatArrayOf(1f, 0f, 0f, 0f, 0f)),
                Triple("device.battery", emptyList(), floatArrayOf(0f, 1f, 0f, 0f, 0f)),
                Triple("compose.message", listOf("to", "body"), floatArrayOf(0f, 0f, 1f, 0f, 0f)),
            )
    }
}
