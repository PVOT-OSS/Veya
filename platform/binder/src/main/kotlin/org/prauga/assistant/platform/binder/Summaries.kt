// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import org.prauga.assistant.understanding.Summarizer

internal class Summaries(private val context: Context, private val summarizer: Summarizer) {
    fun ofText(text: String): String {
        val trimmed = text.trim()
        val summary = summarizer.summarize(trimmed)
        if (summary == trimmed) return context.getString(R.string.summary_too_short)
        return context.getString(R.string.summary_text, summary)
    }
}
