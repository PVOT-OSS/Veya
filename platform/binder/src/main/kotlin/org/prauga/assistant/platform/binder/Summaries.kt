// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.understanding.Summarizer
import org.prauga.assistant.understanding.Writer

/**
 * Summaries by the on-device [writer] when it is ready, else by the extractive [summarizer]. Each
 * line about an item says which app it came from and how old it is.
 */
internal class Summaries(
    private val context: Context,
    private val summarizer: Summarizer,
    private val writer: Writer,
    private val provenance: Provenance,
) {
    suspend fun ofText(text: String): String {
        val trimmed = text.trim()
        val summary = summarizer.summarize(trimmed)
        if (summary == trimmed) {
            // One or two sentences can still be long, as dictated text without full stops is.
            val written = if (trimmed.length > LONG_TEXT) written(trimmed) else null
            return written?.let { context.getString(R.string.summary_text, it) }
                ?: context.getString(R.string.summary_too_short)
        }
        return context.getString(R.string.summary_text, written(trimmed) ?: summary)
    }

    suspend fun ofItems(items: List<ContextItem>): String {
        val header =
            context.resources.getQuantityString(
                R.plurals.summary_items_header,
                items.size,
                items.size,
            )
        if (writer.ready) {
            val input = items.joinToString("\n") { line(it, it.content) }
            written(input)?.let {
                return header + '\n' + it
            }
        }
        val picks = summarizer.pick(items.map { it.content.ifBlank { it.title } }, ITEM_SENTENCES)
        return buildString {
            append(header)
            var at = 0
            while (at < picks.size) {
                val index = picks[at].text
                val sentences = StringBuilder(picks[at].sentence)
                at++
                while (at < picks.size && picks[at].text == index) {
                    sentences.append(' ').append(picks[at].sentence)
                    at++
                }
                append('\n')
                append(line(items[index], sentences))
            }
        }
    }

    private fun line(item: ContextItem, text: CharSequence): String =
        if (item.content.isBlank())
            context.getString(R.string.context_result_line, item.title, provenance.of(item))
        else
            context.getString(
                R.string.context_result_line_text,
                item.title,
                text,
                provenance.of(item),
            )

    private suspend fun written(input: String): String? {
        if (!writer.ready) return null
        val language = context.resources.configuration.locales[0].toLanguageTag()
        return writer.write(Writer.Task.SUMMARIZE, input, language, MAX_WORDS)?.trim()?.takeIf {
            it.isNotEmpty()
        }
    }

    private companion object {
        const val ITEM_SENTENCES = 5
        const val MAX_WORDS = 80
        const val LONG_TEXT = 400
    }
}
