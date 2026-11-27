// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.understanding.Summarizer

internal class Summaries(private val context: Context, private val summarizer: Summarizer) {
    fun ofText(text: String): String {
        val trimmed = text.trim()
        val summary = summarizer.summarize(trimmed)
        if (summary == trimmed) return context.getString(R.string.summary_too_short)
        return context.getString(R.string.summary_text, summary)
    }

    fun ofItems(items: List<ContextItem>): String {
        val picks = summarizer.pick(items.map { it.content.ifBlank { it.title } }, ITEM_SENTENCES)
        return buildString {
            append(
                context.resources.getQuantityString(
                    R.plurals.summary_items_header,
                    items.size,
                    items.size,
                )
            )
            var at = 0
            while (at < picks.size) {
                val index = picks[at].text
                val sentences = StringBuilder(picks[at].sentence)
                at++
                while (at < picks.size && picks[at].text == index) {
                    sentences.append(' ').append(picks[at].sentence)
                    at++
                }
                val item = items[index]
                append('\n')
                append(
                    if (item.content.isBlank())
                        context.getString(
                            R.string.context_result_line,
                            item.title,
                            item.source.label,
                        )
                    else
                        context.getString(
                            R.string.context_result_line_text,
                            item.title,
                            sentences,
                            item.source.label,
                        )
                )
            }
        }
    }

    private companion object {
        const val ITEM_SENTENCES = 5
    }
}
