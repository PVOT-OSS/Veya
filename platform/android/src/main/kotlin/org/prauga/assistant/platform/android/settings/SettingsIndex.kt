// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.settings

import android.database.Cursor

/**
 * One setting from the phone's settings index: what Settings search lists. [screen] is the page it
 * sits on, [key] what Settings highlights there, and either [action] (with its target) or
 * [fragment] opens it.
 */
data class SettingEntry(
    val title: String,
    val provider: String,
    val summary: String? = null,
    val keywords: List<String> = emptyList(),
    val screen: String? = null,
    val key: String? = null,
    val action: String? = null,
    val targetPackage: String? = null,
    val targetClass: String? = null,
    val fragment: String? = null,
)

/** The settings every app indexes for Settings search; only a privileged app may read them. */
fun interface SettingsIndex {
    /** Calls other apps' providers: not on the main thread. */
    fun read(): List<SettingEntry>

    companion object {
        val NONE = SettingsIndex { emptyList() }
    }
}

/**
 * Reads the rows of AOSP's `SearchIndexablesContract`, which is a system API: its column names are
 * part of the contract, so they are spelled out here.
 */
object IndexableRows {
    const val RAW = "settings/indexables_raw"
    const val DYNAMIC_RAW = "settings/dynamic_indexables_raw"
    const val XML = "settings/indexables_xml_res"
    const val HIDDEN = "settings/non_indexables_key"

    const val TITLE = "title"
    const val SUMMARY = "summaryOn"
    const val KEYWORDS = "keywords"
    const val SCREEN = "screenTitle"
    const val KEY = "key"
    const val CLASS_NAME = "className"
    const val ACTION = "intentAction"
    const val TARGET_PACKAGE = "intentTargetPackage"
    const val TARGET_CLASS = "intentTargetClass"
    const val XML_RES = "xmlResId"

    /** A raw row, or null without a title. */
    fun raw(cursor: Cursor, provider: String): SettingEntry? {
        val title = cursor.text(TITLE) ?: return null
        return SettingEntry(
            title = title,
            provider = provider,
            summary = cursor.text(SUMMARY),
            keywords = keywords(cursor.text(KEYWORDS)),
            screen = cursor.text(SCREEN),
            key = cursor.text(KEY),
            action = cursor.text(ACTION),
            targetPackage = cursor.text(TARGET_PACKAGE),
            targetClass = cursor.text(TARGET_CLASS),
            fragment = cursor.text(CLASS_NAME),
        )
    }

    /** Where a preference screen's XML lives and what opens it. */
    data class XmlScreen(
        val resId: Int,
        val action: String?,
        val targetPackage: String?,
        val targetClass: String?,
        val fragment: String?,
    )

    fun xml(cursor: Cursor): XmlScreen? {
        val at = cursor.getColumnIndex(XML_RES)
        if (at < 0 || cursor.isNull(at)) return null
        val resId = cursor.getInt(at)
        if (resId == 0) return null
        return XmlScreen(
            resId,
            cursor.text(ACTION),
            cursor.text(TARGET_PACKAGE),
            cursor.text(TARGET_CLASS),
            cursor.text(CLASS_NAME),
        )
    }

    fun hidden(cursor: Cursor): String? = cursor.text(KEY)

    /** Settings write keywords as one comma-separated string. */
    fun keywords(text: String?): List<String> =
        text?.split(',', ';')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

    private fun Cursor.text(column: String): String? {
        val at = getColumnIndex(column)
        if (at < 0 || isNull(at)) return null
        return getString(at)?.trim()?.takeIf { it.isNotEmpty() }
    }
}
