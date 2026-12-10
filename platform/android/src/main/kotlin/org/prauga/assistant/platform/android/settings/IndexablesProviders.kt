// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.settings

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.database.Cursor
import android.net.Uri
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import timber.log.Timber

/**
 * The phone's settings index, read the way SettingsIntelligence reads it: from every provider of
 * `SEARCH_INDEXABLES_PROVIDER` guarded by `READ_SEARCH_INDEXABLES`, which Android grants only to
 * privileged apps.
 */
class IndexablesProviders(private val context: Context) : SettingsIndex {
    override fun read(): List<SettingEntry> =
        context.packageManager
            .queryIntentContentProviders(Intent(ACTION), PackageManager.GET_META_DATA)
            .mapNotNull { it.providerInfo }
            .filter(::trusted)
            .flatMap(::entries)

    private fun entries(provider: ProviderInfo): List<SettingEntry> {
        val name = provider.packageName
        val hidden = rows(provider, IndexableRows.HIDDEN) { IndexableRows.hidden(it) }.toHashSet()
        val raw =
            rows(provider, IndexableRows.RAW) { IndexableRows.raw(it, name) } +
                rows(provider, IndexableRows.DYNAMIC_RAW) { IndexableRows.raw(it, name) }
        val screens = rows(provider, IndexableRows.XML) { IndexableRows.xml(it) }
        val xml = screens.flatMap { screen(provider, it) }
        return (raw + xml).filter { it.key == null || it.key !in hidden }
    }

    private fun screen(
        provider: ProviderInfo,
        screen: IndexableRows.XmlScreen,
    ): List<SettingEntry> =
        try {
            val resources =
                context.packageManager.getResourcesForApplication(provider.applicationInfo)
            resources.getXml(screen.resId).use { parser ->
                PreferenceXml { p, attribute -> text(resources, p, attribute) }
                    .read(parser, screen, provider.packageName)
            }
        } catch (e: PackageManager.NameNotFoundException) {
            Timber.d(e, "Settings provider gone")
            emptyList()
        } catch (e: Resources.NotFoundException) {
            Timber.d(e, "Settings screen of %s unreadable", provider.packageName)
            emptyList()
        } catch (e: XmlPullParserException) {
            Timber.d(e, "Settings screen of %s malformed", provider.packageName)
            emptyList()
        }

    private fun <T> rows(provider: ProviderInfo, path: String, read: (Cursor) -> T?): List<T> {
        val uri = Uri.Builder().scheme(SCHEME).authority(provider.authority).path(path).build()
        val found: List<T>? =
            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val out = ArrayList<T>()
                    while (cursor.moveToNext()) read(cursor)?.let(out::add)
                    out
                }
            } catch (e: SecurityException) {
                Timber.d(e, "Settings index of %s refused", provider.packageName)
                null
            } catch (e: IllegalArgumentException) {
                Timber.d(e, "Settings index of %s has no %s", provider.packageName, path)
                null
            }
        return found.orEmpty()
    }

    internal companion object {
        /**
         * Like SettingsIntelligence: only the system's own providers that protect their index
         * count. Any app can name the permission on its provider, and the privileged Veya starts
         * what an index row names, so a row from an ordinary app could open screens no app may
         * open.
         */
        fun trusted(provider: ProviderInfo): Boolean =
            provider.exported &&
                provider.readPermission == READ_SEARCH_INDEXABLES &&
                (provider.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM != 0

        private const val ACTION = "android.content.action.SEARCH_INDEXABLES_PROVIDER"
        private const val READ_SEARCH_INDEXABLES = "android.permission.READ_SEARCH_INDEXABLES"
        private const val SCHEME = "content"

        private fun text(resources: Resources, parser: XmlPullParser, name: String): String? {
            val at =
                (0 until parser.attributeCount).firstOrNull { parser.getAttributeName(it) == name }
                    ?: return null
            val res = (parser as? XmlResourceParser)?.getAttributeResourceValue(at, 0) ?: 0
            if (res == 0) return parser.getAttributeValue(at)
            return try {
                resources.getString(res)
            } catch (e: Resources.NotFoundException) {
                Timber.d(e, "Missing setting string")
                null
            }
        }
    }
}
