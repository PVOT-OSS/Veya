// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

/** A screen at its place in the stack, so the same screen opened twice is two pages. */
internal data class Page(val depth: Int, val screen: Screen) {
    val key: String
        get() = "$depth-$screen"
}

internal fun List<Screen>.page(): Page = Page(size, last())
