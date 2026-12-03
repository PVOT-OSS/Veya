// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import org.prauga.assistant.inference.api.FileModelStore
import org.prauga.assistant.inference.api.InferenceEngine
import org.prauga.assistant.inference.api.ModelStore
import org.prauga.assistant.inference.litert.LiteRtInferenceEngine
import org.prauga.assistant.inference.writer.GpuRecord
import org.prauga.assistant.inference.writer.ModelWriter
import org.prauga.assistant.inference.writer.PreferencesGpuRecord
import org.prauga.assistant.inference.writer.ResourceTaskInstructions
import org.prauga.assistant.inference.writer.WriterLimits
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.SourceCheck
import org.prauga.assistant.understanding.Writer

@Module
@InstallIn(SingletonComponent::class)
object WriterModule {
    @Provides
    @Singleton
    fun inferenceEngine(@ApplicationContext context: Context): InferenceEngine =
        LiteRtInferenceEngine(context.cacheDir.path, context.applicationInfo.nativeLibraryDir)

    @Provides
    @Singleton
    fun modelStore(@ApplicationContext context: Context): ModelStore =
        FileModelStore(File(context.filesDir, MODELS_DIRECTORY))

    @Provides
    @Singleton
    fun gpuRecord(@ApplicationContext context: Context): GpuRecord = PreferencesGpuRecord(context)

    @Provides
    @Singleton
    fun modelWriter(
        @ApplicationContext context: Context,
        engine: InferenceEngine,
        store: ModelStore,
        gpu: GpuRecord,
        @ApplicationScope scope: CoroutineScope,
    ): ModelWriter {
        val sourceCheck =
            SourceCheck.of {
                val locales = context.resources.configuration.locales
                Lexicon.load((0 until locales.size()).map { locales[it] })
            }
        return ModelWriter(
            engine,
            store,
            ResourceTaskInstructions(context),
            sourceCheck,
            scope,
            WriterLimits(),
            gpu,
        )
    }

    @Provides fun writer(model: ModelWriter): Writer = model

    /** Left out of backups in res/xml/backup_rules.xml and data_extraction_rules.xml. */
    private const val MODELS_DIRECTORY = "models"
}
