// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import org.prauga.assistant.understanding.Writer

/**
 * No on-device model yet: summaries and drafts use their own rules. Kept apart from
 * [AssistantModule] so the module that loads a model replaces this file alone.
 */
@Module
@InstallIn(SingletonComponent::class)
object WriterModule {
    @Provides @Singleton fun writer(): Writer = Writer.None
}
