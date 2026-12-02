// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import org.prauga.assistant.understanding.Writer

/**
 * No on-device model ships yet, so emails and replies use their own rules. Remove this module when
 * a module that provides a real [Writer] is added.
 */
@Module
@InstallIn(SingletonComponent::class)
object NoWriterModule {
    @Provides fun writer(): Writer = Writer.None
}
