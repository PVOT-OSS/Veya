// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.prauga.assistant.context.ContextEngine
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.context.ContextProvider
import org.prauga.assistant.context.ContextProviderDescriptor
import org.prauga.assistant.context.ContextQuery
import org.prauga.assistant.context.ContextSource
import org.prauga.assistant.context.Sensitivity

/** Something an app told Veya just happened, already checked by [SignalIntake]. */
data class Signal(
    val packageName: String,
    val label: String,
    val type: String,
    val itemId: String,
    val timestamp: Long,
    val sensitivity: Sensitivity,
    val title: String?,
    val notify: Boolean,
    val link: String? = null,
)

fun interface SignalLog {
    fun add(signal: Signal)
}

/**
 * The signals apps pushed, kept on the phone for at most [retentionMillis], [maxPerApp] per app and
 * [maxTotal] in all; the oldest go first. A newer signal about the same item replaces the older
 * one. Each app's signals are a [ContextProvider] the engine asks only for [CONTEXT_TYPE], so they
 * stay out of other lookups and follow the app's grant like everything else it shares.
 */
class SignalStore(
    context: Context,
    private val engine: ContextEngine?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val maxPerApp: Int = DEFAULT_MAX_PER_APP,
    private val maxTotal: Int = DEFAULT_MAX_TOTAL,
    val retentionMillis: Long = DEFAULT_RETENTION_MILLIS,
) : SignalLog {
    private val preferences: SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val byApp = HashMap<String, MutableList<Signal>>()
    private val snapshot = MutableStateFlow<Map<String, List<Signal>>>(emptyMap())

    /** Every app's signals, newest first. */
    val signals: StateFlow<Map<String, List<Signal>>> = snapshot.asStateFlow()

    init {
        preferences.all.forEach { (packageName, value) ->
            val decoded = (value as? String)?.let { decode(packageName, it) }
            if (!decoded.isNullOrEmpty()) byApp[packageName] = decoded.toMutableList()
        }
        synchronized(this) {
            val changed = HashSet<String>()
            dropExpired(changed)
            persist(changed)
            publish()
            byApp.keys.forEach(::register)
        }
    }

    @Synchronized
    override fun add(signal: Signal) {
        val changed = HashSet<String>()
        changed += signal.packageName
        val isNew = signal.packageName !in byApp
        val list = byApp.getOrPut(signal.packageName) { ArrayList() }
        list.removeAll { it.type == signal.type && it.itemId == signal.itemId }
        val at = list.indexOfFirst { it.timestamp <= signal.timestamp }
        list.add(if (at < 0) list.size else at, signal)
        while (list.size > maxPerApp) list.removeAt(list.lastIndex)
        dropExpired(changed)
        dropOverall(changed)
        persist(changed)
        publish()
        changed.forEach { packageName ->
            when {
                packageName !in byApp -> engine?.unregister(idFor(packageName))
                isNew && packageName == signal.packageName -> register(packageName)
                else -> engine?.invalidate(idFor(packageName))
            }
        }
    }

    /** At most [limit] of [packageName]'s signals (any app's when null) since [since]. */
    @Synchronized
    fun recent(
        packageName: String? = null,
        since: Long? = null,
        limit: Int = maxTotal,
    ): List<Signal> {
        val oldest = maxOf(since ?: Long.MIN_VALUE, clock() - retentionMillis)
        val lists = if (packageName == null) byApp.values else listOfNotNull(byApp[packageName])
        return lists
            .asSequence()
            .flatten()
            .filter { it.timestamp >= oldest }
            .sortedByDescending { it.timestamp }
            .take(limit)
            .toList()
    }

    /** Forgets [packageName]'s signals, as when the user turns it off or it is uninstalled. */
    @Synchronized
    fun forget(packageName: String) {
        if (byApp.remove(packageName) == null) return
        preferences.edit { remove(packageName) }
        publish()
        engine?.unregister(idFor(packageName))
    }

    @Synchronized
    fun retainOnly(packageNames: Set<String>) {
        (byApp.keys - packageNames).forEach(::forget)
    }

    /** Drops what is older than [retentionMillis]; returns how many went. */
    @Synchronized
    fun purgeExpired(): Int {
        val before = byApp.values.sumOf { it.size }
        val changed = HashSet<String>()
        dropExpired(changed)
        if (changed.isEmpty()) return 0
        persist(changed)
        publish()
        changed.forEach { packageName ->
            if (packageName in byApp) engine?.invalidate(idFor(packageName))
            else engine?.unregister(idFor(packageName))
        }
        return before - byApp.values.sumOf { it.size }
    }

    private fun dropExpired(changed: MutableSet<String>) {
        val oldest = clock() - retentionMillis
        byApp.forEach { (packageName, list) ->
            if (list.removeAll { it.timestamp < oldest }) changed += packageName
        }
        byApp.entries.removeAll { it.value.isEmpty() }
    }

    private fun dropOverall(changed: MutableSet<String>) {
        var total = byApp.values.sumOf { it.size }
        while (total > maxTotal) {
            val oldest = byApp.entries.minBy { it.value.last().timestamp }
            oldest.value.removeAt(oldest.value.lastIndex)
            changed += oldest.key
            if (oldest.value.isEmpty()) byApp.remove(oldest.key)
            total--
        }
    }

    private fun persist(packageNames: Set<String>) {
        if (packageNames.isEmpty()) return
        preferences.edit {
            packageNames.forEach { packageName ->
                val list = byApp[packageName]
                if (list == null) remove(packageName) else putString(packageName, encode(list))
            }
        }
    }

    private fun publish() {
        snapshot.value = byApp.mapValues { (_, list) -> list.toList() }
    }

    private fun register(packageName: String) {
        val label = byApp[packageName]?.firstOrNull()?.label ?: packageName
        engine?.register(SignalContextProvider(packageName, label))
    }

    private inner class SignalContextProvider(packageName: String, label: String) :
        ContextProvider {
        override val descriptor =
            ContextProviderDescriptor(
                id = idFor(packageName),
                packageName = packageName,
                label = label,
                types = setOf(CONTEXT_TYPE),
                maxSensitivity = Sensitivity.SENSITIVE,
                onlyWhenAsked = true,
            )

        override suspend fun query(query: ContextQuery): List<ContextItem> =
            recent(descriptor.packageName, query.since, query.limit).map { it.toItem() }
    }

    private fun encode(list: List<Signal>): String =
        JSONArray(
                list.map { signal ->
                    JSONObject()
                        .put(LABEL, signal.label)
                        .put(TYPE, signal.type)
                        .put(ITEM, signal.itemId)
                        .put(TIME, signal.timestamp)
                        .put(SENSITIVITY, signal.sensitivity.name)
                        .put(TITLE, signal.title.orEmpty())
                        .put(NOTIFY, signal.notify)
                        .putOpt(LINK, signal.link)
                },
            )
            .toString()

    private fun decode(packageName: String, text: String): List<Signal>? =
        try {
            val array = JSONArray(text)
            (0 until array.length()).map { i ->
                val json = array.getJSONObject(i)
                Signal(
                    packageName = packageName,
                    label = json.getString(LABEL),
                    type = json.getString(TYPE),
                    itemId = json.getString(ITEM),
                    timestamp = json.getLong(TIME),
                    sensitivity =
                        Sensitivity.entries.firstOrNull { it.name == json.optString(SENSITIVITY) }
                            ?: Sensitivity.SENSITIVE,
                    title = json.optString(TITLE).ifEmpty { null },
                    notify = json.optBoolean(NOTIFY),
                    link = json.optString(LINK).ifEmpty { null },
                )
            }
        } catch (e: JSONException) {
            null
        }

    companion object {
        /** The context type signals answer to; never one an app declares. */
        const val CONTEXT_TYPE = "veya.signal"
        const val META_TYPE = "signal.type"
        const val META_ITEM = "signal.item"
        const val DEFAULT_MAX_PER_APP = 50
        const val DEFAULT_MAX_TOTAL = 500
        const val DEFAULT_RETENTION_MILLIS = 7 * 24 * 60 * 60 * 1000L
        const val FILE = "signals"
        private const val LINK = "link"
        private const val LABEL = "label"
        private const val TYPE = "type"
        private const val ITEM = "item"
        private const val TIME = "time"
        private const val SENSITIVITY = "sensitivity"
        private const val TITLE = "title"
        private const val NOTIFY = "notify"

        fun idFor(packageName: String) = "signals:$packageName"

        fun Signal.toItem(): ContextItem =
            ContextItem(
                id = "$type/$itemId",
                type = CONTEXT_TYPE,
                title = title.orEmpty(),
                content = "",
                source = ContextSource(packageName, label),
                timestamp = timestamp,
                sensitivity = sensitivity,
                metadata = mapOf(META_TYPE to type, META_ITEM to itemId),
                link = link,
            )
    }
}
