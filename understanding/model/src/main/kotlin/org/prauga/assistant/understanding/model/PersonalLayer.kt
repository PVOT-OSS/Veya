// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

import kotlin.math.ln
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** When Veya last learned from the user's choices, and from how many [examples]. */
data class Learning(val learnedAt: Long, val examples: Int)

/** How a [PersonalLayer.refit] went. */
sealed interface Refit {
    /** Fewer than [PersonalLayer.MIN_NEW] new examples, or too soon after the last run. */
    data object NotDue : Refit

    /** The new adapter failed its [exam]; the one in use stays. */
    data class Rejected(val exam: ExamResult) : Refit

    data class Learned(val adapter: Adapter, val exam: ExamResult) : Refit
}

/**
 * Learns the user's own phrasings from their corrections: an [Adapter] fitted to them, which Veya
 * only uses once it passed its [AdapterExam]. Kept in [file], never backed up, never sent anywhere.
 */
class PersonalLayer(
    private val file: AdapterFile? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    private val trainer: AdapterTrainer = AdapterTrainer(),
) {
    private val shown = MutableStateFlow<Learning?>(null)

    /** When Veya last learned, or null while it uses no adapter. */
    val learning: StateFlow<Learning?> = shown.asStateFlow()

    /** The adapter Veya uses, or null for the model as shipped. */
    @Volatile
    var current: Adapter? = null
        private set

    /**
     * The saved adapter, when it was trained on [version]'s embeddings. One for another release is
     * deleted, and with it the last run, so that every correction counts as new for the next. A run
     * on another release that kept no adapter, because its exam failed, is forgotten too: the new
     * model may pass where the old one didn't.
     */
    fun restore(version: String): Adapter? {
        val store = file ?: return null
        val ranOn = store.lastRunRelease()
        if (ranOn != null && ranOn != version) store.forgetRun()
        val saved = store.read() ?: return null
        if (saved.version != version) {
            store.delete()
            return null
        }
        use(saved)
        return saved
    }

    /**
     * Corrections taught since Veya last tried to learn. A guess the user called off teaches no
     * phrasing: it only makes Veya ask.
     */
    fun newExamples(corrections: List<Correction>): Int {
        val last = file?.lastRun() ?: 0L
        return corrections.count { it.learnedAt > last && !it.doubted }
    }

    /** Whether to learn now: [MIN_NEW] new corrections and [MIN_INTERVAL] since the last run. */
    fun due(corrections: List<Correction>): Boolean {
        val last = file?.lastRun() ?: 0L
        return clock() - last >= MIN_INTERVAL && newExamples(corrections) >= MIN_NEW
    }

    /**
     * Fits a new adapter to [corrections] (those with a [version] embedding), with the [golden]
     * requests as anchors and [habits] as a weak prior, and uses it if it passes its exam. Every
     * fifth correction, by its text, is held out for the exam and never trained on.
     */
    fun refit(
        space: ActionSpace,
        version: String,
        corrections: List<Correction>,
        golden: List<Example>,
        habits: Map<String, Int>,
    ): Refit {
        if (!due(corrections)) return Refit.NotDue
        val now = clock()
        file?.ran(now, version)
        val usable = corrections.filter {
            !it.doubted && it.version == version && it.vector?.size == space.dimension
        }
        val (heldOut, kept) = usable.partition(::heldOut)
        val taught = kept.sortedBy { it.learnedAt }.takeLast(MAX_TAUGHT)
        val anchors = golden.map { anchor(it) }
        val candidate = trainer.train(space, taught.map(::example), anchors, habits, version, now)
        val exam = AdapterExam(golden, heldOut.map(::example)).take(space, candidate, current)
        if (!exam.passed) return Refit.Rejected(exam)
        file?.write(candidate)
        use(candidate)
        return Refit.Learned(candidate, exam)
    }

    fun forget() {
        current = null
        shown.value = null
        file?.delete()
    }

    private fun use(adapter: Adapter) {
        current = adapter
        shown.value = Learning(adapter.learnedAt, adapter.examples)
    }

    companion object {
        /** New corrections a run needs, so one night's few choices don't swing the adapter. */
        const val MIN_NEW = 20

        /** A little under a day, so a nightly job that runs early still runs. */
        const val MIN_INTERVAL = 20L * 60 * 60 * 1000

        /**
         * A golden command counts for a quarter of a correction when training: the cap already
         * keeps most commands right. A request that must abstain counts for a whole one, since the
         * user's phrasings often sit just as close to the cards.
         */
        const val COMMAND_WEIGHT = 0.25f
        const val ABSTAIN_WEIGHT = 1f

        fun anchor(golden: Example) =
            Example(
                golden.vector,
                golden.target,
                if (golden.target == null) ABSTAIN_WEIGHT else COMMAND_WEIGHT,
            )

        /** The newest corrections a run trains on, so it takes about a second on a phone. */
        const val MAX_TAUGHT = 200

        private const val HOLD_OUT_EVERY = 5

        // Absolute, because release builds rename and move this class away from the file.
        private const val EXAM_PATH = "/org/prauga/assistant/understanding/model/exam-en.txt"

        /** Whether [correction] is kept for the exam; the same answer for its text every run. */
        fun heldOut(correction: Correction): Boolean =
            (correction.text.hashCode() and Int.MAX_VALUE) % HOLD_OUT_EVERY == 0

        fun example(correction: Correction) =
            Example(
                requireNotNull(correction.vector),
                Adapter.key(correction.intentId, correction.fixed),
                1f + ln(correction.picks.coerceAtLeast(1).toFloat()),
            )

        /**
         * The golden requests every adapter is examined on, from the data file `exam-en.txt`: an
         * action id, a tab, then the request; `-` for requests that must abstain, `#` starts a
         * comment. The action is null for a request that must abstain.
         */
        fun goldenRequests(): List<Pair<String, String?>> =
            requireNotNull(PersonalLayer::class.java.getResource(EXAM_PATH)) {
                    "Missing exam-en.txt"
                }
                .readText()
                .lineSequence()
                .map { it.substringBefore('#').trim() }
                .filter { it.isNotEmpty() }
                .map { line ->
                    val action = line.substringBefore('\t').trim()
                    line.substringAfter('\t').trim() to action.takeIf { it != ABSTAIN }
                }
                .toList()

        private const val ABSTAIN = "-"
    }
}
