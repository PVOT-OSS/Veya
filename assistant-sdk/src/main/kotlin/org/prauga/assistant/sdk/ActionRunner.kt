// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: Apache-2.0

package org.prauga.assistant.sdk

import org.prauga.assistant.sdk.protocol.Protocol

/** Runs an action the assistant asked for and turns what came of it into a protocol status. */
internal object ActionRunner {
    class Outcome(val status: Int, val text: String)

    val REFUSED = Outcome(Protocol.ACTION_REFUSED, "")

    fun run(
        provider: ActionProvider,
        actionId: String,
        slotNames: Array<String>?,
        slotValues: Array<String>?,
    ): Outcome {
        if (provider.actions.none { it.id == actionId }) return Outcome(Protocol.ACTION_UNKNOWN, "")
        val result =
            try {
                provider.perform(actionId, slots(slotNames, slotValues))
            } catch (e: RuntimeException) {
                return Outcome(Protocol.ACTION_FAILED, "")
            }
        val status = if (result.succeeded) Protocol.ACTION_DONE else Protocol.ACTION_FAILED
        return Outcome(status, result.text.trim().take(Protocol.MAX_RESULT_CHARS))
    }

    private fun slots(names: Array<String>?, values: Array<String>?): Map<String, String> {
        if (names == null || values == null) return emptyMap()
        val count = minOf(names.size, values.size, Protocol.MAX_SLOTS)
        return buildMap(count) {
            for (i in 0 until count) put(names[i], values[i].take(Protocol.MAX_SLOT_VALUE_CHARS))
        }
    }
}
