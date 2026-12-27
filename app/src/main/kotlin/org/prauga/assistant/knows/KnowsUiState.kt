// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.knows

import org.prauga.assistant.Taught
import org.prauga.assistant.context.MyInformation
import org.prauga.assistant.context.Reminder
import org.prauga.assistant.memory.AccessSummary
import org.prauga.assistant.memory.Habit
import org.prauga.assistant.memory.PartOfDay
import org.prauga.assistant.memory.StoredSummary
import org.prauga.assistant.platform.binder.AppVocabulary
import org.prauga.assistant.platform.binder.Signal
import org.prauga.assistant.platform.binder.SignalStore
import org.prauga.assistant.understanding.model.Learning

data class KnowsUiState(
    val apps: List<AppKnowledge> = emptyList(),
    val conversations: Int = 0,
    val myInformation: MyInformation = MyInformation(),
    val preferredApps: Int = 0,
    /** Requests the user taught Veya by picking the right action after a miss. */
    val learned: Int = 0,
    /** When Veya last learned how the user phrases things from those; null for never. */
    val learning: Learning? = null,
    val habits: List<HabitShown> = emptyList(),
    val reminders: List<Reminder> = emptyList(),
    /** Each request the user taught, newest first. */
    val taught: List<TaughtShown> = emptyList(),
    val loading: Boolean = false,
)

/**
 * A request the user taught Veya; [label] names the action, null when no handler names it. When
 * [doubted], Veya asks before acting on it, since the user called off its guess.
 */
data class TaughtShown(val text: String, val label: String?, val doubted: Boolean = false)

internal fun taughtShown(taught: List<Taught>, label: (Taught) -> String?): List<TaughtShown> =
    taught.asReversed().map { TaughtShown(it.text, label(it), it.doubted) }

/** One habit as its handler names it; [label] is null when Veya can no longer run it. */
data class HabitShown(val key: String, val label: String?, val count: Int, val usual: PartOfDay)

internal fun habitsShown(habits: List<Habit>, label: (Habit) -> String?): List<HabitShown> =
    habits.map { habit ->
        HabitShown(
            habit.intentId + habit.action.toSortedMap(),
            label(habit),
            habit.count,
            habit.usualPartOfDay,
        )
    }

/** What Veya read from one app and what it keeps that the app shared. */
data class AppKnowledge(
    val packageName: String,
    val label: String,
    val reads: List<TypeRead>,
    val stored: List<TypeStored>,
    /** Updates the app pushed that Veya keeps for "what's new". */
    val signals: Int = 0,
)

data class TypeRead(val type: String, val items: Int, val reads: Int, val lastReadAt: Long)

data class TypeStored(val type: String, val items: Int)

internal fun appKnowledge(
    reads: List<AccessSummary>,
    stored: List<StoredSummary>,
    vocabulary: Map<String, AppVocabulary>,
    signals: Map<String, List<Signal>> = emptyMap(),
): List<AppKnowledge> {
    fun typeLabel(packageName: String, type: String): String =
        vocabulary[packageName]?.types?.firstOrNull { it.id == type }?.label ?: type
    val labels = LinkedHashMap<String, String>()
    reads.forEach { labels.putIfAbsent(it.packageName, it.label) }
    stored.forEach { labels.putIfAbsent(it.packageName, it.label) }
    signals.forEach { (packageName, list) ->
        list.firstOrNull()?.let { labels.putIfAbsent(packageName, it.label) }
    }
    // Updates are listed by what Veya keeps of them, not as a data type it read.
    val readsByApp = reads.filter { it.type != SignalStore.CONTEXT_TYPE }.groupBy { it.packageName }
    val storedByApp = stored.groupBy { it.packageName }
    return labels
        .map { (packageName, label) ->
            AppKnowledge(
                packageName,
                label,
                readsByApp[packageName].orEmpty().map {
                    TypeRead(typeLabel(packageName, it.type), it.items, it.reads, it.lastReadAt)
                },
                storedByApp[packageName].orEmpty().map {
                    TypeStored(typeLabel(packageName, it.type), it.items)
                },
                signals[packageName].orEmpty().size,
            )
        }
        .sortedWith(
            compareByDescending<AppKnowledge> { app -> app.reads.maxOfOrNull { it.lastReadAt } }
                .thenBy { it.label.lowercase() },
        )
}
