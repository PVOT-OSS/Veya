// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import org.prauga.assistant.platform.android.appfunctions.AppFunctions
import org.prauga.assistant.platform.android.settings.SettingsIndex

/** Veya for any Android phone: nothing that needs a privileged app. */
@Module
@InstallIn(SingletonComponent::class)
object FlavourModule {
    @Provides fun appFunctions(): AppFunctions = AppFunctions.NONE

    @Provides fun settingsIndex(): SettingsIndex = SettingsIndex.NONE
}
