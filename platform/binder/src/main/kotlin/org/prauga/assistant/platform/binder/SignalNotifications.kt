// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.prauga.assistant.context.Sensitivity

/**
 * Which apps may raise a notification with their signals, and which may have Veya suggest an action
 * when they send one: none until the user turns one on. On Android 13 and later the per-app access
 * screen also asks for the notification permission when the first switch is turned on.
 */
class SignalNotificationSettings(context: Context) {
    private val notify = PackageSwitches(context, FILE)
    private val suggest = PackageSwitches(context, SUGGEST_FILE)

    /** The apps whose signals may notify the user. */
    val enabled: StateFlow<Set<String>> = notify.on

    /** The apps whose signals may bring a suggested action. */
    val suggesting: StateFlow<Set<String>> = suggest.on

    fun isOn(packageName: String): Boolean = notify.isOn(packageName)

    fun set(packageName: String, on: Boolean) = notify.set(packageName, on)

    fun suggests(packageName: String): Boolean = suggest.isOn(packageName)

    fun setSuggest(packageName: String, on: Boolean) = suggest.set(packageName, on)

    private companion object {
        const val FILE = "signal_notifications"
        const val SUGGEST_FILE = "signal_suggestions"
    }
}

private class PackageSwitches(context: Context, file: String) {
    private val preferences: SharedPreferences =
        context.getSharedPreferences(file, Context.MODE_PRIVATE)
    private val state = MutableStateFlow(preferences.all.filterValues { it == true }.keys.toSet())

    val on: StateFlow<Set<String>> = state.asStateFlow()

    fun isOn(packageName: String): Boolean = packageName in state.value

    @Synchronized
    fun set(packageName: String, on: Boolean) {
        if (isOn(packageName) == on) return
        state.value = if (on) state.value + packageName else state.value - packageName
        preferences.edit { if (on) putBoolean(packageName, true) else remove(packageName) }
    }
}

fun interface SignalNotifier {
    fun show(signal: Signal)
}

/**
 * A quiet notification for a signal: low importance, no sound, one per item so a newer signal about
 * it replaces the older. A sensitive signal shows only the app's name on the lock screen. Tapping
 * it opens the app.
 */
class AndroidSignalNotifier(private val context: Context) : SignalNotifier {
    private val manager = NotificationManagerCompat.from(context)

    override fun show(signal: Signal) {
        if (!allowed()) return
        ensureChannel()
        val text = signal.title ?: context.getString(R.string.signal_untitled)
        val builder =
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_signal)
                .setContentTitle(signal.label)
                .setContentText(text)
                .setWhen(signal.timestamp)
                .setShowWhen(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setSilent(true)
                .setAutoCancel(true)
                .setGroup(signal.packageName)
        open(signal)?.let(builder::setContentIntent)
        if (signal.sensitivity == Sensitivity.SENSITIVE) {
            builder
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(
                    NotificationCompat.Builder(context, CHANNEL)
                        .setSmallIcon(R.drawable.ic_signal)
                        .setContentTitle(signal.label)
                        .setContentText(context.getString(R.string.signal_untitled))
                        .build(),
                )
        }
        try {
            manager.notify(signal.packageName, idFor(signal), builder.build())
        } catch (e: SecurityException) {
            return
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
                .setName(context.getString(R.string.signal_channel_name))
                .setDescription(context.getString(R.string.signal_channel_description))
                .build(),
        )
    }

    /** Straight to what the signal is about when its app says where, else to the app. */
    private fun open(signal: Signal): PendingIntent? {
        val link = signal.link ?: return launch(signal.packageName)
        val intent = AppLinks.intent(signal.packageName, link)
        if (context.packageManager.resolveActivity(intent, 0) == null) {
            return launch(signal.packageName)
        }
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun launch(packageName: String): PendingIntent? {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return null
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun idFor(signal: Signal): Int = (signal.type + '/' + signal.itemId).hashCode()

    private companion object {
        const val CHANNEL = "signals"
    }
}
