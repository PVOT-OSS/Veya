// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.context

/**
 * A value Veya could use for one detail of a request, such as a phone number or a meeting time,
 * with where it came from.
 *
 * [kind] says what the value is ("mobile", "meeting time"): a newer candidate of the same kind with
 * a different value supersedes an older one, as a corrected number later in a thread does.
 * [timestamp] is when [source] stated the value, or null when it doesn't say. [rank] is how
 * strongly the source marks it, like a contact's primary number. [key] decides when two candidates
 * are the same value written differently.
 */
data class ValueCandidate<out T>(
    val value: T,
    val kind: String,
    val source: ContextSource,
    val timestamp: Long? = null,
    val rank: Int = 0,
    val key: String = value.toString(),
)

/** What to do with the candidates for one detail. */
sealed interface ValueChoice<out T> {
    /** Exactly one value fits; use it and say where it came from. */
    data class Use<out T>(val candidate: ValueCandidate<T>) : ValueChoice<T>

    /** Several values fit equally well; ask the user, newest first. */
    data class Ask<out T>(val candidates: List<ValueCandidate<T>>) : ValueChoice<T>

    data object None : ValueChoice<Nothing>
}

/**
 * Picks a value from the user's data the way the user would: an outdated value loses to a newer one
 * of the same kind, the same value from several sources counts once (citing the newest), the
 * best-ranked value wins, and when two different values are equally good Veya asks instead of
 * guessing.
 */
object ValueResolver {
    fun <T> resolve(candidates: List<ValueCandidate<T>>): ValueChoice<T> {
        if (candidates.isEmpty()) return ValueChoice.None
        if (candidates.size == 1) return ValueChoice.Use(candidates[0])
        val kept = ArrayList<ValueCandidate<T>>(candidates.size)
        for (candidate in candidates) {
            if (superseded(candidate, candidates)) continue
            val same = kept.indexOfFirst { it.key == candidate.key }
            if (same < 0) kept += candidate else kept[same] = merged(kept[same], candidate)
        }
        val best = kept.maxOf { it.rank }
        val top = kept.filter { it.rank == best }
        if (top.size == 1) return ValueChoice.Use(top[0])
        return ValueChoice.Ask(top.sortedByDescending { it.timestamp ?: Long.MIN_VALUE })
    }

    /** True when a newer candidate of the same kind states a different value. */
    private fun superseded(candidate: ValueCandidate<*>, all: List<ValueCandidate<*>>): Boolean {
        val time = candidate.timestamp ?: return false
        return all.any {
            it.kind == candidate.kind &&
                it.key != candidate.key &&
                it.timestamp != null &&
                it.timestamp > time
        }
    }

    /** One of two candidates with the same value: the better ranked, then the newer. */
    private fun <T> merged(a: ValueCandidate<T>, b: ValueCandidate<T>): ValueCandidate<T> {
        if (a.rank != b.rank) return if (a.rank > b.rank) a else b
        val newer = (b.timestamp ?: Long.MIN_VALUE) > (a.timestamp ?: Long.MIN_VALUE)
        return if (newer) b else a
    }
}
