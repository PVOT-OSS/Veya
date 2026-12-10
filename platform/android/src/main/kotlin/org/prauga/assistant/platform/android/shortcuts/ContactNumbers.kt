// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.shortcuts

/**
 * The phone numbers that fit the person a request named; empty when none does or Veya may not read
 * the contacts.
 */
fun interface ContactNumbers {
    fun of(name: String): List<String>

    companion object {
        val NONE = ContactNumbers { emptyList() }
    }
}
