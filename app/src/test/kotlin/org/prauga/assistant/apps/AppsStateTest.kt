// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prauga.assistant.capabilities.AppKind
import org.prauga.assistant.capabilities.AppProfile
import org.prauga.assistant.capabilities.Capability
import org.prauga.assistant.capabilities.CapabilityMap
import org.prauga.assistant.context.ContextGrant
import org.prauga.assistant.context.ContextProviderDescriptor
import org.prauga.assistant.context.ContextTypeInfo
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.platform.android.shortcuts.AppDeclared
import org.prauga.assistant.platform.android.shortcuts.DeclaredActions
import org.prauga.assistant.platform.android.shortcuts.DeclaredCapability
import org.prauga.assistant.platform.android.shortcuts.DeclaredIntent
import org.prauga.assistant.platform.android.shortcuts.DeclaredShortcut
import org.prauga.assistant.platform.binder.AppAction
import org.prauga.assistant.platform.binder.AppActions
import org.prauga.assistant.platform.binder.AppVocabulary
import org.prauga.assistant.platform.binder.ProviderComponent

class AppsStateTest {
    private val maps =
        AppProfile("app.organicmaps", "Organic Maps", AppKind.MAPS, setOf(Capability.MAP))
    private val osm = AppProfile("net.osmand", "OsmAnd", AppKind.MAPS, setOf(Capability.MAP))
    private val messagesApp =
        AppProfile(
            "org.prauga.messages",
            "Messages",
            AppKind.SOCIAL,
            setOf(Capability.TEXT, Capability.SHARE_TEXT),
        )
    private val map =
        CapabilityMap(
            listOf(maps, osm, messagesApp),
            mapOf(Capability.MAP to "net.osmand", Capability.TEXT to "org.prauga.messages"),
        )
    private val sdk =
        listOf(
            ProviderComponent("org.prauga.messages", "Service", "Messages"),
            ProviderComponent("org.prauga.notes", "Service", "Notes"),
        )

    @Test
    fun listsSdkAppsFirstThenScannedAppsEachOnce() {
        val state = appsState(map, sdk, emptyMap(), emptyMap(), DeclaredByApps())
        assertFalse(state.scanning)
        assertEquals(
            listOf("Messages", "Notes", "Organic Maps", "OsmAnd"),
            state.apps.map { it.label },
        )
        assertEquals(listOf(true, true, false, false), state.apps.map { it.supportsVeya })
    }

    @Test
    fun anAppIsOffWithActionsAllowedUntilTheUserChanges() {
        val state = appsState(map, sdk, emptyMap(), emptyMap(), DeclaredByApps())
        val notes = state.apps.first { it.packageName == "org.prauga.notes" }
        assertFalse(notes.enabled)
        assertTrue(notes.runsActions)
        assertEquals(Sensitivity.PUBLIC, notes.limit)
        assertNull(notes.declaredCeiling)
    }

    @Test
    fun showsTheGrantTheJobsAndWhatTheAppDeclared() {
        val grants =
            mapOf(
                "org.prauga.messages" to ContextGrant(true, Sensitivity.SENSITIVE, actions = false),
            )
        val declared =
            DeclaredByApps(
                actions =
                    mapOf(
                        "org.prauga.messages" to
                            AppActions(
                                "org.prauga.messages",
                                "Messages",
                                listOf(AppAction("reply", "Reply", "", emptyList(), emptyList())),
                            ),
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
                connected =
                    listOf(
                        ContextProviderDescriptor(
                            "live:org.prauga.messages",
                            "org.prauga.messages",
                            "Messages",
                            setOf("message"),
                            Sensitivity.PERSONAL,
                        ),
                    ),
            )
        val row =
            appsState(
                    map,
                    sdk,
                    grants,
                    mapOf(Capability.SHARE_TEXT to "org.prauga.messages"),
                    declared,
                )
                .apps
                .first { it.packageName == "org.prauga.messages" }
        assertTrue(row.enabled)
        assertFalse(row.runsActions)
        assertEquals(Sensitivity.SENSITIVE, row.limit)
        assertEquals(Sensitivity.PERSONAL, row.declaredCeiling)
        assertEquals(listOf("Reply"), row.actions)
        assertEquals(listOf("Messages"), row.dataTypes)
        assertEquals(
            listOf(
                AppJob(Capability.TEXT, preferred = false, phoneDefault = true),
                AppJob(Capability.SHARE_TEXT, preferred = true, phoneDefault = false),
            ),
            row.jobs,
        )
    }

    @Test
    fun saysItIsStillScanningBeforeTheFirstScan() {
        assertTrue(
            appsState(CapabilityMap.Empty, sdk, emptyMap(), emptyMap(), DeclaredByApps()).scanning,
        )
    }

    @Test
    fun listsTheShortcutsAnAppDeclaresEvenWithoutTheSdk() {
        val camera =
            AppDeclared(
                "org.cam",
                "Camera",
                1,
                DeclaredActions(
                    listOf(
                        DeclaredShortcut(
                            "selfie",
                            "Selfie",
                            listOf(DeclaredIntent(null, null, null, "cam://selfie")),
                        ),
                    ),
                    emptyList(),
                ),
            )
        val state =
            appsState(map, sdk, emptyMap(), emptyMap(), DeclaredByApps(shortcuts = listOf(camera)))
        val row = state.apps.single { it.packageName == "org.cam" }
        assertEquals("Camera", row.label)
        assertEquals(listOf("Selfie"), row.shortcuts)
        assertFalse(row.supportsVeya)
    }

    @Test
    fun namesTheAppActionsAnAppDeclares() {
        val fit =
            AppDeclared(
                "org.fit",
                "FitRun",
                1,
                DeclaredActions(
                    emptyList(),
                    listOf(
                        DeclaredCapability("actions.intent.START_EXERCISE", emptyList()),
                        DeclaredCapability("custom.actions.intent.UNKNOWN", emptyList()),
                    ),
                ),
            )
        val state =
            appsState(
                map,
                sdk,
                emptyMap(),
                emptyMap(),
                DeclaredByApps(
                    shortcuts = listOf(fit),
                    appActionNames = mapOf("actions.intent.START_EXERCISE" to "Start a workout"),
                ),
            )
        assertEquals(
            listOf("Start a workout"),
            state.apps.single { it.packageName == "org.fit" }.appActions,
        )
    }
}
