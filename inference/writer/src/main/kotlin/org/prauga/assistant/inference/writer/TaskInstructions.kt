// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.inference.writer

import android.content.Context
import java.util.Locale
import org.prauga.assistant.understanding.Writer

fun interface TaskInstructions {
    fun of(task: Writer.Task, language: String, maxWords: Int): String
}

/** Instructions from string resources, so each phone language can word them its own way. */
class ResourceTaskInstructions(private val context: Context) : TaskInstructions {
    override fun of(task: Writer.Task, language: String, maxWords: Int): String {
        val resources = context.resources
        val shown = resources.configuration.locales[0]
        val name = Locale.forLanguageTag(language).getDisplayLanguage(shown).ifEmpty { language }
        val id =
            when (task) {
                Writer.Task.SUMMARIZE -> R.plurals.writer_task_summarize
                Writer.Task.DRAFT_MESSAGE -> R.plurals.writer_task_draft_message
                Writer.Task.DRAFT_EMAIL -> R.plurals.writer_task_draft_email
                Writer.Task.REPLY -> R.plurals.writer_task_reply
                Writer.Task.ANSWER -> R.plurals.writer_task_answer
            }
        return resources.getQuantityString(id, maxWords, maxWords, name)
    }
}
