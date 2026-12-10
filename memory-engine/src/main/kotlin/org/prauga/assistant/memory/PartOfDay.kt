// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import android.icu.util.Calendar
import android.icu.util.TimeZone
import java.util.Date
import java.util.Locale

/** The parts of a day habits are counted in; the store keeps their names, so those never change. */
enum class PartOfDay {
    MORNING,
    AFTERNOON,
    EVENING,
    NIGHT;

    companion object {
        private const val MORNING_FROM = 5
        private const val AFTERNOON_FROM = 12
        private const val EVENING_FROM = 17
        private const val NIGHT_FROM = 22

        fun of(hour: Int): PartOfDay =
            when {
                hour >= NIGHT_FROM || hour < MORNING_FROM -> NIGHT
                hour >= EVENING_FROM -> EVENING
                hour >= AFTERNOON_FROM -> AFTERNOON
                else -> MORNING
            }
    }
}

/**
 * When something happened, as habits see it: the local [hour], its [partOfDay], and whether it fell
 * on a weekend, which depends on the locale (Friday and Saturday in some countries).
 */
data class Moment(val hour: Int, val partOfDay: PartOfDay, val weekend: Boolean) {
    companion object {
        fun at(
            millis: Long,
            zone: TimeZone = TimeZone.getDefault(),
            locale: Locale = Locale.getDefault(),
        ): Moment {
            val calendar = Calendar.getInstance(zone, locale)
            calendar.timeInMillis = millis
            val hour = calendar.get(Calendar.HOUR_OF_DAY)
            return Moment(hour, PartOfDay.of(hour), calendar.isWeekend(Date(millis)))
        }
    }
}
