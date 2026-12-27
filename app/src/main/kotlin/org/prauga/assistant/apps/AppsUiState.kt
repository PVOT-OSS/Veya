// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.apps

import org.prauga.assistant.capabilities.Capability
import org.prauga.assistant.capabilities.CapabilityMap
import org.prauga.assistant.context.ContextGrant
import org.prauga.assistant.context.ContextProviderDescriptor
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.platform.android.shortcuts.AppDeclared
import org.prauga.assistant.platform.binder.AppActions
import org.prauga.assistant.platform.binder.AppVocabulary
import org.prauga.assistant.platform.binder.ProviderComponent

data class AppsUiState(val scanning: Boolean = true, val apps: List<AppRow> = emptyList())

/**
 * One app Veya knows. [supportsVeya] apps share data and actions through the SDK; the others are
 * only opened for the [jobs] the capability scan found.
 */
data class AppRow(
    val packageName: String,
    val label: String,
    val supportsVeya: Boolean,
    val enabled: Boolean = false,
    /** The app answers with nothing: it doesn't trust the key this Veya is signed with. */
    val refuses: Boolean = false,
    val runsActions: Boolean = true,
    /** Whether updates the app marks as worth telling raise a quiet notification. */
    val notify: Boolean = false,
    /** Whether its updates may bring a quiet suggestion of what the user usually does. */
    val suggest: Boolean = false,
    val limit: Sensitivity = Sensitivity.PUBLIC,
    /** The highest sensitivity the app itself marks what it shares with, once it connected. */
    val declaredCeiling: Sensitivity? = null,
    val jobs: List<AppJob> = emptyList(),
    val actions: List<String> = emptyList(),
    val dataTypes: List<String> = emptyList(),
    /** The shortcuts this app declares that Veya can run by name. */
    val shortcuts: List<String> = emptyList(),
    /** The App Actions this app declares that Veya understands, by name. */
    val appActions: List<String> = emptyList(),
)

data class AppJob(val capability: Capability, val preferred: Boolean, val phoneDefault: Boolean)

data class DeclaredByApps(
    val actions: Map<String, AppActions> = emptyMap(),
    val vocabulary: Map<String, AppVocabulary> = emptyMap(),
    val connected: Collection<ContextProviderDescriptor> = emptyList(),
    val shortcuts: List<AppDeclared> = emptyList(),
    /** Names of the App Actions' built-in intents Veya has phrases for, by intent id. */
    val appActionNames: Map<String, String> = emptyMap(),
)

internal fun appsState(
    map: CapabilityMap,
    sdk: List<ProviderComponent>,
    grants: Map<String, ContextGrant>,
    preferred: Map<Capability, String>,
    declared: DeclaredByApps,
): AppsUiState {
    val labels = LinkedHashMap<String, String>()
    sdk.forEach { labels[it.packageName] = it.label }
    map.apps.forEach { labels.putIfAbsent(it.packageName, it.label) }
    declared.shortcuts.forEach { labels.putIfAbsent(it.packageName, it.label) }
    val shortcuts =
        declared.shortcuts.associate { app ->
            app.packageName to app.actions.shortcuts.map { it.label }
        }
    val supported = sdk.mapTo(HashSet()) { it.packageName }
    val rows = labels.map { (packageName, label) ->
        val grant = grants[packageName] ?: ContextGrant.Denied
        AppRow(
            packageName = packageName,
            label = label,
            supportsVeya = packageName in supported,
            enabled = grant.enabled,
            runsActions = grant.actions,
            limit = grant.maxSensitivity,
            declaredCeiling =
                declared.connected
                    .filter { it.packageName == packageName }
                    .maxOfOrNull { it.maxSensitivity },
            jobs =
                map.available
                    .filter { capability ->
                        map.appsFor(capability).any { it.packageName == packageName }
                    }
                    .map { capability ->
                        AppJob(
                            capability,
                            preferred = preferred[capability] == packageName,
                            phoneDefault = map.defaults[capability] == packageName,
                        )
                    },
            actions = declared.actions[packageName]?.actions?.map { it.name }.orEmpty(),
            dataTypes = declared.vocabulary[packageName]?.types?.map { it.label }.orEmpty(),
            shortcuts = shortcuts[packageName].orEmpty(),
            appActions =
                declared.shortcuts
                    .firstOrNull { it.packageName == packageName }
                    ?.actions
                    ?.capabilities
                    ?.mapNotNull { declared.appActionNames[it.name] }
                    .orEmpty(),
        )
    }
    return AppsUiState(
        scanning = map === CapabilityMap.Empty,
        apps = rows.sortedWith(compareBy<AppRow>({ !it.supportsVeya }, { it.label.lowercase() })),
    )
}
