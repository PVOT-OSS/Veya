// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.platform.android.appfunctions.AppFunctions
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StandardBuildTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun reachesNoOtherAppsFunctions() {
        assertSame(AppFunctions.NONE, FlavourModule.appFunctions())
    }

    @Test
    fun asksForNothingOnlyAPrivilegedAppGets() {
        val asked =
            context.packageManager
                .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
                .requestedPermissions
                .orEmpty()
                .toSet()
        listOf(
                Manifest.permission.INTERNET,
                Manifest.permission.QUERY_ALL_PACKAGES,
                Manifest.permission.EXECUTE_APP_FUNCTIONS,
            )
            .forEach { assertFalse(it, it in asked) }
    }
}
