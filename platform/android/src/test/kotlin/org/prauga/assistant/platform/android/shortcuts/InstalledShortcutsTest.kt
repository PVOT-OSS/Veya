// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.shortcuts

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.platform.android.test.R
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class InstalledShortcutsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun installed(): AppDeclared {
        val pm = shadowOf(context.packageManager)
        val app = ApplicationInfo().apply { packageName = context.packageName }
        val launcher =
            ActivityInfo().apply {
                packageName = "org.fit"
                name = "org.fit.Main"
                exported = true
                applicationInfo = app
                metaData = Bundle().apply { putInt("android.app.shortcuts", R.xml.test_shortcuts) }
            }
        pm.installPackage(
            PackageInfo().apply {
                packageName = "org.fit"
                applicationInfo = ApplicationInfo().apply { packageName = "org.fit" }
            },
        )
        pm.addOrUpdateActivity(launcher)
        pm.addIntentFilterForActivity(
            ComponentName("org.fit", "org.fit.Main"),
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
        pm.addOrUpdateActivity(
            ActivityInfo().apply {
                packageName = "org.fit"
                name = "org.fit.Start"
                exported = true
            },
        )
        pm.addOrUpdateActivity(
            ActivityInfo().apply {
                packageName = "org.fit"
                name = "org.fit.Private"
                exported = false
            },
        )
        // Another app's open screen: Veya must not start it for org.fit.
        pm.addOrUpdateActivity(
            ActivityInfo().apply {
                packageName = "org.other"
                name = "org.other.Main"
                exported = true
            },
        )
        pm.addResolveInfoForIntent(
            Intent(Intent.ACTION_VIEW, Uri.parse("fit://log")),
            ResolveInfo().apply {
                activityInfo =
                    ActivityInfo().apply {
                        packageName = "org.fit"
                        name = "org.fit.Log"
                        exported = true
                    }
            },
        )

        return InstalledShortcuts(context) { context.resources }.read().single()
    }

    @Test
    fun keepsWhatAnotherAppMayStart() {
        val declared = installed()
        assertEquals("org.fit", declared.packageName)
        assertEquals(listOf("Log a meal"), declared.actions.shortcuts.map { it.label })
        assertEquals(
            listOf("actions.intent.START_EXERCISE"),
            declared.actions.capabilities.map { it.name },
        )
    }

    @Test
    fun keepsInventoryOnlyForCapabilitiesItKeeps() {
        assertEquals(
            listOf(
                InventoryItem(
                    "actions.intent.START_EXERCISE",
                    "exercise.name",
                    "RUN",
                    listOf("Run", "Jog", "Running"),
                ),
            ),
            installed().actions.inventory,
        )
    }
}
