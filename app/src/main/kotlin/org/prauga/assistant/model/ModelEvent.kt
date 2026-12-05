// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.model

import android.net.Uri

sealed interface ModelEvent {
    data class Import(val uri: Uri) : ModelEvent

    data class Remove(val id: String) : ModelEvent

    data object DismissOutcome : ModelEvent

    data object Check : ModelEvent

    data object ForgetCorrections : ModelEvent
}
