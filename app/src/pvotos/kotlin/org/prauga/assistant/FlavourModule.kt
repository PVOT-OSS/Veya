// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import org.prauga.assistant.platform.android.appfunctions.AppFunctions
import org.prauga.assistant.platform.android.appfunctions.PlatformAppFunctions
import org.prauga.assistant.platform.android.settings.IndexablesProviders
import org.prauga.assistant.platform.android.settings.SettingsIndex

/** Veya inside Pvot OS: what the OS grants a privileged app, when it did grant it. */
@Module
@InstallIn(SingletonComponent::class)
object FlavourModule {
    /**
     * Listing other apps' functions arrived in Android 17, and a phone that installed this build as
     * an ordinary app never grants the permission.
     */
    @Provides
    @Singleton
    fun appFunctions(@ApplicationContext context: Context): AppFunctions =
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN &&
                context.checkSelfPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS) ==
                    PackageManager.PERMISSION_GRANTED
        )
            PlatformAppFunctions(context)
        else AppFunctions.NONE

    @Provides
    @Singleton
    fun settingsIndex(@ApplicationContext context: Context): SettingsIndex =
        if (
            context.checkSelfPermission(READ_SEARCH_INDEXABLES) == PackageManager.PERMISSION_GRANTED
        )
            IndexablesProviders(context)
        else SettingsIndex.NONE

    /** A system permission, so the public SDK has no constant for it. */
    private const val READ_SEARCH_INDEXABLES = "android.permission.READ_SEARCH_INDEXABLES"
}
