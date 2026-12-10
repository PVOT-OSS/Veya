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
 *
 * Before the cards, the request is compared with the user's own corrections ([useCorrections]): one
 * at least [CorrectionMemory.RECALL] close names the action, since the user said so before.
 */
class ModelUnderstanding
private constructor(
    private val tokenizer: WordPiece,
    private val encoder: Encoder,
    labels: Labels,
    private val builtIn: List<Pair<ModelAction, FloatArray>>,
    /** Names this release, so that embeddings by another model are never compared with its own. */
    val version: String,
) : Understanding, Closeable {
    private val calibration = labels.calibration
    private val writerThreshold = labels.needsWriterThreshold

    /**
     * Whether a writer is there to take open-ended requests; without one they abstain, so Veya
     * offers its suggestions instead of saying a writer is missing.
     */
    @Volatile var writerReady: () -> Boolean = { true }

    /**
     * Actions the cards' pick alone never runs (calls, messages, changes, finding the phone): Veya
     * asks first. From the data file `needs-confirmation.txt`.
     */
    private val confirmGuesses = CorrectionMemory.needsConfirmation()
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
    private val openedStart = IntArray(labels.tags.size)
    private val openedEnd = IntArray(labels.tags.size)

    /**
     * The span [findSpans] is reading: its slot (-1 for none), bounds and whether `B-` opened it.
     */
    private var current = -1
    private var runStart = 0
    private var runEnd = 0
    private var runOpened = false

    private val cardLock = Any()
    private val card = Encoding(encoder.cardLength)
    private var embedded = HashMap<String, FloatArray>()

    @Volatile private var index = ActionIndex(builtIn, dimension)
    @Volatile private var learned = LearnedIndex(emptyList(), dimension) { false }
    private val closest = FloatArray(1)

    /** The last request's text and writer score, so [converses] after a miss encodes nothing. */
    private var lastText: String? = null
    private var lastWrites = 0f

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
            val vectors = cards.map { appCard ->
                kept.getOrPut(appCard.text) { embedded[appCard.text] ?: embed(appCard.text) }
            }
            embedded = kept
            index = ActionIndex(builtIn + cards.map { it.action }.zip(vectors), dimension)
        }
    }

    /**
     * Makes [corrections] with an embedding by this release the requests the model recalls. For
     * each, [asks] tells whether it must still be offered as a question.
     */
    fun useCorrections(corrections: List<Correction>, asks: (Correction) -> Boolean) {
        learned =
            LearnedIndex(
                corrections.filter { it.version == version && it.vector?.size == dimension },
                dimension,
                asks,
            )
    }

    /** The request embedding of [utterance], to remember a correction by; null for no words. */
    fun embed(utterance: Utterance): FloatArray? {
        val text = utterance.normalized
        if (text.isEmpty()) return null
        synchronized(requestLock) {
            tokenizer.encode(text, request)
            encoder.encodeRequest(request.ids, request.mask, embedding, slotLogits)
            return embedding.copyOf()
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
            lastText = text
            lastWrites = writes
            val learned = learned
            val recalled = learned.nearest(embedding, CorrectionMemory.RECALL, closest)
            if (recalled >= 0) return recall(learned, recalled, index, writes, utterance)
            return decide(index, writes, utterance)
        }
    }

    /** Whether the writer score of [utterance] reaches the release's threshold, writer or not. */
    override fun converses(utterance: Utterance): Boolean {
        val text = utterance.normalized
        if (text.isEmpty()) return false
        synchronized(requestLock) {
            if (text != lastText) {
                tokenizer.encode(text, request)
                lastWrites = encoder.encodeRequest(request.ids, request.mask, embedding, slotLogits)
                lastText = text
            }
            return lastWrites >= writerThreshold
        }
    }

    private fun decide(index: ActionIndex, writes: Float, utterance: Utterance): Verdict {
        val n = index.size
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
        if (noneWeight >= scores[best]) return abstain(writes, utterance)
        if (second >= 0 && scores[second] > noneWeight) {
            val next = scores[second] / sum
            // Two cards that tie are always asked about, so the verdict never depends on card
            // order. They share the probability, so together they must reach the threshold
            // (contract 0.5): alone neither could.
            val close = top - next < calibration.clarifyMargin || scores[second] == scores[best]
            if (close && top + next >= calibration.abstainThreshold) {
                findSpans()
                return Verdict.Ask(
                    listOf(
                        act(index.actions[best], top, utterance),
                        act(index.actions[second], next, utterance),
                    ),
                )
            }
        }
        if (top < calibration.abstainThreshold) return abstain(writes, utterance)
        findSpans()
        val guess = act(index.actions[best], top, utterance)
        return if (guess.intentId in confirmGuesses) Verdict.Ask(listOf(guess), confirm = true)
        else guess
    }

    private fun abstain(writes: Float, utterance: Utterance): Verdict =
        if (writes >= writerThreshold && writerReady()) write(writes, utterance)
        else Verdict.Abstain

    /**
     * The action the user picked for a request this close: run it, or, while it still needs their
     * confirmation, ask with it first and the cards' own pick second.
     */
    private fun recall(
        learned: LearnedIndex,
        at: Int,
        index: ActionIndex,
        writes: Float,
        utterance: Utterance,
    ): Verdict {
        val correction = learned.corrections[at]
        findSpans()
        val action =
            index.actions.firstOrNull {
                it.intentId == correction.intentId && it.fixed == correction.fixed
            } ?: ModelAction(correction.intentId, emptySet(), correction.fixed)
        val guess = act(action, closest[0], utterance)
        if (!learned.asks[at]) return guess
        val others =
            when (val verdict = decide(index, writes, utterance)) {
                is Verdict.Act -> listOf(verdict)
                is Verdict.Ask -> verdict.options
                Verdict.Abstain -> emptyList()
            }.filter { it.intentId != guess.intentId && it.intentId != WRITER_ACTION }
        return Verdict.Ask(listOf(guess) + others.take(1), confirm = true)
    }

    /**
     * Each slot's span, read like the model's own `pairs.spans` (contract 0.4): a word takes its
     * first piece's tag, so one stray piece ("##s" of "pls") opens no span; the same slot on the
     * next word extends a span; of a slot's spans the first that opened with `B-` wins, else the
     * first.
     */
    private fun findSpans() {
        spanStart.fill(-1)
        openedStart.fill(-1)
        current = -1
        var wordTag = -1
        var wordStart = 0
        var wordEnd = -1
        for (i in 0 until request.size) {
            val start = request.starts[i]
            val end = request.ends[i]
            if (start == end) continue
            if (start == wordEnd) {
                wordEnd = end
                continue
            }
            if (wordTag >= 0) word(wordTag, wordStart, wordEnd)
            var tag = 0
            val row = i * tagCount
            for (t in 1 until tagCount) if (slotLogits[row + t] > slotLogits[row + tag]) tag = t
            wordTag = tag
            wordStart = start
            wordEnd = end
        }
        if (wordTag >= 0) word(wordTag, wordStart, wordEnd)
        endSpan()
        for (slot in spanStart.indices) {
            if (openedStart[slot] >= 0) {
                spanStart[slot] = openedStart[slot]
                spanEnd[slot] = openedEnd[slot]
            }
        }
    }

    /** One word of the request with its [tag], for [findSpans]. */
    private fun word(tag: Int, start: Int, end: Int) {
        val slot = tagSlot[tag]
        when {
            slot < 0 -> endSpan()
            slot == current -> runEnd = end
            else -> {
                endSpan()
                current = slot
                runStart = start
                runEnd = end
                runOpened = tagBegins[tag]
            }
        }
    }

    /** Ends the span being read, keeping it as its slot's first, or first `B-` span. */
    private fun endSpan() {
        val slot = current
        if (slot < 0) return
        if (spanStart[slot] < 0) {
            spanStart[slot] = runStart
            spanEnd[slot] = runEnd
        }
        if (runOpened && openedStart[slot] < 0) {
            openedStart[slot] = runStart
            openedEnd[slot] = runEnd
        }
        current = -1
    }

    private fun act(action: ModelAction, confidence: Float, utterance: Utterance): Verdict.Act {
        val entities = HashMap<String, String>(action.fixed)
        val text = utterance.normalized
        slotNames.forEachIndexed { slot, name ->
            if (spanStart[slot] >= 0 && name in action.slots) {
                entities[name] = utterance.typed(text.substring(spanStart[slot], spanEnd[slot]))
            }
        }
        return Verdict.Act(action.intentId, confidence.coerceIn(0f, 1f), entities)
    }

    /** Nothing Veya does fits, but the writer could answer: hand it the request as typed. */
    private fun write(probability: Float, utterance: Utterance): Verdict.Act =
        Verdict.Act(WRITER_ACTION, probability.coerceIn(0f, 1f), mapOf(SUBJECT to utterance.raw))

    override fun close() = encoder.close()

    companion object {
        /** The action for open-ended requests the optional writer answers. */
        const val WRITER_ACTION = "writer.answer"

        /** The slot that carries the request to the writer. */
        const val SUBJECT = "subject"

        private const val BEGIN = "B-"

        /**
         * The model from its release files: `tokenizer.json`, `labels.json`, `actions.json` and the
         * [encoder] that runs its `.tflite` file. [version] names the release, such as its
         * encoders' SHA-256.
         */
        fun load(
            tokenizer: String,
            labels: String,
            actions: String,
            encoder: Encoder,
            version: String = "",
        ) =
            ModelUnderstanding(
                WordPiece.fromJson(tokenizer),
                encoder,
                Labels.fromJson(labels),
                BuiltInCards.fromJson(actions, encoder.dimension),
                version,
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

/** The user's corrections that the model read, embeddings row by row like [ActionIndex]. */
internal class LearnedIndex(
    val corrections: List<Correction>,
    private val dimension: Int,
    asks: (Correction) -> Boolean,
) {
    val size = corrections.size
    val asks = BooleanArray(size) { asks(corrections[it]) }
    private val vectors = FloatArray(size * dimension)

    init {
        corrections.forEachIndexed { i, correction ->
            requireNotNull(correction.vector).copyInto(vectors, i * dimension)
        }
    }

    /**
     * The correction closest to [request], with its cosine in `closest[0]`, or -1 when none is at
     * least [threshold]. Allocates nothing.
     */
    fun nearest(request: FloatArray, threshold: Float, closest: FloatArray): Int {
        var found = -1
        var best = threshold
        var at = 0
        for (i in 0 until size) {
            var dot = 0f
            for (d in 0 until dimension) dot += vectors[at + d] * request[d]
            if (dot >= best) {
                best = dot
                found = i
            }
            at += dimension
        }
        closest[0] = best
        return found
    }
}
