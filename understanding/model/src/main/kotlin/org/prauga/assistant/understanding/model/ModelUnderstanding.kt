// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

import java.io.Closeable
import kotlin.math.exp
import org.prauga.assistant.intent.Understanding
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.intent.Verdict

/**
 * Veya's understanding model: the request encoder's embedding scored against every cached action
 * embedding, calibrated into act, ask or abstain, with the slot tagger's spans as the details.
 *
 * A request allocates nothing but its verdict: tokens, embedding, slot scores and action scores
 * live in buffers reused under a lock, so requests from several threads take turns. Cards are
 * embedded under a lock of their own, so a connected app declaring actions never waits behind a
 * request or delays one.
 */
class ModelUnderstanding
private constructor(
    private val tokenizer: WordPiece,
    private val encoder: Encoder,
    labels: Labels,
    private val builtIn: List<Pair<ModelAction, FloatArray>>,
) : Understanding, Closeable {
    private val calibration = labels.calibration
    private val writerThreshold = labels.needsWriterThreshold
    private val dimension = encoder.dimension
    private val tagCount = encoder.tags

    /** For each tag, the slot it marks (-1 for O) and whether it begins a span. */
    private val tagSlot = IntArray(tagCount)
    private val tagBegins = BooleanArray(tagCount)
    private val slotNames: List<String>

    private val requestLock = Any()
    private val request = Encoding(encoder.requestLength)
    private val embedding = FloatArray(dimension)
    private val slotLogits = FloatArray(encoder.requestLength * tagCount)
    private var scores = FloatArray(0)
    private val spanStart = IntArray(labels.tags.size)
    private val spanEnd = IntArray(labels.tags.size)

    private val cardLock = Any()
    private val card = Encoding(encoder.cardLength)
    private var embedded = HashMap<String, FloatArray>()

    @Volatile private var index = ActionIndex(builtIn, dimension)

    init {
        require(labels.tags.size == tagCount) {
            "${labels.tags.size} tags, the model has $tagCount"
        }
        val names = ArrayList<String>()
        labels.tags.forEachIndexed { t, tag ->
            val dash = tag.indexOf('-')
            if (dash < 0) {
                tagSlot[t] = -1
                return@forEachIndexed
            }
            val name = tag.substring(dash + 1)
            if (name !in names) names += name
            tagSlot[t] = names.indexOf(name)
            tagBegins[t] = tag.startsWith(BEGIN)
        }
        slotNames = names
    }

    /** The actions the model chooses among: built-in ones, then [cards]. */
    val actionCount: Int
        get() = index.size

    /**
     * Makes [cards] the app actions the model can pick, embedding the ones it has not seen. Cards
     * that are gone are forgotten.
     */
    fun useAppCards(cards: List<AppCard>) {
        synchronized(cardLock) {
            val kept = HashMap<String, FloatArray>(cards.size * 2)
            val vectors =
                cards.map { appCard ->
                    kept.getOrPut(appCard.text) { embedded[appCard.text] ?: embed(appCard.text) }
                }
            embedded = kept
            index = ActionIndex(builtIn + cards.map { it.action }.zip(vectors), dimension)
        }
    }

    private fun embed(text: String): FloatArray {
        tokenizer.encode(text, card)
        val vector = FloatArray(dimension)
        encoder.encodeAction(card.ids, card.mask, vector)
        return vector
    }

    override fun understand(utterance: Utterance): Verdict {
        val text = utterance.normalized
        if (text.isEmpty()) return Verdict.Abstain
        synchronized(requestLock) {
            val index = index
            val n = index.size
            if (n == 0) return Verdict.Abstain
            tokenizer.encode(text, request)
            val writes = encoder.encodeRequest(request.ids, request.mask, embedding, slotLogits)
            if (scores.size < n) scores = FloatArray(n)
            index.score(embedding, scores)
            val none = calibration.noneScore
            var max = none
            for (i in 0 until n) if (scores[i] > max) max = scores[i]
            val noneWeight = exp((none - max) / calibration.temperature)
            var sum = noneWeight
            for (i in 0 until n) {
                val e = exp((scores[i] - max) / calibration.temperature)
                scores[i] = e
                sum += e
            }
            var best = 0
            var second = -1
            for (i in 1 until n) {
                if (scores[i] > scores[best]) {
                    second = best
                    best = i
                } else if (second < 0 || scores[i] > scores[second]) {
                    second = i
                }
            }
            val top = scores[best] / sum
            if (noneWeight >= scores[best] || top < calibration.abstainThreshold) {
                return if (writes >= writerThreshold) write(writes, utterance) else Verdict.Abstain
            }
            findSpans()
            if (second >= 0 && scores[second] > noneWeight) {
                val next = scores[second] / sum
                if (top - next < calibration.clarifyMargin) {
                    return Verdict.Ask(
                        listOf(
                            act(index.actions[best], top, utterance),
                            act(index.actions[second], next, utterance),
                        )
                    )
                }
            }
            return act(index.actions[best], top, utterance)
        }
    }

    /** The first span of each slot, read like the model's own `pairs.spans`. */
    private fun findSpans() {
        spanStart.fill(-1)
        var current = -1
        for (i in 0 until request.size) {
            val start = request.starts[i]
            val end = request.ends[i]
            if (start == end) continue
            var tag = 0
            val row = i * tagCount
            for (t in 1 until tagCount) if (slotLogits[row + t] > slotLogits[row + tag]) tag = t
            val slot = tagSlot[tag]
            when {
                slot >= 0 && (tagBegins[tag] || current != slot) -> {
                    if (spanStart[slot] < 0) {
                        spanStart[slot] = start
                        spanEnd[slot] = end
                        current = slot
                    } else {
                        current = -1
                    }
                }
                slot >= 0 && spanStart[slot] >= 0 -> spanEnd[slot] = end
                else -> current = -1
            }
        }
    }

    private fun act(action: ModelAction, confidence: Float, utterance: Utterance): Verdict.Act {
        val entities = HashMap<String, String>(action.fixed)
        val text = utterance.normalized
        slotNames.forEachIndexed { slot, name ->
            if (spanStart[slot] >= 0 && name in action.slots) {
                entities[name] =
                    original(utterance.raw, text.substring(spanStart[slot], spanEnd[slot]))
            }
        }
        return Verdict.Act(action.intentId, confidence.coerceIn(0f, 1f), entities)
    }

    /** Nothing Veya does fits, but the writer could answer: hand it the request as typed. */
    private fun write(probability: Float, utterance: Utterance): Verdict.Act =
        Verdict.Act(WRITER_ACTION, probability.coerceIn(0f, 1f), mapOf(SUBJECT to utterance.raw))

    /** [value] with the capitals the user typed, when it appears in [raw]. */
    private fun original(raw: String, value: String): String {
        val start = raw.indexOf(value, ignoreCase = true)
        return if (start < 0) value else raw.substring(start, start + value.length)
    }

    override fun close() = encoder.close()

    companion object {
        /** The action for open-ended requests the optional writer answers. */
        const val WRITER_ACTION = "writer.answer"

        /** The slot that carries the request to the writer. */
        const val SUBJECT = "subject"

        private const val BEGIN = "B-"

        /**
         * The model from its release files: `tokenizer.json`, `labels.json`, `actions.json` and the
         * [encoder] that runs its `.tflite` file.
         */
        fun load(tokenizer: String, labels: String, actions: String, encoder: Encoder) =
            ModelUnderstanding(
                WordPiece.fromJson(tokenizer),
                encoder,
                Labels.fromJson(labels),
                BuiltInCards.fromJson(actions, encoder.dimension),
            )
    }
}

/** Action embeddings in one flat array, row by row, for a cache-friendly scoring loop. */
internal class ActionIndex(
    entries: List<Pair<ModelAction, FloatArray>>,
    private val dimension: Int,
) {
    val actions: List<ModelAction> = entries.map { it.first }
    val size = entries.size
    private val vectors = FloatArray(size * dimension)

    init {
        entries.forEachIndexed { i, (_, vector) ->
            require(vector.size == dimension) { "Embedding size ${vector.size}, not $dimension" }
            vector.copyInto(vectors, i * dimension)
        }
    }

    fun score(request: FloatArray, out: FloatArray) {
        var at = 0
        for (i in 0 until size) {
            var dot = 0f
            for (d in 0 until dimension) dot += vectors[at + d] * request[d]
            out[i] = dot
            at += dimension
        }
    }
}
