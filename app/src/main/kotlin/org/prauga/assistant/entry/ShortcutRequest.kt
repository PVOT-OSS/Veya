// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import org.prauga.assistant.R

/**
 * Requests a launcher shortcut runs, sent as [text] as if typed. [key] travels in the shortcut's
 * intent and names its shortcut: it must never change once shipped.
 */
enum class ShortcutRequest(
    val key: String,
    @StringRes val label: Int,
    @StringRes val text: Int,
    @DrawableRes val icon: Int,
) {
    TORCH("torch", R.string.shortcut_torch, R.string.suggestion_torch, R.drawable.ic_torch),
    BATTERY(
        "battery",
        R.string.shortcut_battery,
        R.string.suggestion_battery,
        R.drawable.ic_battery,
    );

    companion object {
        fun of(key: String?): ShortcutRequest? = entries.firstOrNull { it.key == key }
    }
}
