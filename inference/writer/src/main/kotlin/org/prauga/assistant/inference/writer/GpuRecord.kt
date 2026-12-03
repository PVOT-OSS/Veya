// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.inference.writer

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import org.prauga.assistant.inference.api.LocalModel

/**
 * What this phone's GPU did with each model, so a model the GPU can't run goes straight to the CPU
 * on later loads. A GPU load that never finished (the process died in the driver) counts too: after
 * [MAX_UNFINISHED] of those in a row the GPU is not tried again.
 */
interface GpuRecord {
    /** False once [model] failed on the GPU or the GPU loads of it kept dying. */
    fun usable(model: LocalModel): Boolean

    /** Called before a GPU load, so a crash inside it is remembered. */
    fun trying(model: LocalModel)

    fun worked(model: LocalModel)

    /** The GPU load or a GPU generation failed. */
    fun failed(model: LocalModel)

    /** The GPU load was cancelled: it says nothing about the GPU. */
    fun abandoned(model: LocalModel)

    fun forget(model: LocalModel)

    /** Kept for this process only; for tests and phones that can't store preferences. */
    class InMemory : GpuRecord {
        private val tries = HashMap<String, Int>()

        @Synchronized
        override fun usable(model: LocalModel): Boolean = usable(tries[key(model)] ?: 0)

        @Synchronized
        override fun trying(model: LocalModel) {
            val key = key(model)
            tries[key] = started(tries[key] ?: 0)
        }

        @Synchronized
        override fun worked(model: LocalModel) {
            tries.remove(key(model))
        }

        @Synchronized
        override fun failed(model: LocalModel) {
            tries[key(model)] = FAILED
        }

        @Synchronized
        override fun abandoned(model: LocalModel) {
            val key = key(model)
            tries[key] = undone(tries[key] ?: 0)
        }

        @Synchronized
        override fun forget(model: LocalModel) {
            tries.remove(key(model))
        }
    }

    companion object {
        const val MAX_UNFINISHED = 2
        internal const val FAILED = -1

        /** A replaced file with the same name is a different model. */
        internal fun key(model: LocalModel): String = "${model.id}:${model.sizeBytes}"

        internal fun usable(tries: Int): Boolean = tries != FAILED && tries < MAX_UNFINISHED

        internal fun started(tries: Int): Int = if (tries == FAILED) FAILED else tries + 1

        internal fun undone(tries: Int): Int = if (tries <= 0) tries else tries - 1
    }
}

/** A [GpuRecord] kept in app-private preferences, so it survives restarts and crashes. */
class PreferencesGpuRecord(private val context: Context) : GpuRecord {
    private val preferences: SharedPreferences by lazy {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    }

    @Synchronized override fun usable(model: LocalModel): Boolean = GpuRecord.usable(tries(model))

    // commit(), not apply(): a crash in the GPU driver must find this already on disk. Called on
    // the writer's background thread, never the main thread.
    @SuppressLint("ApplySharedPref")
    @Synchronized
    override fun trying(model: LocalModel) {
        preferences.edit().putInt(GpuRecord.key(model), GpuRecord.started(tries(model))).commit()
    }

    @Synchronized
    override fun worked(model: LocalModel) {
        preferences.edit().remove(GpuRecord.key(model)).apply()
    }

    @Synchronized
    override fun failed(model: LocalModel) {
        preferences.edit().putInt(GpuRecord.key(model), GpuRecord.FAILED).apply()
    }

    @Synchronized
    override fun abandoned(model: LocalModel) {
        preferences.edit().putInt(GpuRecord.key(model), GpuRecord.undone(tries(model))).apply()
    }

    @Synchronized
    override fun forget(model: LocalModel) {
        preferences.edit().remove(GpuRecord.key(model)).apply()
    }

    private fun tries(model: LocalModel): Int = preferences.getInt(GpuRecord.key(model), 0)

    private companion object {
        const val FILE = "writer_gpu"
    }
}
