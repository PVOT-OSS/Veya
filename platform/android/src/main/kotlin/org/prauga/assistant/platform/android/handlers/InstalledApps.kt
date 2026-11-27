// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.handlers

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/** The apps on the phone's launcher, except Veya. */
class InstalledApps(private val context: Context) {
    fun launchable(): List<LaunchableApp> {
        val packageManager = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    launcherIntent,
                    PackageManager.ResolveInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION") packageManager.queryIntentActivities(launcherIntent, 0)
            }
        return activities
            .map {
                LaunchableApp(it.loadLabel(packageManager).toString(), it.activityInfo.packageName)
            }
            .filter { it.packageName != context.packageName }
    }
}
