// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.lockscreen

import android.app.KeyguardManager
import android.content.Context
import org.prauga.assistant.R

/**
 * Which requests may run now: everything while the phone is unlocked; while it is locked, only the
 * intents listed in `R.array.lock_screen_intents`, and none when the user turned that off.
 */
class LockScreenPolicy(
    private val safe: Set<String>,
    private val enabled: () -> Boolean,
    private val locked: () -> Boolean,
) {
    constructor(
        context: Context,
        settings: LockScreenSettings,
    ) : this(
        context.resources.getStringArray(R.array.lock_screen_intents).toSet(),
        { settings.enabled.value },
        { context.getSystemService(KeyguardManager::class.java).isKeyguardLocked },
    )

    fun allows(intentId: String): Boolean = !locked() || (enabled() && intentId in safe)
}
