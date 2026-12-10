// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.shortcuts

import org.xmlpull.v1.XmlPullParser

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

data class DeclaredShortcut(val id: String, val label: String, val intents: List<DeclaredIntent>)

/** An App Actions capability, with the app's own example requests when it gives them. */
data class DeclaredCapability(
    val name: String,
    val intents: List<DeclaredIntent>,
    val queryPatterns: List<String> = emptyList(),
)

/**
 * A value an app lists for a capability's parameter (inline inventory): the user says one of
 * [names], and the app gets [id], its shortcut's id.
 */
data class InventoryItem(
    val capability: String,
    val parameter: String,
    val id: String,
    val names: List<String>,
)

data class DeclaredActions(
    val shortcuts: List<DeclaredShortcut>,
    val capabilities: List<DeclaredCapability>,
    val inventory: List<InventoryItem> = emptyList(),
) {
    /**
     * Only what opens [packageName] itself. Veya starts these intents as Veya, so one naming
     * another package could open Veya's own private screens, or another app with Veya's
     * permissions, for whichever app declared it.
     */
    fun ownedBy(packageName: String): DeclaredActions {
        fun own(intent: DeclaredIntent) =
            intent.targetPackage == null || intent.targetPackage == packageName
        val owned = capabilities.mapNotNull { capability ->
            val intents = capability.intents.filter(::own)
            if (intents.isEmpty()) null else capability.copy(intents = intents)
        }
        val names = owned.mapTo(HashSet()) { it.name }
        return DeclaredActions(
            shortcuts.filter { shortcut -> shortcut.intents.all(::own) },
            owned,
            inventory.filter { it.capability in names },
        )
    }
}

/**
 * Reads an app's `shortcuts.xml`; [text] resolves a string attribute and [texts] a string array
 * one. Any app writes these files, so what is kept of each is capped.
 */
class ShortcutsXml(
    private val text: (XmlPullParser, String) -> String?,
    private val texts: (XmlPullParser, String) -> List<String>,
) {
    fun read(parser: XmlPullParser): DeclaredActions {
        val shortcuts = ArrayList<DeclaredShortcut>()
        val capabilities = ArrayList<DeclaredCapability>()
        val inventory = ArrayList<InventoryItem>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.depth == 2) {
                when (parser.name) {
                    SHORTCUT ->
                        if (shortcuts.size < MAX_SHORTCUTS) shortcut(parser, shortcuts, inventory)
                    CAPABILITY ->
                        if (capabilities.size < MAX_CAPABILITIES) {
                            capability(parser)?.let(capabilities::add)
                        }
                }
            }
            event = parser.next()
        }
        return DeclaredActions(shortcuts, capabilities, inventory)
    }

    /**
     * A shortcut the user can open needs an intent and to be enabled; one bound to a capability is
     * an inventory item either way, as apps hide those from the launcher.
     */
    private fun shortcut(
        parser: XmlPullParser,
        shortcuts: MutableList<DeclaredShortcut>,
        inventory: MutableList<InventoryItem>,
    ) {
        val id = text(parser, "shortcutId")?.take(MAX_TEXT_CHARS)
        val label = text(parser, "shortcutShortLabel")?.take(MAX_TEXT_CHARS)
        val enabled = text(parser, "enabled") != "false"
        val intents = ArrayList<DeclaredIntent>()
        val bindings = ArrayList<InventoryItem>()
        children(parser) { child ->
            when (child.name) {
                INTENT -> if (intents.size < MAX_INTENTS) intents += intent(child)
                BINDING -> if (id != null && label != null) bindings += binding(child, id, label)
            }
            null
        }
        if (id == null || label == null) return
        if (enabled && intents.isNotEmpty()) shortcuts += DeclaredShortcut(id, label, intents)
        inventory += bindings.take(MAX_INVENTORY - inventory.size)
    }

    private fun binding(parser: XmlPullParser, id: String, label: String): List<InventoryItem> {
        val capability = text(parser, "key") ?: return emptyList()
        return children(parser) { child ->
            val parameter = text(child, "key")
            if (child.name != PARAMETER_BINDING || parameter == null) return@children null
            val synonyms = texts(child, "value").ifEmpty { listOfNotNull(text(child, "value")) }
            val names = (listOf(label) + synonyms).map { it.take(MAX_TEXT_CHARS) }.distinct()
            InventoryItem(capability, parameter, id, names.take(MAX_NAMES))
        }
    }

    private fun capability(parser: XmlPullParser): DeclaredCapability? {
        val name = text(parser, "name") ?: return null
        val patterns = texts(parser, "queryPatterns").take(MAX_NAMES)
        val intents =
            children(parser) { if (it.name == INTENT) intent(it) else null }.take(MAX_INTENTS)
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
                    if (name != null && key != null && parameters.size < MAX_PARAMETERS) {
                        parameters +=
                            DeclaredParameter(name, key, text(child, "required") == "true")
                    }
                }
                EXTRA -> {
                    val key = text(child, "key")
                    val value = text(child, "value")
                    if (key != null && value != null && extras.size < MAX_PARAMETERS) {
                        extras[key] = value
                    }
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

    companion object {
        const val MAX_SHORTCUTS = 64
        const val MAX_CAPABILITIES = 64
        const val MAX_INVENTORY = 512
        const val MAX_INTENTS = 8
        const val MAX_PARAMETERS = 16
        const val MAX_NAMES = 32
        const val MAX_TEXT_CHARS = 100

        private const val SHORTCUT = "shortcut"
        private const val CAPABILITY = "capability"
        private const val INTENT = "intent"
        private const val URL_TEMPLATE = "url-template"
        private const val PARAMETER = "parameter"
        private const val EXTRA = "extra"
        private const val BINDING = "capability-binding"
        private const val PARAMETER_BINDING = "parameter-binding"
    }
}
