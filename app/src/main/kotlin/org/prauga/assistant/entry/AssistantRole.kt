// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Whether Veya is the phone's digital assistant, and how to ask the user to make it so. */
class AssistantRole @Inject constructor(@ApplicationContext private val context: Context) {
    private val roles: RoleManager? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.getSystemService(RoleManager::class.java)
        } else {
            null
        }

    /**
     * Null where Android can't say, before Android 10. Calls the system: not on the main thread.
     */
    fun isHeld(): Boolean? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val manager = roles ?: return null
        return manager.isRoleAvailable(RoleManager.ROLE_ASSISTANT) &&
            manager.isRoleHeld(RoleManager.ROLE_ASSISTANT)
    }

    /** The system's request for the role, or null where there is none to ask. */
    fun request(): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val manager = roles ?: return null
        if (!manager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) return null
        return manager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT)
    }

    companion object {
        /**
         * Settings pages where the user picks the assistant, best first; phones lack some of them.
         * Android doesn't let apps request the assistant role on most phones, so this is the usual
         * way.
         */
        val settings: List<Intent>
            get() =
                listOf(
                    Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
                    Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
                    Intent(Settings.ACTION_SETTINGS),
                )
    }
}
