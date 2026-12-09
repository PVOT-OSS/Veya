// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import org.prauga.assistant.MainActivity
import org.prauga.assistant.lockscreen.LockScreenActivity
import timber.log.Timber

/** Reads the [Entry] an intent from another app or the system asks for. */
object Entries {
    /** Longer shared text is cut, so a huge share can't stall the screen or the summary. */
    const val MAX_SHARED_CHARS = 20_000

    /** Runs a [ShortcutRequest]; part of published shortcuts, so it must never change. */
    const val ACTION_RUN = "org.prauga.assistant.action.RUN"
    const val EXTRA_REQUEST = "org.prauga.assistant.extra.REQUEST"

    private const val TEXT_TYPES = "text/"

    /** Opens a new question in Veya, ready to type: for Veya's own ways in. */
    fun ask(context: Context): Intent =
        Intent(context, MainActivity::class.java).setAction(Intent.ACTION_ASSIST)

    /** The ask screen over the lock screen, where only safe commands run until unlocked. */
    fun askLocked(context: Context): Intent = Intent(context, LockScreenActivity::class.java)

    /** The ask screen as a sheet over the app the user is in. */
    fun askOver(context: Context): Intent = Intent(context, AssistSheetActivity::class.java)

    /** [askLocked] while the phone is locked, else [askOver]: for the assist gesture. */
    fun assist(context: Context): Intent =
        if (locked(context)) askLocked(context) else askOver(context)

    private fun locked(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    fun run(context: Context, request: ShortcutRequest): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(ACTION_RUN)
            .putExtra(EXTRA_REQUEST, request.key)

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
            ACTION_RUN ->
                ShortcutRequest.of(extra(intent, EXTRA_REQUEST)?.toString())?.let(Entry::Run)
            else -> null
        }
    }

    private fun extra(intent: Intent, name: String): CharSequence? =
        try {
            intent.getCharSequenceExtra(name)
        } catch (e: RuntimeException) {
            Timber.w(e, "Unreadable extra %s", name)
            null
        }

    private fun shared(intent: Intent, name: String): Entry? {
        val text = extra(intent, name)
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
