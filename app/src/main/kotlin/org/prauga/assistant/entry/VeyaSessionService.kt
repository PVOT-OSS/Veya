// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import org.prauga.assistant.MainActivity

class VeyaSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = AskSession(this)

    /** Opens the ask screen in place of an overlay of its own, then steps aside. */
    private class AskSession(context: Context) : VoiceInteractionSession(context) {
        override fun onShow(args: Bundle?, showFlags: Int) {
            super.onShow(args, showFlags)
            startAssistantActivity(
                Intent(context, MainActivity::class.java).setAction(Intent.ACTION_ASSIST)
            )
            hide()
        }
    }
}
