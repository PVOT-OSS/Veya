// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.inference.litert

import android.content.res.AssetManager
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import org.prauga.assistant.understanding.model.ModelFiles
import org.prauga.assistant.understanding.model.ModelUnderstanding

/**
 * Opens Veya's understanding model from its release files: the app's assets under [ASSETS], or a
 * directory (for the benchmarks). Encoder files are memory-mapped when stored uncompressed, else
 * read once into direct memory. Without a `SHA256SUMS` naming a whole release there is no model.
 */
object UnderstandingModels {
    const val ASSETS = "model"

    fun fromAssets(
        assets: AssetManager,
        threads: Int = LiteRtEncoder.DEFAULT_THREADS,
    ): ModelUnderstanding? {
        val sums =
            try {
                assets.open("$ASSETS/${ModelFiles.SUMS}").use(::text)
            } catch (e: FileNotFoundException) {
                return null
            }
        val files = ModelFiles.of(sums) ?: return null
        fun asset(name: String) = "$ASSETS/$name"
        fun buffer(name: String): ByteBuffer =
            try {
                assets.openFd(asset(name)).use { fd ->
                    FileInputStream(fd.fileDescriptor).channel.use {
                        it.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
                    }
                }
            } catch (e: FileNotFoundException) {
                assets.open(asset(name)).use(::direct)
            }
        return open(files, version(sums, files), threads, ::buffer) {
            assets.open(asset(it)).use(::text)
        }
    }

    fun fromDirectory(
        directory: File,
        threads: Int = LiteRtEncoder.DEFAULT_THREADS,
    ): ModelUnderstanding? {
        val sums = File(directory, ModelFiles.SUMS).takeIf { it.isFile }?.readText() ?: return null
        val files = ModelFiles.of(sums) ?: return null
        fun buffer(name: String): ByteBuffer =
            FileInputStream(File(directory, name)).channel.use {
                it.map(FileChannel.MapMode.READ_ONLY, 0, it.size())
            }
        return open(files, version(sums, files), threads, ::buffer) {
            File(directory, it).readText()
        }
    }

    /** The encoders' SHA-256: a retrained model is a new version even under the same name. */
    private fun version(sums: String, files: ModelFiles): String =
        ModelFiles.checksums(sums).getValue(files.encoders)

    private fun open(
        files: ModelFiles,
        version: String,
        threads: Int,
        buffer: (String) -> ByteBuffer,
        text: (String) -> String,
    ): ModelUnderstanding {
        val encoder = LiteRtEncoder(buffer(files.encoders), threads)
        return try {
            ModelUnderstanding.load(
                text(ModelFiles.TOKENIZER),
                text(ModelFiles.LABELS),
                text(ModelFiles.ACTIONS),
                encoder,
                version,
            )
        } catch (e: IllegalArgumentException) {
            encoder.close()
            throw e
        } catch (e: IOException) {
            encoder.close()
            throw e
        }
    }

    private fun text(input: InputStream): String = input.readBytes().decodeToString()

    private fun direct(input: InputStream): ByteBuffer {
        val bytes = input.readBytes()
        return ByteBuffer.allocateDirect(bytes.size)
            .order(ByteOrder.nativeOrder())
            .put(bytes)
            .also { it.rewind() }
    }
}
