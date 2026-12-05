// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.voice

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import org.prauga.assistant.speech.OfflineVoiceOutput
import org.prauga.assistant.speech.OnDeviceVoiceInput
import org.prauga.assistant.speech.VoiceInput
import org.prauga.assistant.speech.VoiceOutput

@Module
@InstallIn(SingletonComponent::class)
object VoiceModule {
    @Provides
    @Singleton
    fun voiceInput(@ApplicationContext context: Context): VoiceInput = OnDeviceVoiceInput(context)

    @Provides
    @Singleton
    fun voiceOutput(@ApplicationContext context: Context): VoiceOutput = OfflineVoiceOutput(context)

    @Provides
    @Singleton
    fun voiceSettings(@ApplicationContext context: Context): VoiceSettings = VoiceSettings(context)

    @Provides
    fun replyVoice(settings: VoiceSettings, output: VoiceOutput): ReplyVoice =
        ReplyVoice(settings, output)
}
