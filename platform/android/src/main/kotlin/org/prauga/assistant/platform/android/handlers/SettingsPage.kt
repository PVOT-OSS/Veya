// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.handlers

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import org.prauga.assistant.platform.android.R
import org.prauga.assistant.understanding.Lexicon

enum class SettingsPage(val action: String, @StringRes val label: Int) {
    MAIN(Settings.ACTION_SETTINGS, R.string.settings_page_main),
    WIFI(Settings.ACTION_WIFI_SETTINGS, R.string.settings_page_wifi),
    BLUETOOTH(Settings.ACTION_BLUETOOTH_SETTINGS, R.string.settings_page_bluetooth),
    DISPLAY(Settings.ACTION_DISPLAY_SETTINGS, R.string.settings_page_display),
    SOUND(Settings.ACTION_SOUND_SETTINGS, R.string.settings_page_sound),
    BATTERY(Intent.ACTION_POWER_USAGE_SUMMARY, R.string.settings_page_battery),
    LOCATION(Settings.ACTION_LOCATION_SOURCE_SETTINGS, R.string.settings_page_location),
    NOTIFICATIONS(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS
        } else {
            Settings.ACTION_SETTINGS
        },
        R.string.settings_page_notifications,
    ),
    APPS(Settings.ACTION_APPLICATION_SETTINGS, R.string.settings_page_apps),
    STORAGE(Settings.ACTION_INTERNAL_STORAGE_SETTINGS, R.string.settings_page_storage),
    SECURITY(Settings.ACTION_SECURITY_SETTINGS, R.string.settings_page_security),
    ACCESSIBILITY(Settings.ACTION_ACCESSIBILITY_SETTINGS, R.string.settings_page_accessibility),
    DATE(Settings.ACTION_DATE_SETTINGS, R.string.settings_page_date),
    LANGUAGE(Settings.ACTION_LOCALE_SETTINGS, R.string.settings_page_language),
    NETWORK(Settings.ACTION_WIRELESS_SETTINGS, R.string.settings_page_network),
    AIRPLANE(Settings.ACTION_AIRPLANE_MODE_SETTINGS, R.string.settings_page_airplane);

    companion object {
        /** Every word [lexicon] has for a page, and the page it names. */
        fun words(lexicon: Lexicon): Map<String, SettingsPage> =
            entries
                .filter { lexicon.has(WORDS + it.name.lowercase()) }
                .flatMap { page -> lexicon.words(WORDS + page.name.lowercase()).map { it to page } }
                .toMap()

        private const val WORDS = "settings.page."
    }
}
