// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.shortcuts

import org.xmlpull.v1.XmlPullParser

/** One intent a shortcut or capability starts. */
data class DeclaredIntent(
    val action: String?,
    val targetPackage: String?,
    val targetClass: String?,
    val data: String?,
    /** An RFC 6570 template such as `app://order{?item}`; the parameters fill it. */
    val urlTemplate: String? = null,
    val parameters: List<DeclaredParameter> = emptyList(),
    val extras: Map<String, String> = emptyMap(),
)

/** A capability parameter: [name] as the capability calls it, [key] as the intent carries it. */
data class DeclaredParameter(val name: String, val key: String, val required: Boolean)

/** A static shortcut from an app's `shortcuts.xml`. */
data class DeclaredShortcut(val id: String, val label: String, val intents: List<DeclaredIntent>)

/** An App Actions capability, with the app's own example requests when it gives them. */
data class DeclaredCapability(
    val name: String,
    val intents: List<DeclaredIntent>,
    val queryPatterns: List<String> = emptyList(),
)

data class DeclaredActions(
    val shortcuts: List<DeclaredShortcut>,
    val capabilities: List<DeclaredCapability>,
)

/**
 * Reads an app's `shortcuts.xml`; [text] resolves a string attribute and [texts] a string array
 * one.
 */
class ShortcutsXml(
    private val text: (XmlPullParser, String) -> String?,
    private val texts: (XmlPullParser, String) -> List<String>,
) {
    fun read(parser: XmlPullParser): DeclaredActions {
        val shortcuts = ArrayList<DeclaredShortcut>()
        val capabilities = ArrayList<DeclaredCapability>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.depth == 2) {
                when (parser.name) {
                    SHORTCUT -> shortcut(parser)?.let(shortcuts::add)
                    CAPABILITY -> capability(parser)?.let(capabilities::add)
                }
            }
            event = parser.next()
        }
        return DeclaredActions(shortcuts, capabilities)
    }

    private fun shortcut(parser: XmlPullParser): DeclaredShortcut? {
        val id = text(parser, "shortcutId")
        val label = text(parser, "shortcutShortLabel")
        val enabled = text(parser, "enabled") != "false"
        val intents = children(parser) { if (it.name == INTENT) intent(it) else null }
        if (id == null || label == null || !enabled || intents.isEmpty()) return null
        return DeclaredShortcut(id, label, intents)
    }

    private fun capability(parser: XmlPullParser): DeclaredCapability? {
        val name = text(parser, "name") ?: return null
        val patterns = texts(parser, "queryPatterns")
        val intents = children(parser) { if (it.name == INTENT) intent(it) else null }
        if (intents.isEmpty()) return null
        return DeclaredCapability(name, intents, patterns)
    }

    private fun intent(parser: XmlPullParser): DeclaredIntent {
        val action = text(parser, "action")
        val targetPackage = text(parser, "targetPackage")
        val targetClass = text(parser, "targetClass")
        val data = text(parser, "data")
        var template: String? = null
        val parameters = ArrayList<DeclaredParameter>()
        val extras = LinkedHashMap<String, String>()
        children(parser) { child ->
            when (child.name) {
                URL_TEMPLATE -> template = text(child, "value")
                PARAMETER -> {
                    val name = text(child, "name")
                    val key = text(child, "key")
                    if (name != null && key != null) {
                        parameters +=
                            DeclaredParameter(name, key, text(child, "required") == "true")
                    }
                }
                EXTRA -> {
                    val key = text(child, "key")
                    val value = text(child, "value")
                    if (key != null && value != null) extras[key] = value
                }
            }
            null
        }
        return DeclaredIntent(
            action,
            targetPackage,
            targetClass,
            data,
            template,
            parameters,
            extras,
        )
    }

    /** [read]'s results for each direct child of the current tag, leaving the parser at its end. */
    private fun <T> children(parser: XmlPullParser, read: (XmlPullParser) -> T?): List<T> {
        val depth = parser.depth
        val out = ArrayList<T>()
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && parser.depth == depth) break
            if (event == XmlPullParser.START_TAG && parser.depth == depth + 1) {
                read(parser)?.let(out::add)
            }
        }
        return out
    }

    private companion object {
        const val SHORTCUT = "shortcut"
        const val CAPABILITY = "capability"
        const val INTENT = "intent"
        const val URL_TEMPLATE = "url-template"
        const val PARAMETER = "parameter"
        const val EXTRA = "extra"
    }
}
