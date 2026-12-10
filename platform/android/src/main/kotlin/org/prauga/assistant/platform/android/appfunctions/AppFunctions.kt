// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.appfunctions

import java.util.Locale

/**
 * An app function another app declares (Android's AppFunctions): [id] as the app names it, [label]
 * the words Veya matches and shows, and the app's own [description] when it gives one.
 */
data class DeclaredFunction(
    val packageName: String,
    val appLabel: String,
    val id: String,
    val label: String,
    val description: String? = null,
    val schema: String? = null,
)

sealed interface FunctionResult {
    /** [said] is the app's answer when it returned text. */
    data class Done(val said: String?) : FunctionResult

    /** The function wants details Veya can't give it. */
    data object NeedsMore : FunctionResult

    data object Refused : FunctionResult

    data object Gone : FunctionResult

    data object Failed : FunctionResult

    companion object {
        /** Long enough for a sentence Veya can say; an app's reply is its words, not a document. */
        const val MAX_REPLY = 280
        private val SPACE = Regex("\\s+")

        /** The app's reply on one line, cut to [MAX_REPLY], or null when it said nothing. */
        fun tidy(said: String): String? =
            said.replace(SPACE, " ").trim().take(MAX_REPLY).takeIf { it.isNotEmpty() }
    }
}

/** The app functions on the phone, as only a privileged build of Veya can list and run them. */
interface AppFunctions {
    /** Calls the system: not on the main thread. */
    fun read(): List<DeclaredFunction>

    suspend fun run(function: DeclaredFunction): FunctionResult

    companion object {
        val NONE: AppFunctions =
            object : AppFunctions {
                override fun read(): List<DeclaredFunction> = emptyList()

                override suspend fun run(function: DeclaredFunction) = FunctionResult.Gone
            }
    }
}

object FunctionLabels {
    private val CAMEL = Regex("(?<=[a-z0-9])(?=[A-Z])|[_\\-\\s]+")

    /**
     * The words of a function's [id], which apps write as `createNote` or
     * `com.example.NoteFunctions#createNote`: "create note".
     */
    fun of(id: String): String =
        id.substringAfterLast('#')
            .substringAfterLast('.')
            .split(CAMEL)
            .filter { it.isNotBlank() }
            .joinToString(" ") { it.lowercase(Locale.ROOT) }
}
