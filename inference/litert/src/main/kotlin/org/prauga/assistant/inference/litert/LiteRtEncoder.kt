// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.inference.litert

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import org.prauga.assistant.understanding.model.Encoder
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.Tensor

/**
 * Veya's understanding model on LiteRT's CPU interpreter. The model is one `.tflite` file with a
 * `request` and an `action` signature that share the backbone's weights; each signature runs on an
 * interpreter of its own over the same [model] bytes, so a request never waits for a card being
 * embedded. Each has direct input and output buffers made once, so encoding copies the tokens in
 * and the scores out and makes no buffers of its own. [model] is memory-mapped or read into direct
 * memory, and must outlive this encoder.
 */
class LiteRtEncoder(model: ByteBuffer, threads: Int = DEFAULT_THREADS) : Encoder {
    private class Runner(model: ByteBuffer, threads: Int, private val signature: String) {
        val interpreter = Interpreter(model, Interpreter.Options().setNumThreads(threads))

        init {
            require(signature in interpreter.signatureKeys) { "Model has no signature $signature" }
        }

        private val outputNames = interpreter.getSignatureOutputs(signature)
        private val slots = SLOTS in outputNames
        private val writes = WRITER in outputNames
        val length = input(IDS).shape().last()
        val dimension = output(EMBEDDING).shape().last()
        val tags = if (slots) output(SLOTS).shape().last() else 0

        private val ids = direct(length * Int.SIZE_BYTES)
        private val mask = direct(length * Int.SIZE_BYTES)
        private val idsInts: IntBuffer = ids.asIntBuffer()
        private val maskInts: IntBuffer = mask.asIntBuffer()
        private val embedding = direct(dimension * Float.SIZE_BYTES)
        private val embeddingFloats: FloatBuffer = embedding.asFloatBuffer()
        private val slotScores = direct(length * tags * Float.SIZE_BYTES)
        private val slotFloats: FloatBuffer = slotScores.asFloatBuffer()
        private val writer = direct(Float.SIZE_BYTES)
        private val inputs = HashMap<String, Any>(4)
        private val outputs = HashMap<String, Any>(4)

        init {
            inputs[IDS] = ids
            inputs[MASK] = mask
            outputs[EMBEDDING] = embedding
            if (slots) outputs[SLOTS] = slotScores
            if (writes) outputs[WRITER] = writer
        }

        fun run(
            idsIn: IntArray,
            maskIn: IntArray,
            embeddingOut: FloatArray,
            slotsOut: FloatArray?,
        ): Float {
            idsInts.clear()
            idsInts.put(idsIn, 0, length)
            maskInts.clear()
            maskInts.put(maskIn, 0, length)
            ids.rewind()
            mask.rewind()
            embedding.rewind()
            slotScores.rewind()
            writer.rewind()
            interpreter.runSignature(inputs, outputs, signature)
            embeddingFloats.clear()
            embeddingFloats.get(embeddingOut, 0, dimension)
            if (slotsOut != null) {
                slotFloats.clear()
                slotFloats.get(slotsOut, 0, length * tags)
            }
            return if (writes) writer.getFloat(0) else 0f
        }

        private fun input(name: String): Tensor =
            requireNotNull(interpreter.getInputTensorFromSignature(name, signature)) {
                "Signature $signature has no input $name"
            }

        private fun output(name: String): Tensor =
            requireNotNull(interpreter.getOutputTensorFromSignature(name, signature)) {
                "Signature $signature has no output $name"
            }

        private fun direct(bytes: Int): ByteBuffer =
            ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
    }

    private val requestRunner = Runner(model, threads, REQUEST)
    private val actionRunner = Runner(model.duplicate(), threads, ACTION)

    init {
        require(requestRunner.tags > 0) { "Signature $REQUEST has no output $SLOTS" }
        require(requestRunner.dimension == actionRunner.dimension) {
            "Request and action embeddings differ in size"
        }
    }

    override val requestLength = requestRunner.length
    override val cardLength = actionRunner.length
    override val dimension = requestRunner.dimension
    override val tags = requestRunner.tags

    override fun encodeRequest(
        ids: IntArray,
        mask: IntArray,
        embedding: FloatArray,
        slotLogits: FloatArray,
    ): Float = requestRunner.run(ids, mask, embedding, slotLogits)

    override fun encodeAction(ids: IntArray, mask: IntArray, embedding: FloatArray) {
        actionRunner.run(ids, mask, embedding, null)
    }

    override fun close() {
        requestRunner.interpreter.close()
        actionRunner.interpreter.close()
    }

    companion object {
        /** One thread, as the model repository measures it; the benchmark compares two. */
        const val DEFAULT_THREADS = 1
        private const val REQUEST = "request"
        private const val ACTION = "action"
        private const val IDS = "input_ids"
        private const val MASK = "attention_mask"
        private const val EMBEDDING = "embedding"
        private const val SLOTS = "slot_logits"
        private const val WRITER = "needs_writer"
    }
}
