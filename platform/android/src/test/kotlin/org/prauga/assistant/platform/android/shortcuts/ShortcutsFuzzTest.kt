// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.shortcuts

import android.app.Application
import android.net.Uri
import android.util.Xml
import java.io.StringReader
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

/**
 * Other apps write the `shortcuts.xml` Veya reads and the templates it fills, so random ones, from
 * fixed seeds, must never crash it, slow it down or grow without bound.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ShortcutsFuzzTest {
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
    fun randomShortcutFilesReadWithinTheirLimits() {
        val random = Random(SEED)
        val started = System.nanoTime()
        repeat(DOCUMENTS) {
            val actions = read(document(random))
            assertTrue(actions.shortcuts.size <= ShortcutsXml.MAX_SHORTCUTS)
            assertTrue(actions.capabilities.size <= ShortcutsXml.MAX_CAPABILITIES)
            assertTrue(actions.inventory.size <= ShortcutsXml.MAX_INVENTORY)
            actions.shortcuts.forEach { shortcut ->
                assertTrue(shortcut.label.length <= ShortcutsXml.MAX_TEXT_CHARS)
                assertTrue(shortcut.intents.size <= ShortcutsXml.MAX_INTENTS)
            }
            actions.capabilities.forEach { capability ->
                assertTrue(capability.intents.size <= ShortcutsXml.MAX_INTENTS)
                capability.intents.forEach { intent ->
                    assertTrue(intent.parameters.size <= ShortcutsXml.MAX_PARAMETERS)
                    assertTrue(intent.extras.size <= ShortcutsXml.MAX_PARAMETERS)
                }
            }
            actions.inventory.forEach { item ->
                assertTrue(item.names.size <= ShortcutsXml.MAX_NAMES)
                assertTrue(item.names.all { it.length <= ShortcutsXml.MAX_TEXT_CHARS })
            }
        }
        assertTrue(System.nanoTime() - started < BUDGET_NANOS)
    }

    @Test
    fun aHugeShortcutFileIsCut() {
        val xml = buildString {
            append("<shortcuts>")
            repeat(HUGE) { i ->
                append(
                    "<shortcut shortcutId=\"s$i\" shortcutShortLabel=\"${"x".repeat(i % 500)}\">",
                )
                append("<intent action=\"android.intent.action.VIEW\" data=\"app://$i\"/>")
                append("<capability-binding key=\"actions.intent.OPEN\">")
                repeat(NAMES) { n -> append("<parameter-binding key=\"p\" value=\"n$n\"/>") }
                append("</capability-binding></shortcut>")
                append("<capability name=\"c$i\"><intent action=\"a\"/></capability>")
            }
            append("</shortcuts>")
        }
        val actions = read(xml)
        assertEquals(ShortcutsXml.MAX_SHORTCUTS, actions.shortcuts.size)
        assertEquals(ShortcutsXml.MAX_CAPABILITIES, actions.capabilities.size)
        assertEquals(ShortcutsXml.MAX_INVENTORY, actions.inventory.size)
    }

    @Test
    fun randomTemplatesAndValuesExpandWithoutBreakingOut() {
        val random = Random(SEED)
        repeat(TEMPLATES) {
            val template = random.template()
            val values = List(random.nextInt(4)) { random.name() to random.text(40) }.toMap()
            val expanded = CapabilityIntent.expand(template, values)
            Uri.parse(expanded)
            val intent =
                DeclaredIntent(
                    action = random.text(20).ifEmpty { null },
                    targetPackage = "org.fit",
                    targetClass = null,
                    data = null,
                    urlTemplate = template,
                    parameters =
                        values.keys.map { DeclaredParameter(it, it, random.nextBoolean()) },
                )
            assertEquals("org.fit", CapabilityIntent.build(intent, values).`package`)
        }
    }

    @Test
    fun aValueNeverAddsPartsToTheLink() {
        val random = Random(SEED)
        repeat(TEMPLATES) {
            val value = random.text(60)
            val expanded =
                CapabilityIntent.expand("app://fit/run/{name}{?type}", mapOf("name" to value))
            assertEquals("app://fit/run/" + Uri.encode(value), expanded)
            val uri = Uri.parse(expanded)
            assertEquals("fit", uri.host)
            assertEquals(null, uri.query)
            assertEquals(null, uri.fragment)
        }
    }

    private fun document(random: Random): String = buildString {
        append("<shortcuts>")
        repeat(random.nextInt(ELEMENTS)) { element(random, depth = 2) }
        append("</shortcuts>")
    }

    private fun StringBuilder.element(random: Random, depth: Int) {
        val tag = if (random.nextInt(8) == 0) random.name() else TAGS.random(random)
        append('<').append(tag)
        repeat(random.nextInt(ATTRIBUTES)) {
            val name =
                if (random.nextInt(6) == 0) random.name() else NAMES_OF_ATTRIBUTES.random(random)
            append(' ')
                .append(name)
                .append("=\"")
                .append(escape(random.attributeValue()))
                .append('"')
        }
        append('>')
        if (depth < MAX_DEPTH) repeat(random.nextInt(CHILDREN)) { element(random, depth + 1) }
        if (random.nextInt(4) == 0) append(escape(random.text(20)))
        append("</").append(tag).append('>')
    }

    private fun Random.attributeValue(): String =
        when (nextInt(5)) {
            0 -> "true"
            1 -> "false"
            2 -> template()
            3 -> List(nextInt(4)) { text(10) }.joinToString("|")
            else -> text(MAX_VALUE_CHARS)
        }

    private fun Random.template(): String = buildString {
        append(listOf("app://x/", "https://example.org/", "", "{").random(this@template))
        repeat(nextInt(5)) {
            when (nextInt(4)) {
                0 ->
                    append('{')
                        .append(listOf("", "?", "&", "+", "#").random(this@template))
                        .append(List(nextInt(3) + 1) { name() }.joinToString(","))
                        .append('}')
                1 -> append(text(8))
                2 -> append("{}")
                else -> append(listOf("{", "}", "{?", "{&,}", "{,,}").random(this@template))
            }
        }
    }

    private fun Random.name(): String =
        List(nextInt(1, 8)) { ('a'..'z').random(this) }.joinToString("")

    /** Random text in every plane, with the characters links and templates treat specially. */
    private fun Random.text(max: Int): String = buildString {
        repeat(nextInt(max + 1)) {
            val point =
                when (nextInt(5)) {
                    0 -> nextInt(0x20, 0x7F)
                    1 -> SPECIAL.random(this@text).code
                    2 -> nextInt(0xA0, 0xD800)
                    3 -> nextInt(0xE000, 0xFFFE)
                    else -> nextInt(0x10000, 0x110000)
                }
            appendCodePoint(point)
        }
    }

    private fun escape(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;").replace(">", "&gt;")

    private companion object {
        const val SEED = 0x5EED_0001L
        const val DOCUMENTS = 400
        const val TEMPLATES = 2_000
        const val ELEMENTS = 12
        const val CHILDREN = 5
        const val ATTRIBUTES = 6
        const val MAX_DEPTH = 5
        const val MAX_VALUE_CHARS = 300
        const val HUGE = 2_000
        const val NAMES = 30
        const val BUDGET_NANOS = 20_000_000_000L
        const val SPECIAL = "{}?&,=/#%:|'\\ \t"
        val TAGS =
            listOf(
                "shortcut",
                "capability",
                "intent",
                "url-template",
                "parameter",
                "extra",
                "capability-binding",
                "parameter-binding",
                "categories",
            )
        val NAMES_OF_ATTRIBUTES =
            listOf(
                "shortcutId",
                "shortcutShortLabel",
                "enabled",
                "name",
                "queryPatterns",
                "action",
                "targetPackage",
                "targetClass",
                "data",
                "value",
                "key",
                "required",
            )
    }
}
