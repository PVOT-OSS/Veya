// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.service.voice.VoiceInteractionService

/**
 * Makes Veya selectable as the phone's digital assistant. The system binds it while Veya holds the
 * assistant role and opens [VeyaSessionService] sessions for the assist gesture.
 */
class VeyaInteractionService : VoiceInteractionService()
