// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import androidx.annotation.ArrayRes
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.WordTable
import org.prauga.assistant.understanding.Writer

/**
 * Short replies to a message: the on-device [Writer]'s when one is loaded, topped up by replies
 * chosen from simple cues in the message (a question, thanks, plans), whose words are the lexicon's
 * and whose replies are string resources.
 */
internal class ReplySuggestions(
    private val context: Context,
    lexicon: Lexicon,
    private val writer: Writer,
) {
    private enum class Cue(@ArrayRes val replies: Int) {
        THANKS(R.array.reply_thanks),
        SORRY(R.array.reply_sorry),
        PLAN_QUESTION(R.array.reply_plan_question),
        QUESTION(R.array.reply_question),
        PLANS(R.array.reply_plans),
        GREETING(R.array.reply_greeting),
        OTHER(R.array.reply_other),
    }

    private val language = lexicon.languages.first()
    private val questionMarks = lexicon.words(QUESTION_MARKS)
    private val questions = lexicon.table(QUESTIONS)
    private val thanks = lexicon.table(THANKS)
    private val sorry = lexicon.table(SORRY)
    private val plans = lexicon.table(PLANS)
    private val greetings = lexicon.table(GREETINGS)

    suspend fun suggest(message: String): List<String> {
        val written =
            if (writer.ready) {
                writer
                    .write(Writer.Task.REPLY, message, language, MAX_WORDS)
                    ?.lines()
                    ?.map(::clean)
                    ?.filter { it.isNotEmpty() }
            } else {
                null
            }
        val rules = context.resources.getStringArray(cue(message).replies).asList()
        return (written.orEmpty() + rules).distinct().take(COUNT)
    }

    private fun cue(message: String): Cue {
        val words = message.lowercase().split(NOT_WORD).filter { it.isNotEmpty() }
        val asks =
            questionMarks.any { message.contains(it) } ||
                (words.isNotEmpty() && questions.at(words, 0) != null)
        val planned = has(plans, words)
        return when {
            has(thanks, words) -> Cue.THANKS
            has(sorry, words) -> Cue.SORRY
            asks && planned -> Cue.PLAN_QUESTION
            asks -> Cue.QUESTION
            planned -> Cue.PLANS
            words.isNotEmpty() && greetings.at(words, 0) != null -> Cue.GREETING
            else -> Cue.OTHER
        }
    }

    private fun has(table: WordTable, words: List<String>): Boolean =
        words.indices.any { table.at(words, it) != null }

    /** A writer's line without list marks or quotes around it. */
    private fun clean(line: String): String =
        line.replace(LIST_MARK, "").trim().trim('"', '“', '”').trim()

    private companion object {
        const val COUNT = 3
        const val MAX_WORDS = 40
        const val QUESTION_MARKS = "reply.cue.question.mark"
        const val QUESTIONS = "reply.cue.question"
        const val THANKS = "reply.cue.thanks"
        const val SORRY = "reply.cue.sorry"
        const val PLANS = "reply.cue.plans"
        const val GREETINGS = "reply.cue.greeting"
        val NOT_WORD = Regex("[^\\p{L}\\p{N}']+")
        val LIST_MARK = Regex("^\\s*(?:[-*•]|\\d+[.)])\\s*")
    }
}
