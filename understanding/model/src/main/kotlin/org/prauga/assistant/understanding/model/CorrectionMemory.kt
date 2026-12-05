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
 * times they picked it for this request. [vector] is the request's embedding by the model
 * [version], or null when no model read it.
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
 * only ever offered as a question until the user has picked it [CONFIRMED] times.
 */
class CorrectionMemory(
    private val needsConfirmation: Set<String> = emptySet(),
    private val capacity: Int = CAPACITY,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    @Volatile private var examples: List<Correction> = emptyList()
    @Volatile private var byText: Map<String, Correction> = emptyMap()
    private val learned = MutableStateFlow(0)

    /** How many corrections Veya keeps. */
    val count: StateFlow<Int> = learned.asStateFlow()

    /** Every correction, oldest first. */
    val all: List<Correction>
        get() = examples

    /** True while [correction] must still be offered as a question rather than run. */
    fun asks(correction: Correction): Boolean =
        correction.intentId in needsConfirmation && correction.picks < CONFIRMED

    /** Takes back [corrections] read from storage, oldest first. */
    fun restore(corrections: List<Correction>) =
        synchronized(lock) { use(corrections.takeLast(capacity)) }

    /**
     * Remembers that [text] (normalised) meant [intentId] with [fixed]. A correction for the same
     * request, by text or by an embedding closer than [RECALL], is replaced: by this one with one
     * more pick when it named the same action, else by this one alone, since the newest correction
     * wins.
     */
    fun learn(
        text: String,
        intentId: String,
        fixed: Map<String, String>,
        vector: FloatArray? = null,
        version: String? = null,
    ) =
        synchronized(lock) {
            val kept = ArrayList<Correction>(examples.size + 1)
            var picks = 1
            for (example in examples) {
                val same =
                    example.text == text ||
                        (vector != null &&
                            example.version == version &&
                            example.vector?.let { dot(it, vector) >= RECALL } == true)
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
                    picks,
                    clock(),
                    version.takeIf { vector != null },
                    vector,
                )
            use(kept.takeLast(capacity))
        }

    /** Forgets every correction. */
    fun forget() = synchronized(lock) { use(emptyList()) }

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
     * What the user taught Veya for [utterance] by its text: the same request, or with [nearby] the
     * same request with one typo (in requests of [NEAR_LENGTH] characters or more). With [unread]
     * only corrections no model has read count, since the model recalls the others itself.
     * Allocates nothing when nothing matches the same text.
     */
    fun recall(utterance: Utterance, nearby: Boolean, unread: Boolean = false): Verdict {
        val text = utterance.normalized
        var found = byText[text]?.takeIf { !unread || it.vector == null }
        if (found == null && nearby && text.length >= NEAR_LENGTH) {
            found =
                examples.lastOrNull {
                    (!unread || it.vector == null) && withinOneEdit(it.text, text)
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
    }

    companion object {
        /** Corrections kept; at 256 floats each, about 0.5 MB at most. */
        const val CAPACITY = 500

        /**
         * The cosine at or above which a stored request counts as the same request. Among the 35
         * real request embeddings of the decision goldens, rephrasings of one action score 0.94 to
         * 0.97 ("pls timer 10 min" / "timer 5 min" 0.970), while the closest requests for different
         * actions score 0.785 ("open spotify" / "open wifi settings"). 0.88 leaves room on both
         * sides, and `CorrectionCalibrationTest` keeps it there.
         */
        const val RECALL = 0.88f

        /** Picks after which an action that changes or sends something runs without asking. */
        const val CONFIRMED = 2

        /** Shortest request for which one typo still counts as the same request. */
        const val NEAR_LENGTH = 10

        private const val CONFIRMATION_FILE = "needs-confirmation.txt"

        /**
         * The actions that change or send something, from the data file `needs-confirmation.txt`:
         * one action id per line, `#` starts a comment.
         */
        fun needsConfirmation(): Set<String> =
            requireNotNull(CorrectionMemory::class.java.getResource(CONFIRMATION_FILE)) {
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
