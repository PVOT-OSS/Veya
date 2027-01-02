// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.suggest

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import java.util.UUID
import org.json.JSONArray
import org.json.JSONException
import org.prauga.assistant.MainActivity
import org.prauga.assistant.R
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.core.IntentChoice
import org.prauga.assistant.platform.binder.Signal
import timber.log.Timber

/** The signals Veya already suggested something for, the newest [MAX] of them. */
class SuggestedSignals(context: Context) {
    private val preferences: SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val keys = ArrayDeque(read())

    @Synchronized
    fun firstTime(key: String): Boolean {
        if (key in keys) return false
        keys.addLast(key)
        while (keys.size > MAX) keys.removeFirst()
        preferences.edit { putString(KEYS, JSONArray(keys.toList()).toString()) }
        return true
    }

    private fun read(): List<String> =
        try {
            val array = JSONArray(preferences.getString(KEYS, null) ?: return emptyList())
            (0 until array.length()).map(array::getString)
        } catch (e: JSONException) {
            Timber.w(e, "Unreadable suggested signals")
            emptyList()
        }

    companion object {
        const val FILE = "suggested_signals"
        private const val KEYS = "keys"
        private const val MAX = 500
    }
}

/**
 * Suggestions waiting for a tap, by a token only Veya's own notification carries, so another app
 * can't make Veya run something by naming it in an intent. Kept in memory: after the process dies,
 * the tap just opens Veya.
 */
class SuggestionInbox {
    private val waiting = LinkedHashMap<String, IntentChoice>()

    @Synchronized
    fun put(choice: IntentChoice): String {
        val token = UUID.randomUUID().toString()
        waiting[token] = choice
        while (waiting.size > MAX) waiting.remove(waiting.keys.first())
        return token
    }

    @Synchronized fun take(token: String): IntentChoice? = waiting.remove(token)

    private companion object {
        const val MAX = 20
    }
}

/**
 * A quiet notification on its own low-importance channel, made only once the user turned
 * suggestions on for an app. It names the action and the app, never what the signal said.
 */
class AndroidSuggestionNotifier(private val context: Context, private val inbox: SuggestionInbox) :
    SuggestionNotifier {
    private val manager = NotificationManagerCompat.from(context)

    override fun suggest(signal: Signal, choice: IntentChoice) {
        if (!allowed()) return
        ensureChannel()
        val intent =
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_SUGGESTION)
                .setData(Uri.fromParts("veya-suggestion", signal.packageName, null))
                .putExtra(EXTRA_TOKEN, inbox.put(choice))
        val tap =
            PendingIntent.getActivity(
                context,
                signal.packageName.hashCode(),
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val notification =
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_send)
                .setContentTitle(choice.displayName)
                .setContentText(
                    context.getString(R.string.suggestion_notification_text, signal.label),
                )
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setSilent(true)
                .setAutoCancel(true)
                .setContentIntent(tap)
                .setVisibility(
                    if (signal.sensitivity == Sensitivity.SENSITIVE) {
                        NotificationCompat.VISIBILITY_SECRET
                    } else {
                        NotificationCompat.VISIBILITY_PRIVATE
                    },
                )
                .build()
        try {
            manager.notify(signal.packageName, NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            Timber.w(e, "Suggestion not shown")
        }
    }

    private fun allowed(): Boolean {
        if (!manager.areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
    }

    private fun ensureChannel() {
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(context.getString(R.string.suggestion_channel_name))
                .setDescription(context.getString(R.string.suggestion_channel_description))
                .build(),
        )
    }

    companion object {
        const val ACTION_SUGGESTION = "org.prauga.assistant.action.SUGGESTION"
        const val EXTRA_TOKEN = "org.prauga.assistant.extra.SUGGESTION_TOKEN"

        /** One suggestion per app at a time: a newer one replaces the older. */
        private const val NOTIFICATION_ID = 1
        private const val CHANNEL = "suggestions"
    }
}
