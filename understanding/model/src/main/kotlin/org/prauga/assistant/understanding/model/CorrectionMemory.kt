// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.intent.Verdict

/**
 * A request the user corrected: they picked [intentId] (with the [fixed] entities that name the
 * action, such as an app's own) for [text], the request as Veya normalised it. [picks] counts the
 * times they picked it for this request; none when they called off Veya's guess of it instead
 * ([doubted]). [vector] is the request's embedding by the model [version], or null when no model
 * read it.
 */
class Correction(
    val text: String,
    val intentId: String,
    val fixed: Map<String, String>,
    val picks: Int,
    val learnedAt: Long,
    val version: String?,
    val vector: FloatArray?,
) {
    val doubted: Boolean
        get() = picks == 0

    fun sameAction(other: Correction) = intentId == other.intentId && fixed == other.fixed

    fun withoutVector() = Correction(text, intentId, fixed, picks, learnedAt, null, null)
}

/**
 * Veya's personal layer: what the user taught it by picking an action after Veya had no answer or
 * asked. A nearest-neighbour memory of at most [capacity] corrections, the oldest dropped first,
 * that never leaves the phone.
 *
 * With the understanding model, [ModelUnderstanding] recalls a correction whose embedding is close
 * to the request ([RECALL]); without one, [recall] matches the same text or the same text with one
 * typo. Either way an action in [needsConfirmation] (one that calls, sends or changes something) is
 * only ever offered as a question until the user has picked it [CONFIRMED] times, a guess the user
 * called off ([doubt]) is offered as a question until they pick it, and a request that differs from
 * a correction by a pair of [opposites] ("on", "off") is never taken for it.
 */
class CorrectionMemory(
    private val needsConfirmation: Set<String> = emptySet(),
    private val capacity: Int = CAPACITY,
    private val clock: () -> Long = System::currentTimeMillis,
    private val opposites: Opposites = Opposites.NONE,
) {
    private val lock = Any()
    @Volatile private var examples: List<Correction> = emptyList()
    @Volatile private var byText: Map<String, Correction> = emptyMap()
    private val learned = MutableStateFlow(0)
    private val kept = MutableStateFlow<List<Correction>>(emptyList())

    val count: StateFlow<Int> = learned.asStateFlow()

    /** Every correction as it changes, oldest first: for screens that show what Veya learned. */
    val corrections: StateFlow<List<Correction>> = kept.asStateFlow()

    /** Every correction, oldest first. */
    val all: List<Correction>
        get() = examples

    /** True while [correction] must still be offered as a question rather than run. */
    fun asks(correction: Correction): Boolean =
        correction.doubted ||
            (correction.intentId in needsConfirmation && correction.picks < CONFIRMED)

    /** Takes back [corrections] read from storage, oldest first. */
    fun restore(corrections: List<Correction>) =
        synchronized(lock) { use(corrections.takeLast(capacity)) }

    /**
     * Remembers that [text] (normalised) meant [intentId] with [fixed]. A correction for the same
     * request, by text or by an embedding closer than [RECALL] (unless the two are [opposites]), is
     * replaced: by this one with one more pick when it named the same action, else by this one
     * alone, since the newest correction wins.
     */
    fun learn(
        text: String,
        intentId: String,
        fixed: Map<String, String>,
        vector: FloatArray? = null,
        version: String? = null,
    ) = remember(text, intentId, fixed, vector, version, doubted = false)

    /**
     * Remembers that the user called off [intentId] with [fixed] right after Veya guessed it for
     * [text]: it replaces any correction for the same request, as [learn] does, with no picks, so
     * Veya asks before acting on it until the user picks it.
     */
    fun doubt(
        text: String,
        intentId: String,
        fixed: Map<String, String>,
        vector: FloatArray? = null,
        version: String? = null,
    ) = remember(text, intentId, fixed, vector, version, doubted = true)

    private fun remember(
        text: String,
        intentId: String,
        fixed: Map<String, String>,
        vector: FloatArray?,
        version: String?,
        doubted: Boolean,
    ) =
        synchronized(lock) {
            val kept = ArrayList<Correction>(examples.size + 1)
            var picks = 1
            for (example in examples) {
                val same =
                    example.text == text ||
                        (vector != null &&
                            example.version == version &&
                            example.vector?.let { dot(it, vector) >= RECALL } == true &&
                            !opposites.contradict(example.text, text))
                if (!same) {
                    kept += example
                } else if (example.intentId == intentId && example.fixed == fixed) {
                    picks = maxOf(picks, example.picks + 1)
                }
            }
            kept +=
                Correction(
                    text,
                    intentId,
                    fixed,
                    if (doubted) 0 else picks,
                    clock(),
                    version.takeIf { vector != null },
                    vector,
                )
            use(kept.takeLast(capacity))
        }

    fun forget() = synchronized(lock) { use(emptyList()) }

    /**
     * Forgets the correction for [text] (normalised, as [Correction.text] holds it), so one wrong
     * pick can be undone without losing the rest; true when there was one.
     */
    fun forget(text: String): Boolean =
        synchronized(lock) {
            val rest = examples.filter { it.text != text }
            val found = rest.size != examples.size
            if (found) use(rest)
            found
        }

    /**
     * Drops the embeddings no model but [version] made, keeping their text; true when there were
     * any. A new model reads requests differently, so its vectors and the old ones don't compare.
     */
    fun keepVectorsOf(version: String): Boolean =
        synchronized(lock) {
            val stale = examples.any { it.vector != null && it.version != version }
            if (stale) {
                use(examples.map { if (it.version == version) it else it.withoutVector() })
            }
            stale
        }

    /**
     * Gives each correction without an embedding the one [embed] makes of its text, by the model
     * [version]; true when any changed. Corrections taught before a model, or by another one, are
     * kept as text so that a new model can read them again.
     */
    fun embedMissing(version: String, embed: (String) -> FloatArray?): Boolean =
        synchronized(lock) {
            var changed = false
            val updated = examples.map { correction ->
                if (correction.vector != null) return@map correction
                val vector = embed(correction.text) ?: return@map correction
                changed = true
                with(correction) {
                    Correction(text, intentId, fixed, picks, learnedAt, version, vector)
                }
            }
            if (changed) use(updated)
            changed
        }

    /**
     * What the user taught Veya for [utterance] by its text: the same request, or with [nearby] the
     * same request with one typo (in requests of [NEAR_LENGTH] characters or more). With [unread]
     * only corrections no model has read count, since the model recalls the others itself.
     * Allocates nothing when nothing matches the same text.
     */
    fun recall(utterance: Utterance, nearby: Boolean, unread: Boolean = false): Verdict {
        val text = utterance.normalized
        var found = byText[text]?.takeIf { !unread || it.vector == null }
        if (found == null && nearby && text.length >= NEAR_LENGTH) {
            found = examples.lastOrNull {
                (!unread || it.vector == null) &&
                    withinOneEdit(it.text, text) &&
                    !opposites.contradict(it.text, text)
            }
        }
        found ?: return Verdict.Abstain
        val act = Verdict.Act(found.intentId, 1f, found.fixed)
        return if (asks(found)) Verdict.Ask(listOf(act), confirm = true) else act
    }

    private fun use(corrections: List<Correction>) {
        examples = corrections
        byText = corrections.associateBy { it.text }
        learned.value = corrections.size
        kept.value = corrections
    }

    companion object {
        /** Corrections kept; at 256 floats each, about 0.5 MB at most. */
        const val CAPACITY = 500

        /**
         * The cosine at or above which a stored request counts as the same request: model 0.2.5's
         * own `correction_recall`, fitted so at most 1 in 10,000 pairs of requests for different
         * actions are that close. `CorrectionCalibrationTest` checks it against the decision
         * goldens.
         */
        const val RECALL = 0.92f

        /** Picks after which an action that changes or sends something runs without asking. */
        const val CONFIRMED = 2

        /** Shortest request for which one typo still counts as the same request. */
        const val NEAR_LENGTH = 10

        private const val CONFIRMATION_FILE = "needs-confirmation.txt"

        // Absolute, because release builds rename and move this class away from the file.
        private const val CONFIRMATION_PATH =
            "/org/prauga/assistant/understanding/model/$CONFIRMATION_FILE"

        /**
         * The actions that change or send something, from the data file `needs-confirmation.txt`:
         * one action id per line, `#` starts a comment.
         */
        fun needsConfirmation(): Set<String> =
            requireNotNull(CorrectionMemory::class.java.getResource(CONFIRMATION_PATH)) {
                    "Missing $CONFIRMATION_FILE"
                }
                .readText()
                .lineSequence()
                .map { it.substringBefore('#').trim() }
                .filter { it.isNotEmpty() }
                .toSet()

        /** Whether [a] becomes [b] with at most one insertion, deletion or substitution. */
        fun withinOneEdit(a: String, b: String): Boolean {
            if (a.length < b.length) return withinOneEdit(b, a)
            if (a.length - b.length > 1) return false
            var i = 0
            while (i < b.length && a[i] == b[i]) i++
            if (i == b.length) return true
            return if (a.length == b.length) a.regionMatches(i + 1, b, i + 1, b.length - i - 1)
            else a.regionMatches(i + 1, b, i, b.length - i)
        }

        internal fun dot(a: FloatArray, b: FloatArray): Float {
            if (a.size != b.size) return 0f
            var sum = 0f
            for (i in a.indices) sum += a[i] * b[i]
            return sum
        }
    }
}
