// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import androidx.annotation.PluralsRes
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.context.ValueAge

/**
 * Where something from the user's apps came from and how old it is, like “Messages, 2 h ago”, so a
 * reply that states a value says where it found it. Just the app when the age is unknown.
 */
internal class Provenance(private val context: Context, private val clock: () -> Long) {
    fun of(item: ContextItem): String {
        val age = ValueAge.of(item.timestamp, clock()) ?: return item.source.label
        return context.getString(R.string.context_source_age, item.source.label, words(age))
    }

    private fun words(age: ValueAge): String =
        when (age.scale) {
            ValueAge.Scale.NOW -> context.getString(R.string.context_age_now)
            ValueAge.Scale.MINUTES -> count(R.plurals.context_age_minutes, age.amount)
            ValueAge.Scale.HOURS -> count(R.plurals.context_age_hours, age.amount)
            ValueAge.Scale.DAYS -> count(R.plurals.context_age_days, age.amount)
        }

    private fun count(@PluralsRes id: Int, amount: Long): String {
        val n = amount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return context.resources.getQuantityString(id, n, n)
    }
}
