// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.settings

import org.xmlpull.v1.XmlPullParser

/**
 * Reads a preference screen an app indexes for Settings search; [text] resolves an attribute by its
 * name in any namespace, as Settings mixes `android:` and its own.
 */
class PreferenceXml(private val text: (XmlPullParser, String) -> String?) {
    fun read(parser: XmlPullParser, screen: IndexableRows.XmlScreen, provider: String) = buildList {
        var title: String? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                if (parser.depth == 1) title = text(parser, TITLE)
                else entry(parser, title, screen, provider)?.let(::add)
            }
            event = parser.next()
        }
    }

    private fun entry(
        parser: XmlPullParser,
        screenTitle: String?,
        screen: IndexableRows.XmlScreen,
        provider: String,
    ): SettingEntry? {
        // A category is a heading on the page, not a setting.
        if (parser.name.endsWith(CATEGORY) || text(parser, SEARCHABLE) == "false") return null
        val title = text(parser, TITLE)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return SettingEntry(
            title = title,
            provider = provider,
            summary = text(parser, SUMMARY),
            keywords = IndexableRows.keywords(text(parser, KEYWORDS)),
            screen = screenTitle,
            key = text(parser, KEY),
            action = screen.action,
            targetPackage = screen.targetPackage,
            targetClass = screen.targetClass,
            fragment = screen.fragment,
        )
    }

    private companion object {
        const val TITLE = "title"
        const val SUMMARY = "summary"
        const val KEYWORDS = "keywords"
        const val KEY = "key"
        const val SEARCHABLE = "searchable"
        const val CATEGORY = "PreferenceCategory"
    }
}
