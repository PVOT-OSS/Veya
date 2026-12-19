// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

/** How the user took back the action Veya just ran: it was [WRONG], or they [CANCELLED] it. */
enum class Rejection {
    WRONG,
    CANCELLED,
}
