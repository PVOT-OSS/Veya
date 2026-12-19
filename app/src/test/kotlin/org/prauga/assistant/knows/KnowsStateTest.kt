// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.knows

import org.junit.Assert.assertEquals
import org.junit.Test
import org.prauga.assistant.Taught
import org.prauga.assistant.context.ContextTypeInfo
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.memory.AccessSummary
import org.prauga.assistant.memory.Habit
import org.prauga.assistant.memory.PartOfDay
import org.prauga.assistant.memory.StoredSummary
import org.prauga.assistant.platform.binder.AppVocabulary
import org.prauga.assistant.platform.binder.Signal
import org.prauga.assistant.platform.binder.SignalStore

class KnowsStateTest {
    @Test
    fun habitsShowTheirHandlersNameHowOftenAndWhenMostly() {
        val habits =
            listOf(
                Habit("torch.on", emptyMap(), 5, 0, mapOf(PartOfDay.EVENING to 4), 0),
                Habit("app.action", mapOf("@app" to "gone"), 1, 0, emptyMap(), 0),
            )
        val shown = habitsShown(habits) { if (it.intentId == "torch.on") "Torch" else null }
        assertEquals(listOf("Torch", null), shown.map { it.label })
        assertEquals(listOf(5, 1), shown.map { it.count })
        assertEquals(PartOfDay.EVENING, shown.first().usual)
        assertEquals(2, shown.map { it.key }.toSet().size)
    }

    @Test
    fun taughtRequestsShowNewestFirstWithTheirActionsName() {
        val taught =
            listOf(
                Taught("lamp", "torch.on", emptyMap()),
                Taught("jot it", "app.action", mapOf("@app" to "gone")),
                Taught("shine", "torch.on", emptyMap(), doubted = true),
            )
        val shown = taughtShown(taught) { if (it.intentId == "torch.on") "Torch" else null }
        assertEquals(
            listOf(
                TaughtShown("shine", "Torch", doubted = true),
                TaughtShown("jot it", null),
                TaughtShown("lamp", "Torch"),
            ),
            shown,
        )
    }

    @Test
    fun groupsReadsAndStoredItemsByAppWithTheAppsOwnTypeNames() {
        val apps =
            appKnowledge(
                reads =
                    listOf(
                        AccessSummary("org.prauga.notes", "Notes", "note", 5, 2, 100),
                        AccessSummary("org.prauga.messages", "Messages", "message", 12, 4, 900),
                        AccessSummary("org.prauga.messages", "Messages", "thread", 1, 1, 50),
                    ),
                stored =
                    listOf(
                        StoredSummary("org.prauga.notes", "Notes", "note", 30),
                        StoredSummary("org.prauga.tasks", "Tasks", "task", 3),
                    ),
                vocabulary =
                    mapOf(
                        "org.prauga.messages" to
                            AppVocabulary(
                                "org.prauga.messages",
                                "Messages",
                                listOf(ContextTypeInfo("message", "Messages", emptyList())),
                            ),
                    ),
            )
        assertEquals(listOf("Messages", "Notes", "Tasks"), apps.map { it.label })
        assertEquals(
            listOf(TypeRead("Messages", 12, 4, 900), TypeRead("thread", 1, 1, 50)),
            apps[0].reads,
        )
        assertEquals(listOf(TypeStored("note", 30)), apps[1].stored)
        assertEquals(emptyList<TypeRead>(), apps[2].reads)
    }

    @Test
    fun countsTheUpdatesEachAppSentAndListsAppsThatOnlySentUpdates() {
        fun signal(packageName: String, label: String, id: String) =
            Signal(packageName, label, "item", id, 1L, Sensitivity.PUBLIC, null, notify = false)
        val apps =
            appKnowledge(
                reads =
                    listOf(
                        AccessSummary("org.prauga.notes", "Notes", "note", 5, 2, 100),
                        AccessSummary(
                            "org.prauga.notes",
                            "Notes",
                            SignalStore.CONTEXT_TYPE,
                            1,
                            1,
                            90,
                        ),
                    ),
                stored = emptyList(),
                vocabulary = emptyMap(),
                signals =
                    mapOf(
                        "org.prauga.notes" to listOf(signal("org.prauga.notes", "Notes", "a")),
                        "org.example.shop" to
                            listOf(
                                signal("org.example.shop", "Shop", "b"),
                                signal("org.example.shop", "Shop", "c"),
                            ),
                    ),
            )
        assertEquals(listOf("Notes", "Shop"), apps.map { it.label })
        assertEquals(listOf(1, 2), apps.map { it.signals })
        assertEquals(listOf("note"), apps[0].reads.map { it.type })
    }
}
