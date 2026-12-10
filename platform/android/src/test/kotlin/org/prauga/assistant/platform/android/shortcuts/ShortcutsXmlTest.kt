// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.shortcuts

import android.app.Application
import android.util.Xml
import java.io.StringReader
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ShortcutsXmlTest {
    private fun attribute(parser: XmlPullParser, name: String): String? =
        (0 until parser.attributeCount)
            .firstOrNull { parser.getAttributeName(it).substringAfter(':') == name }
            ?.let(parser::getAttributeValue)

    private val reader =
        ShortcutsXml(::attribute) { parser, name -> attribute(parser, name)?.split('|').orEmpty() }

    private fun read(xml: String): DeclaredActions {
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(xml))
        return reader.read(parser)
    }

    @Test
    fun readsShortcutsAndCapabilitiesWithTheirIntents() {
        val actions =
            read(
                """
                <shortcuts xmlns:android="http://schemas.android.com/apk/res/android"
                    xmlns:app="http://schemas.android.com/apk/res-auto">
                  <capability android:name="actions.intent.START_EXERCISE"
                      app:queryPatterns="start a ${'$'}name workout|go for a ${'$'}name">
                    <intent android:action="android.intent.action.VIEW"
                        android:targetPackage="org.fit" android:targetClass="org.fit.Start">
                      <url-template android:value="fit://start{?type}" />
                      <parameter android:name="exercise.name" android:key="type" android:required="true" />
                      <extra android:key="source" android:value="assistant" />
                    </intent>
                  </capability>
                  <shortcut android:shortcutId="run" android:shortcutShortLabel="Start a run">
                    <intent android:action="android.intent.action.VIEW" android:data="fit://run" />
                    <categories android:name="android.shortcut.conversation" />
                  </shortcut>
                  <shortcut android:shortcutId="off" android:enabled="false"
                      android:shortcutShortLabel="Hidden">
                    <intent android:action="android.intent.action.VIEW" />
                  </shortcut>
                  <shortcut android:shortcutId="nolabel">
                    <intent android:action="android.intent.action.VIEW" />
                  </shortcut>
                </shortcuts>
                """
                    .trimIndent(),
            )
        assertEquals(
            listOf(
                DeclaredShortcut(
                    "run",
                    "Start a run",
                    listOf(DeclaredIntent("android.intent.action.VIEW", null, null, "fit://run")),
                ),
            ),
            actions.shortcuts,
        )
        val capability = actions.capabilities.single()
        assertEquals("actions.intent.START_EXERCISE", capability.name)
        assertEquals(listOf("start a \$name workout", "go for a \$name"), capability.queryPatterns)
        assertEquals(
            DeclaredIntent(
                "android.intent.action.VIEW",
                "org.fit",
                "org.fit.Start",
                null,
                "fit://start{?type}",
                listOf(DeclaredParameter("exercise.name", "type", required = true)),
                mapOf("source" to "assistant"),
            ),
            capability.intents.single(),
        )
    }

    @Test
    fun boundShortcutsAreInventoryEvenWithoutAnIntent() {
        val actions =
            read(
                """
                <shortcuts xmlns:android="http://schemas.android.com/apk/res/android">
                  <shortcut android:shortcutId="BALANCE" android:enabled="false"
                      android:shortcutShortLabel="Balance">
                    <capability-binding android:key="actions.intent.OPEN_APP_FEATURE">
                      <parameter-binding android:key="feature" android:value="funds|balance" />
                    </capability-binding>
                  </shortcut>
                  <shortcut android:shortcutId="pay" android:shortcutShortLabel="Pay">
                    <intent android:action="android.intent.action.VIEW" android:data="bank://pay" />
                    <capability-binding android:key="actions.intent.OPEN_APP_FEATURE">
                      <parameter-binding android:key="feature" />
                    </capability-binding>
                  </shortcut>
                  <shortcut android:shortcutId="nolabel">
                    <capability-binding android:key="actions.intent.OPEN_APP_FEATURE">
                      <parameter-binding android:key="feature" android:value="x" />
                    </capability-binding>
                  </shortcut>
                </shortcuts>
                """
                    .trimIndent(),
            )
        assertEquals(listOf("pay"), actions.shortcuts.map { it.id })
        assertEquals(
            listOf(
                InventoryItem(
                    "actions.intent.OPEN_APP_FEATURE",
                    "feature",
                    "BALANCE",
                    listOf("Balance", "funds", "balance"),
                ),
                InventoryItem("actions.intent.OPEN_APP_FEATURE", "feature", "pay", listOf("Pay")),
            ),
            actions.inventory,
        )
    }

    @Test
    fun anEmptyFileHasNothing() {
        assertEquals(DeclaredActions(emptyList(), emptyList()), read("<shortcuts />"))
    }
}
