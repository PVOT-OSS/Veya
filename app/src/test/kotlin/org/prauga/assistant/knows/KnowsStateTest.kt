// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.knows

import org.junit.Assert.assertEquals
import org.junit.Test
import org.prauga.assistant.context.ContextTypeInfo
import org.prauga.assistant.memory.AccessSummary
import org.prauga.assistant.memory.StoredSummary
import org.prauga.assistant.platform.binder.AppVocabulary

class KnowsStateTest {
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
                            )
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
}
