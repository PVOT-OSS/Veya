// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.model

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.prauga.assistant.ApplicationScope
import org.prauga.assistant.R
import org.prauga.assistant.inference.api.EngineState
import org.prauga.assistant.inference.api.ImportResult
import org.prauga.assistant.inference.api.InferenceEngine
import org.prauga.assistant.inference.api.LocalModel
import org.prauga.assistant.inference.api.ModelStore
import org.prauga.assistant.inference.writer.GpuRecord
import org.prauga.assistant.inference.writer.ModelWriter
import org.prauga.assistant.understanding.Writer
import timber.log.Timber

/**
 * Imports and removes model files. Copies run in the application scope so leaving the screen does
 * not abandon a half-copied model.
 */
@Singleton
class ModelLibrary
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val store: ModelStore,
    private val writer: ModelWriter,
    private val gpu: GpuRecord,
    engine: InferenceEngine,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val importing = MutableStateFlow(false)
    private val outcome = MutableStateFlow<ImportResult?>(null)
    private val checking = MutableStateFlow<ModelCheck>(ModelCheck.Idle)

    val state: Flow<ModelUiState> =
        combine(
            combine(
                store.models,
                engine.state,
                writer.failed,
                writer.onCpuInstead,
                writer.rejected,
                ::Writing,
            ),
            importing,
            outcome,
            checking,
        ) { writing, busy, result, check ->
            modelState(
                writing.models,
                writing.engine,
                writing.failed,
                busy,
                result,
                check,
                writing.onCpuInstead,
                writing.rejected,
            )
        }

    fun import(uri: Uri) {
        if (!importing.compareAndSet(expect = false, update = true)) return
        outcome.value = null
        scope.launch {
            val resolver = context.contentResolver
            val kept = keep(resolver, uri)
            val result =
                try {
                    val (name, size) = describe(resolver, uri)
                    store.import(name, size) { open(resolver, uri) }
                } catch (e: IOException) {
                    Timber.w(e, "Could not read the chosen model file")
                    ImportResult.Failed(e.message)
                } finally {
                    if (kept) release(resolver, uri)
                    importing.value = false
                }
            outcome.value = result
            // The first load compiles the GPU programs (about 10 s on a Pixel 9): do it now, while
            // the user is still on this screen, rather than in their first summary.
            if (
                result is ImportResult.Imported && store.models.value.firstOrNull() == result.model
            ) {
                writer.warm(keepLoaded = true)
            }
        }
    }

    fun remove(id: String) {
        outcome.value = null
        scope.launch {
            writer.unload {
                store.models.value.firstOrNull { it.id == id }?.let(gpu::forget)
                store.delete(id)
            }
            checking.value = ModelCheck.Idle
        }
    }

    fun dismissOutcome() {
        outcome.value = null
    }

    /** Asks the model for a short summary of a sample text, so the user can see it work. */
    fun check() {
        if (checking.value == ModelCheck.Writing) return
        checking.value = ModelCheck.Writing
        scope.launch {
            val language = context.resources.configuration.locales[0].toLanguageTag()
            val start = SystemClock.elapsedRealtime()
            val rejected = writer.rejected.value
            val text =
                writer.write(
                    Writer.Task.SUMMARIZE,
                    context.getString(R.string.model_check_input),
                    language,
                    CHECK_WORDS,
                )
            checking.value =
                when {
                    text != null -> ModelCheck.Written(text, SystemClock.elapsedRealtime() - start)
                    writer.rejected.value > rejected -> ModelCheck.Rejected
                    else -> ModelCheck.Empty
                }
        }
    }

    private fun describe(resolver: ContentResolver, uri: Uri): Pair<String, Long?> =
        try {
            resolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null)
                ?.use { cursor ->
                    // Some providers ignore the projection, so columns are found by name.
                    val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameColumn < 0 || !cursor.moveToFirst()) return@use null
                    val name = cursor.getString(nameColumn)
                    val size =
                        if (sizeColumn < 0 || cursor.isNull(sizeColumn)) null
                        else cursor.getLong(sizeColumn).takeIf { it > 0 }
                    name?.let { it to size }
                } ?: throw IOException("The chosen file has no name")
        } catch (e: SecurityException) {
            throw IOException(e.message, e)
        } catch (e: IllegalArgumentException) {
            throw IOException(e.message, e)
        } catch (e: IllegalStateException) {
            throw IOException(e.message, e)
        }

    private fun open(resolver: ContentResolver, uri: Uri): InputStream =
        try {
            resolver.openInputStream(uri) ?: throw IOException("The chosen file cannot be opened")
        } catch (e: SecurityException) {
            throw IOException(e.message, e)
        } catch (e: IllegalArgumentException) {
            throw IOException(e.message, e)
        } catch (e: IllegalStateException) {
            throw IOException(e.message, e)
        }

    private fun keep(resolver: ContentResolver, uri: Uri): Boolean =
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        } catch (e: SecurityException) {
            Timber.d(e, "The chosen file can only be read while Veya is open")
            false
        }

    private fun release(resolver: ContentResolver, uri: Uri) {
        try {
            resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
            Timber.d(e, "The file permission was already gone")
        }
    }

    private data class Writing(
        val models: List<LocalModel>,
        val engine: EngineState,
        val failed: LocalModel?,
        val onCpuInstead: Set<String>,
        val rejected: Int,
    )

    private companion object {
        const val CHECK_WORDS = 30
    }
}
