// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.content.Context
import android.content.Intent
import org.prauga.assistant.MainActivity
import timber.log.Timber

/** Reads the [Entry] an intent from another app or the system asks for. */
object Entries {
    /** Longer shared text is cut, so a huge share can't stall the screen or the summary. */
    const val MAX_SHARED_CHARS = 20_000

    private const val TEXT_TYPES = "text/"

    /** Opens a new question in Veya, ready to type: for Veya's own ways in. */
    fun ask(context: Context): Intent =
        Intent(context, MainActivity::class.java).setAction(Intent.ACTION_ASSIST)

    /** Null for an intent that asks for nothing, or one replayed from the recent apps. */
    fun of(intent: Intent): Entry? {
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
        return when (intent.action) {
            Intent.ACTION_SEND ->
                if (intent.type?.startsWith(TEXT_TYPES) == true) shared(intent, Intent.EXTRA_TEXT)
                else null
            Intent.ACTION_PROCESS_TEXT -> shared(intent, Intent.EXTRA_PROCESS_TEXT)
            Intent.ACTION_ASSIST,
            Intent.ACTION_VOICE_COMMAND -> Entry.Ask
            else -> null
        }
    }

    private fun shared(intent: Intent, extra: String): Entry? {
        val text =
            try {
                intent.getCharSequenceExtra(extra)
            } catch (e: RuntimeException) {
                Timber.w(e, "Unreadable shared text")
                null
            }
        val trimmed = text?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return Entry.Share(cut(trimmed))
    }

    private fun cut(text: String): String {
        if (text.length <= MAX_SHARED_CHARS) return text
        val end =
            if (text[MAX_SHARED_CHARS - 1].isHighSurrogate()) MAX_SHARED_CHARS - 1
            else MAX_SHARED_CHARS
        return text.substring(0, end).trimEnd()
    }
}
