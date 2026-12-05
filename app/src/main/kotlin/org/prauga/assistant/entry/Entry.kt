// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

/** What Veya was opened for, when it was opened from outside its own screens. */
sealed interface Entry {
    /** Text shared from another app, to offer what Veya can do with it. */
    data class Share(val text: String) : Entry
}
