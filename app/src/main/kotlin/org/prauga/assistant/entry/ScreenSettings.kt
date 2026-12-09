// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether Veya uses the text of the app in front when the user presses assist. */
class ScreenSettings(private val preferences: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE))

    private val state = MutableStateFlow(preferences.getBoolean(KEY_ENABLED, true))

    val enabled: StateFlow<Boolean> = state.asStateFlow()

    fun setEnabled(enabled: Boolean) {
        state.value = enabled
        preferences.edit { putBoolean(KEY_ENABLED, enabled) }
    }

    companion object {
        /** How "What Veya knows" names a screen read, among the data types apps share. */
        const val TYPE = "veya.screen"
        private const val FILE = "screen"
        private const val KEY_ENABLED = "enabled"
    }
}
