// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.context

/** How long ago something was, in the largest whole unit, for "2 h ago" next to a value. */
data class ValueAge(val amount: Long, val scale: Scale) {
    enum class Scale {
        NOW,
        MINUTES,
        HOURS,
        DAYS,
    }

    companion object {
        private const val MINUTE = 60_000L
        private const val HOUR = 60 * MINUTE
        private const val DAY = 24 * HOUR

        /** The age of [timestamp] at [now]; null when unknown (not after 0) or in the future. */
        fun of(timestamp: Long?, now: Long): ValueAge? {
            if (timestamp == null || timestamp <= 0 || timestamp > now) return null
            val elapsed = now - timestamp
            return when {
                elapsed < MINUTE -> ValueAge(0, Scale.NOW)
                elapsed < HOUR -> ValueAge(elapsed / MINUTE, Scale.MINUTES)
                elapsed < DAY -> ValueAge(elapsed / HOUR, Scale.HOURS)
                else -> ValueAge(elapsed / DAY, Scale.DAYS)
            }
        }
    }
}
