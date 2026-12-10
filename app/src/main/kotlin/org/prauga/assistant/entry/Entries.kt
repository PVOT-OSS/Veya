// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import org.prauga.assistant.MainActivity
import org.prauga.assistant.core.IntentChoice
import org.prauga.assistant.lockscreen.LockScreenActivity
import org.prauga.assistant.suggest.AndroidSuggestionNotifier
import timber.log.Timber

/** Reads the [Entry] an intent from another app or the system asks for. */
object Entries {
    /** Longer shared text is cut, so a huge share can't stall the screen or the summary. */
    const val MAX_SHARED_CHARS = 20_000

    /** Runs a [ShortcutRequest]; part of published shortcuts, so it must never change. */
    const val ACTION_RUN = "org.prauga.assistant.action.RUN"
    const val EXTRA_REQUEST = "org.prauga.assistant.extra.REQUEST"

    private const val TEXT_TYPES = "text/"
    private const val EXTRA_SCREEN_APP = "org.prauga.assistant.extra.SCREEN_APP"
    private const val EXTRA_SCREEN_TEXT = "org.prauga.assistant.extra.SCREEN_TEXT"

    /** Opens a new question in Veya, ready to type: for Veya's own ways in. */
    fun ask(context: Context): Intent =
        Intent(context, MainActivity::class.java).setAction(Intent.ACTION_ASSIST)

    /** The ask screen over the lock screen, where only safe commands run until unlocked. */
    fun askLocked(context: Context): Intent = Intent(context, LockScreenActivity::class.java)

    /** The ask screen as a sheet over the app the user is in, with what that app showed. */
    fun askOver(context: Context, screen: AppScreen? = null): Intent {
        val intent =
            Intent(context, AssistSheetActivity::class.java).setAction(Intent.ACTION_ASSIST)
        if (screen == null) return intent
        return intent
            .putExtra(EXTRA_SCREEN_APP, screen.app)
            .putExtra(EXTRA_SCREEN_TEXT, screen.text)
    }

    /** [askLocked] while the phone is locked, else [askOver]: for the assist gesture. */
    fun assist(context: Context, screen: AppScreen? = null): Intent =
        if (locked(context)) askLocked(context) else askOver(context, screen)

    fun locked(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    fun run(context: Context, request: ShortcutRequest): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(ACTION_RUN)
            .putExtra(EXTRA_REQUEST, request.key)

    /**
     * Null for an intent that asks for nothing, or one replayed from the recent apps. A tapped
     * suggestion is found by its token in [suggestion].
     */
    fun of(intent: Intent, suggestion: (token: String) -> IntentChoice? = { null }): Entry? {
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
        return when (intent.action) {
            Intent.ACTION_SEND ->
                if (intent.type?.startsWith(TEXT_TYPES) == true) shared(intent, Intent.EXTRA_TEXT)
                else null
            Intent.ACTION_PROCESS_TEXT -> shared(intent, Intent.EXTRA_PROCESS_TEXT)
            Intent.ACTION_ASSIST -> screen(intent) ?: Entry.Ask
            Intent.ACTION_VOICE_COMMAND -> Entry.Ask
            ACTION_RUN ->
                ShortcutRequest.of(extra(intent, EXTRA_REQUEST)?.toString())?.let(Entry::Run)
            AndroidSuggestionNotifier.ACTION_SUGGESTION ->
                extra(intent, AndroidSuggestionNotifier.EXTRA_TOKEN)
                    ?.toString()
                    ?.let(suggestion)
                    ?.let(Entry::Suggested)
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

    /** Only Veya's own session puts these extras on its own, unexported sheet. */
    private fun screen(intent: Intent): Entry? {
        val app = intent.getStringExtra(EXTRA_SCREEN_APP) ?: return null
        val text = extra(intent, EXTRA_SCREEN_TEXT)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        return text?.let { Entry.OnScreen(AppScreen(app, cut(it))) }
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
