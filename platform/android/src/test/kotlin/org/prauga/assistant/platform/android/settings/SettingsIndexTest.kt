// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.settings

import android.app.Application
import android.database.MatrixCursor
import android.util.Xml
import java.io.StringReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SettingsIndexTest {
    @Test
    fun readsARawRow() {
        val cursor =
            MatrixCursor(
                arrayOf(
                    IndexableRows.TITLE,
                    IndexableRows.SUMMARY,
                    IndexableRows.KEYWORDS,
                    IndexableRows.SCREEN,
                    IndexableRows.KEY,
                    IndexableRows.CLASS_NAME,
                    IndexableRows.ACTION,
                ),
            )
        cursor.addRow(
            arrayOf(
                "Night Light",
                "Tint the screen amber",
                "yellow, warm,  ",
                "Display",
                "night_display",
                "org.settings.NightDisplaySettings",
                null,
            ),
        )
        cursor.addRow(arrayOf(" ", null, null, null, null, null, null))
        cursor.moveToFirst()
        assertEquals(
            SettingEntry(
                title = "Night Light",
                provider = "org.settings",
                summary = "Tint the screen amber",
                keywords = listOf("yellow", "warm"),
                screen = "Display",
                key = "night_display",
                fragment = "org.settings.NightDisplaySettings",
            ),
            IndexableRows.raw(cursor, "org.settings"),
        )
        cursor.moveToNext()
        assertNull(IndexableRows.raw(cursor, "org.settings"))
    }

    @Test
    fun readsWhereAScreensXmlIsAndWhatOpensIt() {
        val cursor =
            MatrixCursor(
                arrayOf(IndexableRows.XML_RES, IndexableRows.ACTION, IndexableRows.TARGET_PACKAGE),
            )
        cursor.addRow(arrayOf<Any?>(42, "android.settings.DISPLAY_SETTINGS", "org.settings"))
        cursor.addRow(arrayOf<Any?>(0, null, null))
        cursor.moveToFirst()
        assertEquals(
            IndexableRows.XmlScreen(
                42,
                "android.settings.DISPLAY_SETTINGS",
                "org.settings",
                null,
                null,
            ),
            IndexableRows.xml(cursor),
        )
        cursor.moveToNext()
        assertNull(IndexableRows.xml(cursor))
    }

    @Test
    fun readsAPreferenceScreensSearchableSettings() {
        val parser = Xml.newPullParser()
        parser.setInput(
            StringReader(
                """
                <PreferenceScreen xmlns:android="http://schemas.android.com/apk/res/android"
                    xmlns:settings="http://schemas.android.com/apk/res-auto"
                    android:title="Display">
                  <PreferenceCategory android:title="Brightness">
                    <Preference android:key="auto_brightness" android:title="Adaptive brightness"
                        android:summary="Adjusts to the light" settings:keywords="auto, light" />
                  </PreferenceCategory>
                  <Preference android:key="hidden" android:title="Hidden" settings:searchable="false" />
                  <Preference android:key="untitled" />
                </PreferenceScreen>
                """
                    .trimIndent(),
            ),
        )
        val screen =
            IndexableRows.XmlScreen(1, "android.settings.DISPLAY_SETTINGS", null, null, null)
        val entries = PreferenceXml(::attribute).read(parser, screen, "org.settings")
        assertEquals(
            listOf(
                SettingEntry(
                    title = "Adaptive brightness",
                    provider = "org.settings",
                    summary = "Adjusts to the light",
                    keywords = listOf("auto", "light"),
                    screen = "Display",
                    key = "auto_brightness",
                    action = "android.settings.DISPLAY_SETTINGS",
                ),
            ),
            entries,
        )
    }

    private fun attribute(parser: XmlPullParser, name: String): String? =
        (0 until parser.attributeCount)
            .firstOrNull { parser.getAttributeName(it).substringAfter(':') == name }
            ?.let(parser::getAttributeValue)
}
