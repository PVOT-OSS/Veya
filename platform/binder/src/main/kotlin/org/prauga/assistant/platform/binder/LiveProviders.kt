// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.os.RemoteException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.prauga.assistant.context.ContextEngine
import org.prauga.assistant.context.ContextProviderDescriptor
import org.prauga.assistant.sdk.protocol.IContextProvider
import org.prauga.assistant.sdk.protocol.Protocol
import timber.log.Timber

fun interface ContextWarmUp {
    fun warmUp()
}

interface ContextReadiness {
    fun anyEnabled(): Boolean

    suspend fun ensureConnected(timeoutMillis: Long)
}

class LiveProviders(
    private val directory: ProviderDirectory,
    private val binder: ProviderBinder,
    private val engine: ContextEngine,
    private val grants: IntegrationGrants,
    private val vocabulary: VocabularyStore?,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val clock: () -> Long = System::currentTimeMillis,
    private val idleMillis: Long = DEFAULT_IDLE_MILLIS,
    private val actions: ActionStore? = null,
    private val signalSinks: SignalSinks? = null,
    private val signals: SignalStore? = null,
) : ContextWarmUp, ContextReadiness, ActionPerformer {
    private class Connection(val binding: ProviderBinding) {
        @Volatile var provider: RemoteContextProvider? = null
        @Volatile var version = 0
    }

    private val connections = ConcurrentHashMap<String, Connection>()
    private val discovered = MutableStateFlow<List<ProviderComponent>>(emptyList())
    private val registrations = MutableStateFlow(0)
    private var sweeper: Job? = null

    val available: StateFlow<List<ProviderComponent>> = discovered.asStateFlow()

    private val distrusting = MutableStateFlow<Set<String>>(emptySet())

    /**
     * Apps that answer this Veya with nothing, because they don't trust the key it is signed with.
     */
    val refusing: StateFlow<Set<String>> = distrusting.asStateFlow()

    fun start() {
        scope.launch {
            discovered.value = withContext(io) { directory.discover() }
            forgetUninstalled()
            grants.all.collect { reconcile() }
        }
    }

    /** True while a connection is open and so idle ones are looked for. */
    internal val sweeping: Boolean
        @Synchronized get() = sweeper != null

    /**
     * Veya stays running while it is the phone's assistant, so idle connections are looked for only
     * while there are any, and nothing wakes it otherwise.
     */
    @Synchronized
    private fun sweepWhileConnected() {
        if (sweeper != null) return
        sweeper = scope.launch {
            while (true) {
                delay(SWEEP_MILLIS)
                sweepIdle()
                if (stopSweeping()) break
            }
        }
    }

    @Synchronized
    private fun stopSweeping(): Boolean {
        if (connections.isNotEmpty()) return false
        sweeper = null
        return true
    }

    fun refreshDirectory() {
        scope.launch {
            discovered.value = withContext(io) { directory.discover() }
            forgetUninstalled()
            reconcile()
        }
    }

    override fun warmUp() {
        discovered.value.forEach { component ->
            if (grants.isEnabled(component.packageName)) connect(component)
        }
    }

    override fun anyEnabled(): Boolean = discovered.value.any { grants.isEnabled(it.packageName) }

    override suspend fun ensureConnected(timeoutMillis: Long) {
        keepOpen()
        warmUp()
        withTimeoutOrNull(timeoutMillis) { registrations.first { allEnabledConnected() } }
    }

    /**
     * Connects to the app when needed and sends it [call], all within [timeoutMillis]. Only for
     * apps the user turned on and lets run actions. Running out of time before the request reached
     * the app is [ActionRun.Unreachable]: the user then knows nothing was done.
     */
    override suspend fun perform(call: ActionCall, timeoutMillis: Long): ActionRun {
        val packageName = call.packageName
        if (!grants.runsActions(packageName)) return ActionRun.NotEnabled
        val component =
            discovered.value.firstOrNull { it.packageName == packageName }
                ?: return ActionRun.Unreachable
        var sentTo = 0
        return withTimeoutOrNull(timeoutMillis) {
            connect(component)
            registrations.first {
                connections[packageName].let { it == null || it.provider != null }
            }
            val connection =
                connections[packageName] ?: return@withTimeoutOrNull ActionRun.Unreachable
            val provider = connection.provider ?: return@withTimeoutOrNull ActionRun.Unreachable
            val version = connection.version
            if (version < Protocol.VERSION_ACTIONS) return@withTimeoutOrNull ActionRun.Unknown
            provider.lastUsed.set(clock())
            sentTo = version
            withContext(io) { provider.remote.performAction(call, version) }
        }
            ?: if (sentTo == 0) ActionRun.Unreachable
            else ActionRun.TimedOut(repeatable = sentTo >= Protocol.VERSION_REQUESTS)
    }

    private fun allEnabledConnected(): Boolean =
        discovered.value.all {
            !grants.isEnabled(it.packageName) || connections[it.packageName]?.provider != null
        }

    /** True for a provider that is a connected app itself, not what it donated earlier. */
    fun isLive(descriptor: ContextProviderDescriptor): Boolean =
        descriptor.id == RemoteContextProvider.idFor(descriptor.packageName)

    fun invalidate(packageName: String) {
        engine.invalidate(RemoteContextProvider.idFor(packageName))
    }

    /**
     * Counts every open connection as used now. While Veya was in the background Android may have
     * held the sweep back; it then runs as the user comes back, and must not close a connection
     * between finding it open and asking the app.
     */
    @Synchronized
    private fun keepOpen() {
        val now = clock()
        connections.values.forEach { it.provider?.lastUsed?.set(now) }
    }

    @Synchronized
    internal fun sweepIdle() {
        val now = clock()
        connections.forEach { (packageName, connection) ->
            val provider = connection.provider ?: return@forEach
            if (now - provider.lastUsed.get() >= idleMillis) disconnect(packageName)
        }
    }

    private fun reconcile() {
        val present = discovered.value.mapTo(HashSet()) { it.packageName }
        connections.keys.forEach { packageName ->
            if (packageName !in present || !grants.isEnabled(packageName)) disconnect(packageName)
        }
        signals?.signals?.value?.keys?.forEach { packageName ->
            if (!grants.isEnabled(packageName)) signals.forget(packageName)
        }
    }

    private fun connect(component: ProviderComponent) {
        val packageName = component.packageName
        if (connections.containsKey(packageName)) return
        var connection: Connection? = null
        val binding =
            binder.bind(
                component,
                onConnected = { remote ->
                    scope.launch(io) { connection?.let { register(component, remote, it) } }
                },
                onDisconnected = { connection?.let { lost(packageName, it) } },
                onDied = { reconnect(component) },
            ) ?: return
        connection = Connection(binding)
        connections[packageName] = connection
        sweepWhileConnected()
    }

    private fun register(
        component: ProviderComponent,
        remote: IContextProvider,
        connection: Connection,
    ) {
        var version = 0
        val descriptor =
            try {
                remoteCall {
                    version = remote.protocolVersion()
                    val vocabulary =
                        if (version >= Protocol.VERSION_DESCRIBE) {
                            remote.describe().orEmpty().take(Protocol.MAX_TYPES).mapNotNull {
                                it?.toTypeInfo()
                            }
                        } else {
                            remote.types().orEmpty().take(Protocol.MAX_TYPES).mapNotNull {
                                it?.let(::bareTypeInfo)
                            }
                        }
                    // Apps older than the signals protocol would ignore it; don't send it at all.
                    if (version >= Protocol.VERSION_SIGNALS && signalSinks != null) {
                        remote.attachSignalSink(signalSinks.sinkFor(component.packageName))
                    }
                    ContextProviderDescriptor(
                        id = RemoteContextProvider.idFor(component.packageName),
                        packageName = component.packageName,
                        label = component.label,
                        types = vocabulary.mapTo(HashSet()) { it.id },
                        maxSensitivity = remote.maxSensitivity().toSensitivity(),
                        vocabulary = vocabulary,
                    )
                }
            } catch (e: RemoteException) {
                Timber.d(e, "Provider left while being described")
                disconnect(component.packageName)
                return
            }
        if (connections[component.packageName] !== connection) return
        vocabulary?.put(
            AppVocabulary(component.packageName, component.label, descriptor.vocabulary),
        )
        declared(remote, version)?.let {
            actions?.put(AppActions(component.packageName, component.label, it))
        }
        val provider = RemoteContextProvider(descriptor, remote, io, clock)
        connection.version = version
        connection.provider = provider
        if (version >= Protocol.VERSION_REQUESTS) {
            distrusting.update {
                if (trusts(remote)) it - component.packageName else it + component.packageName
            }
        }
        engine.register(provider)
        registrations.update { it + 1 }
    }

    /**
     * The actions an app declares; none from apps older than the actions protocol. Null when the
     * app went away while listing them, so what it declared before is kept.
     */
    private fun declared(remote: IContextProvider, version: Int): List<AppAction>? {
        if (version < Protocol.VERSION_ACTIONS) return emptyList()
        return try {
            (if (version >= Protocol.VERSION_REQUESTS) remote.offers(Protocol.VERSION)
                else remote.actions())
                .orEmpty()
                .asSequence()
                .take(Protocol.MAX_ACTIONS)
                .mapNotNull { it?.toAppAction() }
                .distinctBy { it.id }
                .toList()
        } catch (e: RemoteException) {
            Timber.d(e, "Provider left while listing its actions")
            null
        } catch (e: RuntimeException) {
            Timber.d(e, "Provider sent actions Veya can't read")
            emptyList()
        }
    }

    private fun forgetUninstalled() {
        val present = discovered.value.mapTo(HashSet()) { it.packageName }
        vocabulary?.retainOnly(present)
        actions?.retainOnly(present)
        signals?.retainOnly(present)
    }

    private fun trusts(remote: IContextProvider): Boolean =
        try {
            remoteCall { remote.trustsCaller() }
        } catch (e: RemoteException) {
            Timber.d(e, "Provider left while being asked for its trust")
            true
        }

    private fun lost(packageName: String, connection: Connection) {
        if (connections[packageName] !== connection) return
        connection.provider = null
        engine.unregister(RemoteContextProvider.idFor(packageName))
    }

    private fun reconnect(component: ProviderComponent) {
        disconnect(component.packageName)
        if (grants.isEnabled(component.packageName)) connect(component)
    }

    private fun disconnect(packageName: String) {
        val connection = connections.remove(packageName) ?: return
        engine.unregister(RemoteContextProvider.idFor(packageName))
        connection.binding.unbind()
    }

    private companion object {
        const val DEFAULT_IDLE_MILLIS = 120_000L
        const val SWEEP_MILLIS = 30_000L
    }
}
