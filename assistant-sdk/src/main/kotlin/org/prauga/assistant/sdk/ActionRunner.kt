// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: Apache-2.0

package org.prauga.assistant.sdk

import org.prauga.assistant.sdk.protocol.Protocol

/**
 * Runs an action the assistant asked for and turns what came of it into a protocol status. Never
 * throws: the call is one-way, so a crash here would leave the assistant waiting for an answer.
 */
internal object ActionRunner {
    class Outcome(val status: Int, val text: String)

    val REFUSED = Outcome(Protocol.ACTION_REFUSED, "")
    private val CRASHED = Outcome(Protocol.ACTION_FAILED, "")

    fun run(
        provider: ActionProvider,
        actionId: String,
        slotNames: Array<out String?>?,
        slotValues: Array<out String?>?,
    ): Outcome =
        try {
            if (provider.actions.none { it.id == actionId }) {
                Outcome(Protocol.ACTION_UNKNOWN, "")
            } else {
                val result = provider.perform(actionId, slots(slotNames, slotValues))
                val status = if (result.succeeded) Protocol.ACTION_DONE else Protocol.ACTION_FAILED
                Outcome(status, result.text.trim().take(Protocol.MAX_RESULT_CHARS))
            }
        } catch (e: Exception) {
            CRASHED
        }

    private fun slots(
        names: Array<out String?>?,
        values: Array<out String?>?,
    ): Map<String, String> {
        if (names == null || values == null) return emptyMap()
        val count = minOf(names.size, values.size, Protocol.MAX_SLOTS)
        return buildMap(count) {
            for (i in 0 until count) {
                val name = names[i] ?: continue
                val value = values[i] ?: continue
                put(name, value.take(Protocol.MAX_SLOT_VALUE_CHARS))
            }
        }
    }
}
