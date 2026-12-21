// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException

/**
 * The adapter in use in a private [file], the one it replaced beside it to roll back to, and when
 * Veya last tried to learn. Each is written whole to a temporary file and renamed over the old, so
 * a crash leaves the old one. A missing, unreadable or newer-format file reads as none.
 */
class AdapterFile(private val file: File) {
    private val previous = File(file.path + PREVIOUS)
    private val lastRun = File(file.path + LAST_RUN)

    /** The adapter in use, else the one before it when the newer can't be read. */
    fun read(): Adapter? = read(file) ?: read(previous)

    /** Makes [adapter] the one in use, keeping the one it replaces to roll back to. */
    fun write(adapter: Adapter) {
        file.parentFile?.mkdirs()
        if (file.isFile && !file.renameTo(previous)) throw IOException("Could not keep $file")
        replace(file) { output ->
            output.writeInt(MAGIC)
            output.writeInt(FORMAT)
            output.writeUTF(adapter.version)
            output.writeInt(adapter.dimension)
            output.writeInt(adapter.rank)
            output.writeLong(adapter.learnedAt)
            output.writeInt(adapter.examples)
            for (value in adapter.down) output.writeFloat(value)
            for (value in adapter.up) output.writeFloat(value)
            output.writeInt(adapter.bias.size)
            for ((key, value) in adapter.bias.toSortedMap()) {
                output.writeUTF(key)
                output.writeFloat(value)
            }
        }
    }

    /** Goes back to the adapter before the one in use; false when there is none. */
    fun rollBack(): Boolean {
        if (read(previous) == null) return false
        file.delete()
        return previous.renameTo(file)
    }

    /** When Veya last tried to learn, kept or not; 0 for never. */
    fun lastRun(): Long = readRun { it.readLong() } ?: 0L

    /**
     * The model release Veya last tried to learn on; null for never, and for a run saved before
     * runs named their release.
     */
    fun lastRunRelease(): String? = readRun { input ->
        input.readLong()
        input.readUTF()
    }

    fun ran(at: Long, release: String) {
        file.parentFile?.mkdirs()
        replace(lastRun) { output ->
            output.writeLong(at)
            output.writeUTF(release)
        }
    }

    /**
     * Forgets when Veya last tried to learn, so every correction counts as new for the next run.
     */
    fun forgetRun() {
        lastRun.delete()
    }

    private fun <T> readRun(read: (DataInputStream) -> T): T? =
        try {
            if (lastRun.isFile) DataInputStream(lastRun.inputStream()).use(read) else null
        } catch (ignored: IOException) {
            null
        }

    fun delete() {
        for (each in listOf(file, previous, lastRun)) {
            each.delete()
            File(each.path + TEMPORARY).delete()
        }
    }

    private fun replace(target: File, write: (DataOutputStream) -> Unit) {
        val temporary = File(target.path + TEMPORARY)
        DataOutputStream(BufferedOutputStream(temporary.outputStream())).use(write)
        if (!temporary.renameTo(target)) {
            temporary.delete()
            throw IOException("Could not replace $target")
        }
    }

    private fun read(from: File): Adapter? {
        if (!from.isFile) return null
        return try {
            DataInputStream(BufferedInputStream(from.inputStream())).use(::read)
        } catch (ignored: EOFException) {
            null
        } catch (ignored: IOException) {
            null
        } catch (ignored: IllegalArgumentException) {
            null
        }
    }

    private fun read(input: DataInputStream): Adapter? {
        if (input.readInt() != MAGIC || input.readInt() != FORMAT) return null
        val version = input.readUTF()
        val dimension = input.readInt()
        val rank = input.readInt()
        if (dimension !in 1..LIMIT || rank !in 1..LIMIT) return null
        val learnedAt = input.readLong()
        val examples = input.readInt()
        val down = FloatArray(dimension * rank) { input.readFloat() }
        val up = FloatArray(dimension * rank) { input.readFloat() }
        val count = input.readInt()
        if (count !in 0..LIMIT) return null
        val bias = (0 until count).associate { input.readUTF() to input.readFloat() }
        return Adapter(version, dimension, rank, down, up, bias, learnedAt, examples)
    }

    private companion object {
        /** "VYAD": Veya's adapter. */
        const val MAGIC = 0x56594144
        const val FORMAT = 1
        const val PREVIOUS = ".previous"
        const val LAST_RUN = ".last-run"
        const val TEMPORARY = ".tmp"

        /** More floats or biases per row than any real file holds: the file is damaged. */
        const val LIMIT = 4_096
    }
}
