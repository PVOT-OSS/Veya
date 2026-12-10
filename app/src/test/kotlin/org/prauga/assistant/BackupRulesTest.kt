// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import android.app.Application
import androidx.annotation.XmlRes
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.memory.MemoryEngine
import org.prauga.assistant.platform.binder.ActionStore
import org.prauga.assistant.platform.binder.SignalStore
import org.prauga.assistant.platform.binder.VocabularyStore
import org.prauga.assistant.suggest.SuggestedSignals
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BackupRulesTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private val personal =
        setOf(
            DATABASE to MemoryEngine.DATABASE,
            DATABASE to MemoryEngine.DATABASE + "-wal",
            DATABASE to MemoryEngine.DATABASE + "-shm",
            DATABASE to MemoryEngine.DATABASE + "-journal",
            SHARED_PREFERENCES to SignalStore.FILE + XML,
            SHARED_PREFERENCES to VocabularyStore.FILE + XML,
            SHARED_PREFERENCES to ActionStore.FILE + XML,
            SHARED_PREFERENCES to SuggestedSignals.FILE + XML,
        )

    private fun excluded(@XmlRes rules: Int): Map<String, Set<Pair<String, String>>> {
        val sections = LinkedHashMap<String, MutableSet<Pair<String, String>>>()
        var section = ""
        val parser = context.resources.getXml(rules)
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            when (parser.name) {
                "exclude" ->
                    sections.getOrPut(section) { LinkedHashSet() } +=
                        parser.getAttributeValue(null, "domain") to
                            parser.getAttributeValue(null, "path")
                "include" -> error("Only exclusions: everything else is the user's settings")
                else -> section = parser.name
            }
        }
        return sections
    }

    @Test
    fun personalDataStaysOutOfCloudBackupAndTransfers() {
        val sections = excluded(R.xml.data_extraction_rules)
        assertEquals(setOf("cloud-backup", "device-transfer"), sections.keys)
        sections.forEach { (name, paths) ->
            assertTrue("$name keeps $personal out", paths.containsAll(personal))
        }
    }

    @Test
    fun olderAndroidBackupsLeaveOutTheSame() {
        val legacy = excluded(R.xml.backup_rules).values.single()
        assertTrue(legacy.containsAll(personal))
        assertEquals(
            excluded(R.xml.data_extraction_rules).getValue("cloud-backup"),
            legacy,
        )
    }

    private companion object {
        const val DATABASE = "database"
        const val SHARED_PREFERENCES = "sharedpref"
        const val XML = ".xml"
    }
}
