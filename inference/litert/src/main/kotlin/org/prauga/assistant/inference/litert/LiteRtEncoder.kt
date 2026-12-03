// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.inference.litert

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import org.prauga.assistant.understanding.model.Encoder
import org.tensorflow.lite.Interpreter

/**
 * Veya's understanding model on LiteRT's CPU interpreter: one interpreter per encoder, each with
 * its own direct input and output buffers made once, so encoding copies the tokens in and the
 * scores out and allocates nothing of its own. [request] and [action] are the `.tflite` files,
 * memory-mapped or read into direct buffers; they must outlive this encoder.
 */
class LiteRtEncoder(request: ByteBuffer, action: ByteBuffer, threads: Int = DEFAULT_THREADS) :
    Encoder {
    private class Runner(model: ByteBuffer, threads: Int, slots: Boolean) {
        val interpreter = Interpreter(model, Interpreter.Options().setNumThreads(threads))
        private val idsIndex = input(IDS)
        private val maskIndex = input(MASK)
        val length = interpreter.getInputTensor(idsIndex).shape().last()
        private val embeddingIndex = output(EMBEDDING)
        val dimension = interpreter.getOutputTensor(embeddingIndex).shape().last()
        private val slotIndex = if (slots) output(SLOTS) else -1
        val tags = if (slots) interpreter.getOutputTensor(slotIndex).shape().last() else 0

        private val ids = direct(length * Int.SIZE_BYTES)
        private val mask = direct(length * Int.SIZE_BYTES)
        private val idsInts: IntBuffer = ids.asIntBuffer()
        private val maskInts: IntBuffer = mask.asIntBuffer()
        private val embedding = direct(dimension * Float.SIZE_BYTES)
        private val embeddingFloats: FloatBuffer = embedding.asFloatBuffer()
        private val slotScores = direct(length * tags * Float.SIZE_BYTES)
        private val slotFloats: FloatBuffer = slotScores.asFloatBuffer()
        private val inputs = arrayOfNulls<Any>(interpreter.inputTensorCount)
        private val outputs = HashMap<Int, Any>()

        init {
            inputs[idsIndex] = ids
            inputs[maskIndex] = mask
            outputs[embeddingIndex] = embedding
            if (slots) outputs[slotIndex] = slotScores
        }

        fun run(
            idsIn: IntArray,
            maskIn: IntArray,
            embeddingOut: FloatArray,
            slotsOut: FloatArray?,
        ) {
            idsInts.clear()
            idsInts.put(idsIn, 0, length)
            maskInts.clear()
            maskInts.put(maskIn, 0, length)
            ids.rewind()
            mask.rewind()
            embedding.rewind()
            slotScores.rewind()
            interpreter.runForMultipleInputsOutputs(inputs, outputs)
            embeddingFloats.clear()
            embeddingFloats.get(embeddingOut, 0, dimension)
            if (slotsOut != null) {
                slotFloats.clear()
                slotFloats.get(slotsOut, 0, length * tags)
            }
        }

        private fun input(name: String): Int =
            (0 until interpreter.inputTensorCount).firstOrNull {
                interpreter.getInputTensor(it).name().contains(name)
            } ?: throw IllegalArgumentException("Model has no input $name")

        private fun output(name: String): Int =
            (0 until interpreter.outputTensorCount).firstOrNull {
                interpreter.getOutputTensor(it).name().contains(name)
            } ?: throw IllegalArgumentException("Model has no output $name")

        private fun direct(bytes: Int): ByteBuffer =
            ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
    }

    private val requestRunner = Runner(request, threads, slots = true)
    private val actionRunner = Runner(action, threads, slots = false)

    init {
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
    ) = requestRunner.run(ids, mask, embedding, slotLogits)

    override fun encodeAction(ids: IntArray, mask: IntArray, embedding: FloatArray) =
        actionRunner.run(ids, mask, embedding, null)

    override fun close() {
        requestRunner.interpreter.close()
        actionRunner.interpreter.close()
    }

    companion object {
        /** One thread, as the model repository measures it; the benchmark compares two. */
        const val DEFAULT_THREADS = 1
        private const val IDS = "input_ids"
        private const val MASK = "attention_mask"
        private const val EMBEDDING = "embedding"
        private const val SLOTS = "slot_logits"
    }
}
