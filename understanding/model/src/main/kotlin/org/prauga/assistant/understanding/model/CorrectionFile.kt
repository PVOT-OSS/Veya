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
 * The user's corrections in one small private [file], written whole to a temporary file and then
 * renamed over it, so a crash leaves the old one. A missing, unreadable or newer-format file reads
 * as no corrections.
 */
class CorrectionFile(private val file: File) {
    fun read(): List<Correction> {
        if (!file.isFile) return emptyList()
        return try {
            DataInputStream(BufferedInputStream(file.inputStream())).use(::read)
        } catch (e: EOFException) {
            emptyList()
        } catch (e: IOException) {
            emptyList()
        }
    }

    private fun read(input: DataInputStream): List<Correction> {
        if (input.readInt() != MAGIC || input.readInt() != FORMAT) return emptyList()
        val count = input.readInt()
        if (count !in 0..LIMIT) return emptyList()
        return List(count) {
            val text = input.readUTF()
            val intentId = input.readUTF()
            val entities = input.readInt()
            if (entities !in 0..LIMIT) throw IOException("Damaged corrections")
            val fixed = (0 until entities).associate { input.readUTF() to input.readUTF() }
            val picks = input.readInt()
            val learnedAt = input.readLong()
            val size = input.readInt()
            if (size !in 0..LIMIT) throw IOException("Damaged corrections")
            val version = if (size > 0) input.readUTF() else null
            val vector = if (size > 0) FloatArray(size) { input.readFloat() } else null
            Correction(text, intentId, fixed, picks, learnedAt, version, vector)
        }
    }

    fun write(corrections: List<Correction>) {
        if (corrections.isEmpty()) {
            delete()
            return
        }
        file.parentFile?.mkdirs()
        val temporary = File(file.path + TEMPORARY)
        DataOutputStream(BufferedOutputStream(temporary.outputStream())).use { output ->
            output.writeInt(MAGIC)
            output.writeInt(FORMAT)
            output.writeInt(corrections.size)
            for (correction in corrections) {
                output.writeUTF(correction.text)
                output.writeUTF(correction.intentId)
                output.writeInt(correction.fixed.size)
                for ((name, value) in correction.fixed) {
                    output.writeUTF(name)
                    output.writeUTF(value)
                }
                output.writeInt(correction.picks)
                output.writeLong(correction.learnedAt)
                val vector = correction.vector
                val version = correction.version
                if (vector == null || version == null) {
                    output.writeInt(0)
                } else {
                    output.writeInt(vector.size)
                    output.writeUTF(version)
                    for (value in vector) output.writeFloat(value)
                }
            }
        }
        if (!temporary.renameTo(file)) {
            temporary.delete()
            throw IOException("Could not replace $file")
        }
    }

    fun delete() {
        file.delete()
        File(file.path + TEMPORARY).delete()
    }

    private companion object {
        /** "VYPL": Veya's personal layer. */
        const val MAGIC = 0x5659504C
        const val FORMAT = 1
        const val TEMPORARY = ".tmp"

        /** More entries, entities or floats than any real file holds: the file is damaged. */
        const val LIMIT = 4_096
    }
}
