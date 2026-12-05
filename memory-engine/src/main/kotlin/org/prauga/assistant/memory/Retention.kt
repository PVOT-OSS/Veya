// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

/** How long conversations are kept; [days] is null for as long as the user keeps them. */
enum class Retention(val days: Long?) {
    FOREVER(null),
    THREE_MONTHS(90),
    THIRTY_DAYS(30),
}
