// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.shortcuts

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.net.Uri
import androidx.core.content.pm.PackageInfoCompat
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import timber.log.Timber

data class AppDeclared(
    val packageName: String,
    val label: String,
    val versionCode: Long,
    val actions: DeclaredActions,
)

/**
 * Reads the shortcuts and App Actions of every launchable app, in the phone's language. Calls the
 * package manager: not on the main thread. Each app is read again only when its version changes.
 */
class InstalledShortcuts(
    private val context: Context,
    private val resourcesOf: (ApplicationInfo) -> Resources = {
        context.packageManager.getResourcesForApplication(it)
    },
) {
    private val cache = HashMap<String, AppDeclared>()

    /** What [read] finds the first time it is asked, for callers that don't follow app changes. */
    fun readOnce(): () -> List<AppDeclared> = AppsIndex.once(::read)

    @Synchronized
    fun read(): List<AppDeclared> {
        val pm = context.packageManager
        val launchers =
            pm.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                PackageManager.GET_META_DATA,
            )
        val seen = HashSet<String>()
        val out = ArrayList<AppDeclared>()
        for (launcher in launchers) {
            val activity = launcher.activityInfo ?: continue
            val packageName = activity.packageName
            if (packageName == context.packageName || !seen.add(packageName)) continue
            val resId = activity.metaData?.getInt(META_SHORTCUTS, 0) ?: 0
            if (resId == 0) continue
            val version = versionOf(pm, packageName) ?: continue
            val cached = cache[packageName]
            val declared =
                if (cached != null && cached.versionCode == version) cached
                else load(pm, activity, resId, version)?.also { cache[packageName] = it }
            if (declared != null && hasAny(declared.actions)) out += declared
        }
        cache.keys.retainAll(seen)
        return out
    }

    private fun load(
        pm: PackageManager,
        activity: ActivityInfo,
        resId: Int,
        version: Long,
    ): AppDeclared? =
        try {
            val resources = resourcesOf(activity.applicationInfo)
            val actions =
                resources.getXml(resId).use { parser ->
                    ShortcutsXml(
                            { p, name -> text(resources, p, name) },
                            { p, name -> texts(resources, p, name) },
                        )
                        .read(parser)
                }
            AppDeclared(
                activity.packageName,
                activity.applicationInfo.loadLabel(pm).toString(),
                version,
                startable(pm, actions.ownedBy(activity.packageName)),
            )
        } catch (e: PackageManager.NameNotFoundException) {
            Timber.d(e, "App gone while reading its shortcuts")
            null
        } catch (e: Resources.NotFoundException) {
            Timber.d(e, "Shortcuts of %s unreadable", activity.packageName)
            null
        } catch (e: XmlPullParserException) {
            Timber.d(e, "Shortcuts of %s malformed", activity.packageName)
            null
        }

    /** Keeps only intents another app may start: Veya isn't the launcher. */
    private fun startable(pm: PackageManager, actions: DeclaredActions): DeclaredActions {
        fun ok(intent: DeclaredIntent): Boolean {
            val target = intent.targetPackage
            val cls = intent.targetClass
            if (target != null && cls != null) {
                return try {
                    pm.getActivityInfo(ComponentName(target, cls), 0).exported
                } catch (e: PackageManager.NameNotFoundException) {
                    Timber.d(e, "Shortcut target missing")
                    false
                }
            }
            // A template's link is only known once filled, so it is checked when it runs.
            if (intent.urlTemplate != null) return true
            val data = intent.data ?: return false
            val probe = Intent(intent.action ?: Intent.ACTION_VIEW, Uri.parse(data))
            target?.let(probe::setPackage)
            return pm.resolveActivity(probe, 0) != null
        }
        val capabilities =
            actions.capabilities.filter { capability -> capability.intents.any(::ok) }
        val names = capabilities.mapTo(HashSet()) { it.name }
        return DeclaredActions(
            actions.shortcuts.filter { shortcut -> shortcut.intents.all(::ok) },
            capabilities,
            actions.inventory.filter { it.capability in names },
        )
    }

    private fun hasAny(actions: DeclaredActions) =
        actions.shortcuts.isNotEmpty() || actions.capabilities.isNotEmpty()

    private fun versionOf(pm: PackageManager, packageName: String): Long? =
        try {
            PackageInfoCompat.getLongVersionCode(pm.getPackageInfo(packageName, 0))
        } catch (e: PackageManager.NameNotFoundException) {
            Timber.d(e, "App gone")
            null
        }

    private companion object {
        const val META_SHORTCUTS = "android.app.shortcuts"

        fun index(parser: XmlPullParser, name: String): Int =
            (0 until parser.attributeCount).firstOrNull { parser.getAttributeName(it) == name }
                ?: -1

        fun text(resources: Resources, parser: XmlPullParser, name: String): String? {
            val at = index(parser, name)
            if (at < 0) return null
            val res = (parser as? XmlResourceParser)?.getAttributeResourceValue(at, 0) ?: 0
            if (res == 0) return parser.getAttributeValue(at)
            return try {
                resources.getString(res)
            } catch (e: Resources.NotFoundException) {
                Timber.d(e, "Missing string")
                null
            }
        }

        fun texts(resources: Resources, parser: XmlPullParser, name: String): List<String> {
            val at = index(parser, name)
            if (at < 0) return emptyList()
            val res = (parser as? XmlResourceParser)?.getAttributeResourceValue(at, 0) ?: 0
            if (res == 0) return emptyList()
            return try {
                resources.getStringArray(res).toList()
            } catch (e: Resources.NotFoundException) {
                Timber.d(e, "Missing string array")
                emptyList()
            }
        }
    }
}
