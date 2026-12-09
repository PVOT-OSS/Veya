// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.lockscreen

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import org.prauga.assistant.entry.ScreenSettings

@Module
@InstallIn(SingletonComponent::class)
object LockScreenModule {
    @Provides
    @Singleton
    fun lockScreenSettings(@ApplicationContext context: Context): LockScreenSettings =
        LockScreenSettings(context)

    @Provides
    @Singleton
    fun screenSettings(@ApplicationContext context: Context): ScreenSettings =
        ScreenSettings(context)

    @Provides
    @Singleton
    fun lockScreenPolicy(
        @ApplicationContext context: Context,
        settings: LockScreenSettings,
    ): LockScreenPolicy = LockScreenPolicy(context, settings)
}
