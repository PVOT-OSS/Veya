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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.platform.android.appfunctions.AppFunctions
import org.prauga.assistant.platform.android.settings.SettingsIndex
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PvotOsBuildTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun requested(): Set<String> =
        context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions
            .orEmpty()
            .toSet()

    @Test
    fun asksForWhatTheOsGrantsAPrivilegedAppButNeverTheInternet() {
        val asked = requested()
        assertTrue(Manifest.permission.EXECUTE_APP_FUNCTIONS in asked)
        assertTrue(Manifest.permission.QUERY_ALL_PACKAGES in asked)
        assertTrue("android.permission.READ_SEARCH_INDEXABLES" in asked)
        assertFalse(Manifest.permission.INTERNET in asked)
    }

    @Test
    fun beforeAndroid17ItReachesNoFunctions() {
        assertSame(AppFunctions.NONE, FlavourModule.appFunctions(context))
    }

    @Test
    fun withoutTheGrantItReadsNoSettingsIndex() {
        assertSame(SettingsIndex.NONE, FlavourModule.settingsIndex(context))
    }
}
