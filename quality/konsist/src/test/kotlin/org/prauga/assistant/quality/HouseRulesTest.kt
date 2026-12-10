// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.quality

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.verify.assertFalse
import com.lemonappdev.konsist.api.verify.assertTrue
import org.junit.Test

/** Veya's code rules that the compiler and Lint don't check. */
class HouseRulesTest {
    private val scope = Konsist.scopeFromProject()

    /** Types are imported, never written out as `org.example.Type` in code. */
    @Test
    fun codeNeverSpellsOutAFullyQualifiedName() {
        scope.files.assertFalse { file ->
            file.text
                .lineSequence()
                .filterNot { it.startsWith("package ") || it.startsWith("import ") }
                .map(::code)
                .any(QUALIFIED::containsMatchIn)
        }
    }

    @Test
    fun logsGoThroughTimber() {
        scope.files.assertFalse { file -> file.hasImport { it.name == "android.util.Log" } }
    }

    @Test
    fun viewModelsAreNamedSoAndMadeByHilt() {
        scope
            .classes()
            .filter { cls -> cls.parents().any { it.name == VIEW_MODEL } }
            .assertTrue {
                it.name.endsWith(VIEW_MODEL) && it.hasAnnotationWithName(HILT_VIEW_MODEL)
            }
    }

    @Test
    fun intentHandlersAreNamedHandlerOrCommand() {
        scope
            .classes()
            .filter { cls -> cls.parents().any { it.name == INTENT_HANDLER } }
            .assertTrue { it.name.endsWith(HANDLER) || it.name.endsWith(COMMAND) }
    }

    private companion object {
        const val VIEW_MODEL = "ViewModel"
        const val HILT_VIEW_MODEL = "HiltViewModel"
        const val INTENT_HANDLER = "IntentHandler"
        const val HANDLER = "Handler"
        const val COMMAND = "Command"

        /** A package path then a capitalised type, as in `org.prauga.assistant.Foo`. */
        val QUALIFIED =
            Regex(
                """\b(?:org|com|android|androidx|java|javax|kotlinx|dagger)""" +
                    """(?:\.[a-z][a-z0-9_]*)+\.[A-Z]""",
            )

        /** [line] without string literals and comments, which may name types freely. */
        fun code(line: String): String =
            line.replace(Regex(""""(?:[^"\\]|\\.)*""""), "\"\"").substringBefore("//").let {
                val start = it.trimStart()
                if (start.startsWith("*") || start.startsWith("/*")) "" else it
            }
    }
}
