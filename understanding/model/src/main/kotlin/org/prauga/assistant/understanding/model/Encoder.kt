// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

import java.io.Closeable

/**
 * The model's two encoders. [encodeRequest] and [encodeAction] may run at the same time on
 * different threads, but each is never called again before it returns.
 */
interface Encoder : Closeable {
    /** Tokens in a request (`input_ids`, `attention_mask`). */
    val requestLength: Int

    /** Tokens in an action card. */
    val cardLength: Int

    /** Size of both embeddings. */
    val dimension: Int

    /** BIO tags the slot tagger scores per token. */
    val tags: Int

    /**
     * Writes the request's L2-normalised [embedding] and its [slotLogits], `[requestLength, tags]`
     * row by row.
     */
    fun encodeRequest(ids: IntArray, mask: IntArray, embedding: FloatArray, slotLogits: FloatArray)

    /** Writes the action card's L2-normalised [embedding]. */
    fun encodeAction(ids: IntArray, mask: IntArray, embedding: FloatArray)
}
