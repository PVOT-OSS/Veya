// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.lockscreen

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class LockScreenSettings(private val preferences: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE))

    private val state = MutableStateFlow(preferences.getBoolean(KEY_ENABLED, true))

    /** Whether Veya answers safe commands over the lock screen. */
    val enabled: StateFlow<Boolean> = state.asStateFlow()

    fun setEnabled(enabled: Boolean) {
        state.value = enabled
        preferences.edit { putBoolean(KEY_ENABLED, enabled) }
    }

    private companion object {
        const val FILE = "lock_screen"
        const val KEY_ENABLED = "enabled"
    }
}
