// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

/** What Veya was opened for, when it was opened from outside its own screens. */
sealed interface Entry {
    /** The assist gesture, the power button or a Veya shortcut: a new question, ready to type. */
    data object Ask : Entry

    /** A launcher shortcut's request, run as if typed. */
    data class Run(val request: ShortcutRequest) : Entry

    /** Text shared from another app, to offer what Veya can do with it. */
    data class Share(val text: String) : Entry

    /** The assist gesture over another app, with what that app showed. */
    data class OnScreen(val screen: AppScreen) : Entry
}

/** What the app [app] (a package name) showed when the user pressed assist. */
data class AppScreen(val app: String, val text: String)
