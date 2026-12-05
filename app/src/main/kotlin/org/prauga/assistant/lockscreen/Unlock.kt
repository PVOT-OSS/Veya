// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.lockscreen

import android.app.Activity
import android.app.KeyguardManager

/** Asks the user to unlock the phone, then calls [onUnlocked]; at once when it isn't locked. */
fun Activity.requestUnlock(onUnlocked: () -> Unit, onCancelled: () -> Unit = {}) {
    val keyguard = getSystemService(KeyguardManager::class.java)
    if (!keyguard.isKeyguardLocked) {
        onUnlocked()
        return
    }
    keyguard.requestDismissKeyguard(
        this,
        object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = onUnlocked()

            override fun onDismissCancelled() = onCancelled()

            override fun onDismissError() = onCancelled()
        },
    )
}
