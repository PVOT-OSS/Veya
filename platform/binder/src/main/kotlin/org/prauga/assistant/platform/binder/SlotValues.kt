// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import java.math.BigDecimal
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import org.prauga.assistant.sdk.protocol.Protocol
import org.prauga.assistant.understanding.Dates
import org.prauga.assistant.understanding.Durations
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.Numbers
import org.prauga.assistant.understanding.Times

/** Reads what the user said for an app action's slot into the form the SDK promises apps. */
internal class SlotValues(lexicon: Lexicon, private val now: () -> ZonedDateTime) {
    private val numbers = Numbers(lexicon)
    private val durations = Durations(lexicon, numbers)
    private val times = Times(lexicon, numbers, durations)
    private val dates = Dates(lexicon, numbers, times)

    fun read(kind: String, said: String): String? =
        when (kind) {
            Protocol.SLOT_NUMBER -> numbers.parse(said)?.toBigDecimal()?.plain()
            Protocol.SLOT_DURATION -> durations.parse(said)?.seconds?.toString()
            Protocol.SLOT_DATE -> dates.parse(said, now())?.toString()
            Protocol.SLOT_TIME ->
                times.parse(said, now())?.let {
                    it.at.format(if (it.dateGiven) DATE_TIME else TIME)
                }
            else -> null
        }

    private fun BigDecimal.plain(): String = stripTrailingZeros().toPlainString()

    private companion object {
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        val DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
    }
}
