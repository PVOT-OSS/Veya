// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.prauga.assistant.context.ContextGrant
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.intent.Verdict
import org.prauga.assistant.platform.binder.AppAction
import org.prauga.assistant.platform.binder.AppActionHandler
import org.prauga.assistant.platform.binder.AppActions
import org.prauga.assistant.understanding.CardSlot
import org.prauga.assistant.understanding.model.AppCard
import org.prauga.assistant.understanding.model.CorrectionFile
import org.prauga.assistant.understanding.model.CorrectionMemory
import org.prauga.assistant.understanding.model.Encoder
import org.prauga.assistant.understanding.model.ModelAction
import org.prauga.assistant.understanding.model.ModelUnderstanding

class LoadedUnderstandingTest {
    private val note =
        AppAction(
            "add",
            "Add a note",
            "Adds a note",
            listOf(CardSlot("text", "text")),
            listOf("note milk"),
        )
    private val notes = AppActions("org.notes", "Notes", listOf(note))
    private val music = AppActions("org.music", "Music", listOf(note.copy(id = "play")))

    @Test
    fun abstainsWithoutAModel() = runTest {
        val none = LoadedUnderstanding(backgroundScope, { null }, flowOf(emptyList()))
        val broken =
            LoadedUnderstanding(
                backgroundScope,
                { throw IllegalArgumentException("bad") },
                flowOf(emptyList()),
            )
        testScheduler.runCurrent()
        assertEquals(Verdict.Abstain, none.understand(Utterance("pls timer 10 min")))
        assertEquals(Verdict.Abstain, broken.understand(Utterance("pls timer 10 min")))
    }

    @Test
    fun aModelThatCannotLoadNeverCrashesVeya() = runTest {
        val failing =
            listOf<() -> ModelUnderstanding?>(
                { throw IllegalStateException("no vocabulary") },
                { throw UnsatisfiedLinkError("no runtime") },
                { throw IOException("unreadable") },
            )
        val loaded = failing.map { LoadedUnderstanding(backgroundScope, it, flowOf(emptyList())) }
        testScheduler.runCurrent()
        loaded.forEach { assertEquals(Verdict.Abstain, it.understand(Utterance("battery pls"))) }
    }

    @Test
    fun aCardThatCannotBeEmbeddedLeavesTheModelWorking() = runTest {
        val encoder = OneActionEncoder(cardsFail = true)
        val card = AppCard(ModelAction(AppActionHandler.ID, emptySet()), "action: add")
        val understanding =
            LoadedUnderstanding(backgroundScope, { model(encoder) }, flowOf(listOf(card)))
        testScheduler.runCurrent()
        val verdict = understanding.understand(Utterance("battery pls")) as Verdict.Act
        assertEquals(BATTERY, verdict.intentId)
    }

    @Test
    fun aModelThatFailsIsPutAside() = runTest {
        val encoder = OneActionEncoder(requestsFail = true)
        val understanding =
            LoadedUnderstanding(backgroundScope, { model(encoder) }, flowOf(emptyList()))
        testScheduler.runCurrent()
        assertEquals(Verdict.Abstain, understanding.understand(Utterance("battery pls")))
        assertEquals(Verdict.Abstain, understanding.understand(Utterance("battery pls")))
        assertEquals(1, encoder.requests)
    }

    @Test
    fun withoutAModelACorrectionIsKnownByItsWordsAndKept() = runTest {
        val directory = Files.createTempDirectory("corrections").toFile()
        val file = CorrectionFile(File(directory, "corrections.bin"))
        val understanding =
            LoadedUnderstanding(
                backgroundScope,
                { null },
                flowOf(emptyList()),
                CorrectionMemory(),
                file,
            )
        testScheduler.runCurrent()
        understanding.learn(Utterance("make it brighter"), TORCH, emptyMap())
        testScheduler.runCurrent()
        assertEquals(1, understanding.learned.value)
        assertEquals(Verdict.Act(TORCH, 1f), understanding.understand(Utterance("make it brigter")))
        val restarted =
            LoadedUnderstanding(
                backgroundScope,
                { null },
                flowOf(emptyList()),
                CorrectionMemory(),
                file,
            )
        testScheduler.runCurrent()
        assertEquals(Verdict.Act(TORCH, 1f), restarted.understand(Utterance("make it brighter")))
        restarted.forget()
        testScheduler.runCurrent()
        assertEquals(0, restarted.learned.value)
        assertEquals(Verdict.Abstain, restarted.understand(Utterance("make it brighter")))
        assertEquals(emptyList<Any>(), file.read())
        directory.deleteRecursively()
    }

    @Test
    fun aNewModelDropsTheVectorsOfTheOldOne() = runTest {
        val directory = Files.createTempDirectory("corrections").toFile()
        val file = CorrectionFile(File(directory, "corrections.bin"))
        val old =
            LoadedUnderstanding(
                backgroundScope,
                { model(OneActionEncoder(), "a") },
                flowOf(emptyList()),
                CorrectionMemory(),
                file,
            )
        testScheduler.runCurrent()
        old.learn(Utterance("battery pls"), TORCH, emptyMap())
        testScheduler.runCurrent()
        assertEquals("a", file.read().single().version)
        assertEquals(TORCH, (old.understand(Utterance("battery now")) as Verdict.Act).intentId)
        val next =
            LoadedUnderstanding(
                backgroundScope,
                { model(OneActionEncoder(), "b") },
                flowOf(emptyList()),
                CorrectionMemory(),
                file,
            )
        testScheduler.runCurrent()
        assertEquals(null, file.read().single().vector)
        assertEquals(BATTERY, (next.understand(Utterance("battery now")) as Verdict.Act).intentId)
        assertEquals(TORCH, (next.understand(Utterance("battery pls")) as Verdict.Act).intentId)
        directory.deleteRecursively()
    }

    /** One built-in action, a one-number embedding and no slots. */
    private class OneActionEncoder(
        private val requestsFail: Boolean = false,
        private val cardsFail: Boolean = false,
    ) : Encoder {
        override val requestLength = 8
        override val cardLength = 8
        override val dimension = 1
        override val tags = 1
        var requests = 0

        override fun encodeRequest(
            ids: IntArray,
            mask: IntArray,
            embedding: FloatArray,
            slotLogits: FloatArray,
        ): Float {
            requests++
            check(!requestsFail) { "interpreter failed" }
            embedding[0] = 1f
            return 0f
        }

        override fun encodeAction(ids: IntArray, mask: IntArray, embedding: FloatArray) {
            require(!cardsFail) { "interpreter failed" }
            embedding[0] = 1f
        }

        override fun close() = Unit
    }

    private fun model(encoder: Encoder, version: String = ""): ModelUnderstanding =
        ModelUnderstanding.load(
            TOKENIZER,
            """{"contract": "0.4", "tags": ["O"], "calibration":
                {"temperature": 0.05, "none_score": 0.5, "abstain_threshold": 0.5,
                 "clarify_margin": 0.1}}""",
            """[{"action": "$BATTERY", "slots": [], "embedding": [1.0]}]""",
            encoder,
            version,
        )

    private companion object {
        const val BATTERY = "device.battery"
        const val TORCH = "device.torch.on"
        const val TOKENIZER =
            """
            {"normalizer": {"type": "BertNormalizer", "clean_text": true,
                            "handle_chinese_chars": true, "strip_accents": false,
                            "lowercase": true},
             "pre_tokenizer": {"type": "BertPreTokenizer"},
             "model": {"type": "WordPiece", "continuing_subword_prefix": "##",
                       "unk_token": "[UNK]", "max_input_chars_per_word": 100,
                       "vocab": {"[PAD]": 0, "[UNK]": 1, "[CLS]": 2, "[SEP]": 3, "battery": 4}},
             "added_tokens": [{"id": 0, "content": "[PAD]"}, {"id": 1, "content": "[UNK]"},
                              {"id": 2, "content": "[CLS]"}, {"id": 3, "content": "[SEP]"}],
             "post_processor": {"special_tokens": {"[CLS]": {"ids": [2]}, "[SEP]": {"ids": [3]}}}}
            """
    }

    @Test
    fun cardsCoverOnlyTheAppsTheUserTurnedOn() = runTest {
        val apps = MutableStateFlow(mapOf(notes.packageName to notes, music.packageName to music))
        val on = ContextGrant(enabled = true, maxSensitivity = Sensitivity.PUBLIC)
        val grants = MutableStateFlow(mapOf(notes.packageName to on))
        val cards = LoadedUnderstanding.cards(apps, grants).first()
        assertEquals(
            listOf(
                ModelAction(
                    AppActionHandler.ID,
                    setOf("text"),
                    mapOf(AppActionHandler.APP to "org.notes", AppActionHandler.ACTION to "add"),
                ),
            ),
            cards.map { it.action },
        )
        assertEquals(note.card.text, cards.single().text)
        grants.value = emptyMap()
        assertEquals(0, LoadedUnderstanding.cards(apps, grants).first().size)
    }
}
