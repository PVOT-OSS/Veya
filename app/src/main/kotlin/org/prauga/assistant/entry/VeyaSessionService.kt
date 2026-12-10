// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import androidx.annotation.RequiresApi
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class VeyaSessionService : VoiceInteractionSessionService() {
    @Inject lateinit var settings: ScreenSettings

    override fun onNewSession(args: Bundle?): VoiceInteractionSession = AskSession(this, settings)

    /**
     * Opens the ask sheet in place of an overlay of its own, then steps aside. When the system
     * sends the app in front's text with the gesture, the sheet gets it; Veya waits for it only
     * briefly.
     */
    private class AskSession(context: Context, private val settings: ScreenSettings) :
        VoiceInteractionSession(context) {
        private val main = Handler(Looper.getMainLooper())
        private var opened = true
        private val openWithoutScreen = Runnable { open(null) }

        override fun onShow(args: Bundle?, showFlags: Int) {
            super.onShow(args, showFlags)
            opened = false
            val screenComing =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    showFlags and SHOW_WITH_ASSIST != 0 &&
                    settings.enabled.value &&
                    !Entries.locked(context)
            if (screenComing) main.postDelayed(openWithoutScreen, SCREEN_WAIT_MILLIS)
            else open(null)
        }

        @RequiresApi(Build.VERSION_CODES.Q)
        override fun onHandleAssist(state: AssistState) {
            if (!state.isFocused) return
            val structure = state.assistStructure
            val app = structure?.activityComponent?.packageName
            val text = ScreenText.of(structure)
            open(
                if (text.isEmpty() || app == null || app == context.packageName) null
                else AppScreen(app, text),
            )
        }

        override fun onAssistStructureFailure(failure: Throwable) = open(null)

        override fun onHide() {
            main.removeCallbacks(openWithoutScreen)
            super.onHide()
        }

        private fun open(screen: AppScreen?) {
            if (opened) return
            opened = true
            main.removeCallbacks(openWithoutScreen)
            startAssistantActivity(Entries.assist(context, screen))
            hide()
        }
    }

    private companion object {
        /** The system usually sends the screen within tens of milliseconds; never wait longer. */
        const val SCREEN_WAIT_MILLIS = 400L
    }
}
