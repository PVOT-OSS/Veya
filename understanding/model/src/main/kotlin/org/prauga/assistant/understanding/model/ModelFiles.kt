// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

/**
 * The files of one model release, named by its `SHA256SUMS`: the int8 encoders
 * (`veya-encoders-<version>.tflite`, with a `request` and an `action` signature that share the
 * backbone) beside the fixed JSON files.
 */
data class ModelFiles(val encoders: String) {
    companion object {
        const val SUMS = "SHA256SUMS"
        const val TOKENIZER = "tokenizer.json"
        const val LABELS = "labels.json"
        const val ACTIONS = "actions.json"

        private const val ENCODERS = "veya-encoders-"
        private const val TFLITE = ".tflite"
        private const val FLOAT = "-float.tflite"
        private val LINE = Regex("^([0-9a-f]{64}) [ *](.+)$")

        /** Each file `SHA256SUMS` lists, with its SHA-256 in lowercase hex. */
        fun checksums(sums: String): Map<String, String> =
            sums
                .lineSequence()
                .map { it.trimEnd() }
                .filter { it.isNotEmpty() }
                .associate { line ->
                    val found = LINE.matchEntire(line) ?: throw IllegalArgumentException(line)
                    found.groupValues[2] to found.groupValues[1]
                }

        /** The release in [sums], or null unless it lists the encoders and the JSON files. */
        fun of(sums: String): ModelFiles? {
            val names = checksums(sums).keys
            if (!names.containsAll(listOf(TOKENIZER, LABELS, ACTIONS))) return null
            val encoders =
                names.singleOrNull {
                    it.startsWith(ENCODERS) && it.endsWith(TFLITE) && !it.endsWith(FLOAT)
                } ?: return null
            return ModelFiles(encoders)
        }
    }
}
