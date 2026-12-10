// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat

/**
 * Tells of apps installed, updated or removed. An update or a store's batch sends a burst of
 * broadcasts, and each answer reads every app again, so a burst is told once, when it has settled.
 */
class PackageChanges(
    private val context: Context,
    private val settleMillis: Long = SETTLE_MILLIS,
) {
    private val main = Handler(Looper.getMainLooper())

    fun watch(onChange: () -> Unit) {
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }
        val settled = Runnable(onChange)
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    main.removeCallbacks(settled)
                    main.postDelayed(settled, settleMillis)
                }
            }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private companion object {
        const val SETTLE_MILLIS = 2_000L
    }
}
