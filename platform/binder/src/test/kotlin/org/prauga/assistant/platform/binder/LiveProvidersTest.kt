// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import android.os.RemoteException
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.context.ContextEngine
import org.prauga.assistant.context.ContextGrant
import org.prauga.assistant.context.ContextQuery
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.context.SkipReason
import org.prauga.assistant.context.SkippedProvider
import org.prauga.assistant.sdk.protocol.ActionParcel
import org.prauga.assistant.sdk.protocol.ContextItemParcel
import org.prauga.assistant.sdk.protocol.ContextQueryParcel
import org.prauga.assistant.sdk.protocol.ContextTypeParcel
import org.prauga.assistant.sdk.protocol.IActionCallback
import org.prauga.assistant.sdk.protocol.IContextProvider
import org.prauga.assistant.sdk.protocol.ISignalSink
import org.prauga.assistant.sdk.protocol.Protocol
import org.prauga.assistant.sdk.protocol.SignalParcel
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LiveProvidersTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val grants = IntegrationGrants(context)
    private val engine = ContextEngine(grants)
    private val vocabulary = VocabularyStore(context)
    private val actions = ActionStore(context)
    private val messages =
        ProviderComponent(
            "org.prauga.messages",
            "org.prauga.assistant.sdk.ContextProviderService",
            "Messages",
        )
    private var installed = listOf(messages)
    private val binder = FakeBinder()
    private val remote = FakeRemote()
    private var now = 0L

    private val signals = SignalStore(context, engine, { now })
    private val sinks = SignalSinks { packageName -> FakeSink(packageName) }

    private class FakeSink(val packageName: String) : ISignalSink.Stub() {
        override fun signal(signal: SignalParcel?) = Unit
    }

    private fun TestScope.live(): LiveProviders {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        return LiveProviders(
                { installed },
                binder,
                engine,
                grants,
                vocabulary,
                backgroundScope,
                dispatcher,
                { now },
                idleMillis = 1_000,
                actions = actions,
                signalSinks = sinks,
                signals = signals,
            )
            .also {
                it.start()
                runCurrent()
            }
    }

    private fun enable() =
        grants.set(messages.packageName, ContextGrant(true, Sensitivity.PERSONAL))

    @Test
    fun connectsEnabledAppsAndAnswersFromThem() = runTest {
        enable()
        val live = live()
        live.warmUp()
        binder.connectAll(remote)
        val result = engine.query(ContextQuery(text = "sam"))
        assertEquals(listOf("c1"), result.items.map { it.id })
        val item = result.items.single()
        assertEquals("org.prauga.messages", item.source.packageName)
        assertEquals("Messages", item.source.label)
        val descriptor = engine.providers.value.values.single().descriptor
        assertEquals(setOf("conversation"), descriptor.types)
        val type = descriptor.vocabulary.single()
        assertEquals("Conversations", type.label)
        assertEquals(
            listOf("chats", "x".repeat(Protocol.MAX_WORD_CHARS), "conversation"),
            type.synonyms,
        )
        assertEquals(listOf("new", "unread"), type.flags.single().synonyms)
        assertEquals(listOf(type), vocabulary.apps.value.getValue("org.prauga.messages").types)
        assertEquals("sam", remote.lastQuery?.text)
    }

    @Test
    fun neverBindsAppsTheUserHasNotEnabled() = runTest {
        live().warmUp()
        assertTrue(binder.bound.isEmpty())
    }

    @Test
    fun disablingAnAppDisconnectsIt() = runTest {
        enable()
        val live = live()
        live.warmUp()
        binder.connectAll(remote)
        grants.set(messages.packageName, ContextGrant.Denied)
        runCurrent()
        assertTrue(engine.providers.value.isEmpty())
        assertEquals(1, binder.unbound)
    }

    @Test
    fun aFailingAppIsSkippedNotFatal() = runTest {
        enable()
        val live = live()
        live.warmUp()
        binder.connectAll(remote)
        remote.fail = true
        assertEquals(
            listOf(SkippedProvider("live:org.prauga.messages", SkipReason.FAILED)),
            engine.query(ContextQuery()).skipped,
        )
    }

    @Test
    fun idleConnectionsAreClosed() = runTest {
        enable()
        val live = live()
        live.warmUp()
        binder.connectAll(remote)
        now = 999
        live.sweepIdle()
        assertEquals(0, binder.unbound)
        now = 1_000
        live.sweepIdle()
        assertEquals(1, binder.unbound)
        assertTrue(engine.providers.value.isEmpty())
    }

    @Test
    fun uninstalledAppsAreDropped() = runTest {
        enable()
        val live = live()
        live.warmUp()
        binder.connectAll(remote)
        installed = emptyList()
        live.refreshDirectory()
        runCurrent()
        assertTrue(engine.providers.value.isEmpty())
        assertTrue(live.available.value.isEmpty())
        assertTrue(vocabulary.apps.value.isEmpty())
    }

    @Test
    fun aRestartedAppIsUnregisteredUntilAndroidReconnectsIt() = runTest {
        enable()
        val live = live()
        live.warmUp()
        binder.connectAll(remote)
        binder.disconnectAll()
        assertTrue(engine.providers.value.isEmpty())
        assertEquals(0, binder.unbound)
        binder.connectAll(remote)
        assertEquals(1, engine.providers.value.size)
    }

    @Test
    fun aDeadBindingIsReplaced() = runTest {
        enable()
        val live = live()
        live.warmUp()
        binder.connectAll(remote)
        binder.dieAll()
        assertEquals(1, binder.unbound)
        assertEquals(2, binder.bound.size)
        binder.connectLatest(remote)
        assertEquals(1, engine.providers.value.size)
    }

    @Test
    fun ensureConnectedWaitsForEnabledApps() = runTest {
        enable()
        val live = live()
        assertTrue(live.anyEnabled())
        val waiting = launch { live.ensureConnected(5_000) }
        runCurrent()
        assertTrue(waiting.isActive)
        binder.connectAll(remote)
        runCurrent()
        assertTrue(waiting.isCompleted)
    }

    @Test
    fun theActionsAnAppDeclaresAreRemembered() = runTest {
        enable()
        val live = live()
        live.warmUp()
        binder.connectAll(remote)
        val app = actions.apps.value.getValue("org.prauga.messages")
        assertEquals("Messages", app.label)
        assertEquals(listOf("message.send"), app.actions.map { it.id })
        assertEquals(
            "action: message.send\nsays: Send a message\nslots: to (person), body (text)\n" +
                "examples: send {to} {body} | message {to} saying {body} | tell {to} {body}",
            app.actions.single().card.text,
        )
    }

    @Test
    fun anAppThatLeavesWhileListingKeepsWhatItDeclaredBefore() = runTest {
        enable()
        val live = live()
        live.warmUp()
        binder.connectAll(remote)
        remote.actionsGone = true
        binder.dieAll()
        binder.connectLatest(remote)
        assertEquals(
            listOf("message.send"),
            actions.apps.value.getValue("org.prauga.messages").actions.map { it.id },
        )
    }

    @Test
    fun olderAppsAreNotAskedForActions() = runTest {
        enable()
        remote.version = Protocol.VERSION_DESCRIBE
        val live = live()
        live.warmUp()
        binder.connectAll(remote)
        assertEquals(1, engine.providers.value.size)
        assertFalse(remote.actionsAsked)
        assertTrue(actions.apps.value.isEmpty())
    }

    @Test
    fun aSignalsAppGetsASinkForItself() = runTest {
        enable()
        val live = live()
        live.warmUp()
        binder.connectAll(remote)
        assertEquals("org.prauga.messages", (remote.sink as FakeSink).packageName)
    }

    @Test
    fun turningAnAppOffForgetsItsSignals() = runTest {
        enable()
        live()
        signals.add(
            Signal(
                messages.packageName,
                "Messages",
                "message",
                "m1",
                0L,
                Sensitivity.PUBLIC,
                null,
                false,
            ),
        )
        grants.set(messages.packageName, ContextGrant.Denied)
        runCurrent()
        assertTrue(signals.signals.value.isEmpty())
    }

    @Test
    fun appsOlderThanSignalsGetNoSink() = runTest {
        enable()
        remote.version = Protocol.VERSION_ACTIONS
        val live = live()
        live.warmUp()
        binder.connectAll(remote)
        assertEquals(1, engine.providers.value.size)
        assertEquals(null, remote.sink)
    }

    @Test
    fun uninstalledAppsLoseTheirActions() = runTest {
        enable()
        val live = live()
        live.warmUp()
        binder.connectAll(remote)
        installed = emptyList()
        live.refreshDirectory()
        runCurrent()
        assertTrue(actions.apps.value.isEmpty())
    }

    @Test
    fun actionsRunThroughTheBinderConnectingFirstWhenNeeded() = runTest {
        enable()
        val live = live()
        val run = async { live.perform(messages.packageName, "message.send", SAM_HI, 5_000) }
        runCurrent()
        binder.connectAll(remote)
        assertEquals(ActionRun.Done("Sent to sam."), run.await())
        assertEquals("message.send" to SAM_HI, remote.performed)
    }

    @Test
    fun anAppThatFailsKeepsItsReason() = runTest {
        enable()
        remote.answer = { it.onResult(Protocol.ACTION_FAILED, "  No\nsignal. ") }
        val live = live()
        live.warmUp()
        binder.connectAll(remote)
        assertEquals(
            ActionRun.Failed("No signal."),
            live.perform(messages.packageName, "message.send", SAM_HI, 5_000),
        )
    }

    @Test
    fun anAppThatNeverAnswersTimesOut() = runTest {
        enable()
        remote.answer = {}
        val live = live()
        live.warmUp()
        binder.connectAll(remote)
        val run = async { live.perform(messages.packageName, "message.send", SAM_HI, 3_000) }
        advanceTimeBy(3_001)
        assertEquals(ActionRun.TimedOut, run.await())
    }

    @Test
    fun anAppThatNeverConnectsIsUnreachableNotTimedOut() = runTest {
        enable()
        val live = live()
        val run = async { live.perform(messages.packageName, "message.send", SAM_HI, 3_000) }
        advanceTimeBy(3_001)
        assertEquals(ActionRun.Unreachable, run.await())
        assertEquals(null, remote.performed)
    }

    @Test
    fun anAppThatCannotBeBoundIsUnreachableAtOnce() = runTest {
        enable()
        binder.refuse = true
        val live = live()
        assertEquals(
            ActionRun.Unreachable,
            live.perform(messages.packageName, "message.send", SAM_HI, 5_000),
        )
    }

    @Test
    fun appsTheUserHasNotEnabledAreNeverAsked() = runTest {
        val live = live()
        assertEquals(
            ActionRun.NotEnabled,
            live.perform(messages.packageName, "message.send", SAM_HI, 5_000),
        )
        assertTrue(binder.bound.isEmpty())
    }

    @Test
    fun olderAppsCannotRunActions() = runTest {
        enable()
        remote.version = Protocol.VERSION_DESCRIBE
        val live = live()
        live.warmUp()
        binder.connectAll(remote)
        assertEquals(
            ActionRun.Unknown,
            live.perform(messages.packageName, "message.send", SAM_HI, 5_000),
        )
        assertEquals(null, remote.performed)
    }

    private class FakeBinder : ProviderBinder {
        val bound = mutableListOf<ProviderComponent>()
        private val callbacks = mutableListOf<Pair<(IContextProvider) -> Unit, () -> Unit>>()
        var unbound = 0
        var refuse = false

        private val deaths = mutableListOf<() -> Unit>()

        override fun bind(
            component: ProviderComponent,
            onConnected: (IContextProvider) -> Unit,
            onDisconnected: () -> Unit,
            onDied: () -> Unit,
        ): ProviderBinding? {
            if (refuse) return null
            bound += component
            callbacks += onConnected to onDisconnected
            deaths += onDied
            return ProviderBinding { unbound++ }
        }

        fun connectAll(remote: IContextProvider) = callbacks.toList().forEach { it.first(remote) }

        fun connectLatest(remote: IContextProvider) = callbacks.last().first(remote)

        fun disconnectAll() = callbacks.toList().forEach { it.second() }

        fun dieAll() = deaths.toList().forEach { it() }
    }

    private class FakeRemote : IContextProvider.Stub() {
        var fail = false
        var version = Protocol.VERSION
        var actionsAsked = false
        var actionsGone = false
        var performed: Pair<String?, Map<String, String>>? = null
        var answer: (IActionCallback) -> Unit = {
            it.onResult(Protocol.ACTION_DONE, "Sent to sam.")
        }
        var lastQuery: ContextQueryParcel? = null
        var sink: ISignalSink? = null

        override fun protocolVersion(): Int = version

        override fun requestSync() = Unit

        override fun query(query: ContextQueryParcel?): Array<ContextItemParcel> {
            if (fail) throw RemoteException("gone")
            lastQuery = query
            return arrayOf(
                ContextItemParcel(
                    "c1",
                    "conversation",
                    "Sam",
                    "2 unread",
                    10L,
                    Protocol.NO_EXPIRY,
                    Protocol.SENSITIVITY_PERSONAL,
                    emptyArray(),
                    emptyArray(),
                ),
            )
        }

        override fun types(): Array<String> = arrayOf("conversation")

        override fun maxSensitivity(): Int = Protocol.SENSITIVITY_PERSONAL

        override fun describe(): Array<ContextTypeParcel> =
            arrayOf(
                ContextTypeParcel(
                    "conversation",
                    "Conversations",
                    arrayOf("Chats", "x".repeat(100)),
                    arrayOf("unread"),
                    arrayOf(arrayOf("New")),
                ),
            )

        override fun actions(): Array<ActionParcel> {
            actionsAsked = true
            if (actionsGone) throw RemoteException("gone")
            return arrayOf(
                ActionParcel(
                    "message.send",
                    "Send a message",
                    "Sends a text",
                    arrayOf("to", "body"),
                    arrayOf("person", "text"),
                    arrayOf("send {to} {body}", "message {to} saying {body}", "tell {to} {body}"),
                ),
                ActionParcel("broken", "", "", emptyArray(), emptyArray(), emptyArray()),
            )
        }

        override fun perform(
            actionId: String?,
            slotNames: Array<String>?,
            slotValues: Array<String>?,
            callback: IActionCallback?,
        ) {
            val names = slotNames.orEmpty()
            val values = slotValues.orEmpty()
            performed = actionId to names.indices.associate { names[it] to values[it] }
            callback?.let(answer)
        }

        override fun attachSignalSink(sink: ISignalSink?) {
            this.sink = sink
        }
    }

    private companion object {
        val SAM_HI = mapOf("to" to "sam", "body" to "hi")
    }
}
