// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.context.ContextEngine
import org.prauga.assistant.context.ContextGrant
import org.prauga.assistant.context.ContextQuery
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.sdk.protocol.Protocol
import org.prauga.assistant.sdk.protocol.SignalParcel
import org.prauga.assistant.understanding.Lexicon
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SignalsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var now = 10 * DAY
    private val grants = IntegrationGrants(context)
    private val engine = ContextEngine(grants, clock = { now })
    private val store = SignalStore(context, engine, { now }, maxPerApp = 3, maxTotal = 5)
    private val shown = mutableListOf<Signal>()
    private val followed = mutableListOf<Signal>()
    private val notifying = mutableSetOf<String>()
    private var nanos = 0L
    private val intake =
        SignalIntake(
            packagesForUid = { uid -> UIDS[uid] },
            labelFor = { LABELS.getValue(it) },
            grants = grants::grant,
            limiter =
                RateLimiter(
                    capacity = Protocol.SIGNAL_BURST,
                    refillPerSecond = 1_000.0 / Protocol.SIGNAL_REFILL_MILLIS,
                    nanoTime = { nanos },
                ),
            log = store,
            mayNotify = { it in notifying },
            notifier = { shown += it },
            retentionMillis = store.retentionMillis,
            clock = { now },
            follower = { followed += it },
        )

    private fun parcel(
        itemId: String = "m1",
        type: String = "message",
        title: String? = "New message from Sam",
        timestamp: Long = now,
        sensitivity: Int = Protocol.SENSITIVITY_PERSONAL,
        notify: Boolean = false,
    ) = SignalParcel(type, itemId, timestamp, sensitivity, title, notify)

    private fun enable(packageName: String = MESSAGES, max: Sensitivity = Sensitivity.PERSONAL) =
        grants.set(packageName, ContextGrant(true, max))

    private fun signal(packageName: String, itemId: String, at: Long) =
        Signal(packageName, LABELS.getValue(packageName), "item", itemId, at, PUBLIC, null, false)

    @Test
    fun anEnabledAppsSignalIsKept() {
        enable()
        assertEquals(SignalVerdict.STORED, intake.receive(MESSAGES_UID, MESSAGES, parcel()))
        val kept = store.recent(MESSAGES).single()
        assertEquals("Messages", kept.label)
        assertEquals("New message from Sam", kept.title)
        assertEquals(Sensitivity.PERSONAL, kept.sensitivity)
    }

    @Test
    fun aCallerCannotSpeakForAnotherApp() {
        enable()
        assertEquals(SignalVerdict.CALLER_MISMATCH, intake.receive(EVIL_UID, MESSAGES, parcel()))
        assertEquals(SignalVerdict.CALLER_MISMATCH, intake.receive(UNKNOWN_UID, MESSAGES, parcel()))
        assertTrue(store.recent().isEmpty())
    }

    @Test
    fun appsTheUserHasNotTurnedOnAreIgnored() {
        assertEquals(SignalVerdict.NOT_ENABLED, intake.receive(MESSAGES_UID, MESSAGES, parcel()))
        grants.set(MESSAGES, ContextGrant(false, Sensitivity.SENSITIVE))
        assertEquals(SignalVerdict.NOT_ENABLED, intake.receive(MESSAGES_UID, MESSAGES, parcel()))
        assertTrue(store.recent().isEmpty())
    }

    @Test
    fun signalsMoreSensitiveThanAllowedAreDropped() {
        enable(max = Sensitivity.PUBLIC)
        assertEquals(SignalVerdict.TOO_SENSITIVE, intake.receive(MESSAGES_UID, MESSAGES, parcel()))
        assertEquals(
            SignalVerdict.TOO_SENSITIVE,
            intake.receive(MESSAGES_UID, MESSAGES, parcel(sensitivity = 42)),
        )
        assertEquals(
            SignalVerdict.STORED,
            intake.receive(MESSAGES_UID, MESSAGES, parcel(sensitivity = 0)),
        )
    }

    @Test
    fun eachAppHasItsOwnRateLimit() {
        enable()
        enable(LIST)
        repeat(Protocol.SIGNAL_BURST) {
            assertEquals(
                SignalVerdict.STORED,
                intake.receive(MESSAGES_UID, MESSAGES, parcel(itemId = "m$it")),
            )
        }
        assertEquals(
            SignalVerdict.RATE_LIMITED,
            intake.receive(MESSAGES_UID, MESSAGES, parcel(itemId = "late")),
        )
        assertEquals(SignalVerdict.STORED, intake.receive(LIST_UID, LIST, parcel()))
        nanos += Protocol.SIGNAL_REFILL_MILLIS * 1_000_000L
        assertEquals(
            SignalVerdict.STORED,
            intake.receive(MESSAGES_UID, MESSAGES, parcel(itemId = "later")),
        )
        assertEquals(
            SignalVerdict.RATE_LIMITED,
            intake.receive(MESSAGES_UID, MESSAGES, parcel(itemId = "too soon")),
        )
    }

    @Test
    fun malformedAndStaleSignalsAreDropped() {
        enable()
        assertEquals(
            SignalVerdict.INVALID,
            intake.receive(MESSAGES_UID, MESSAGES, parcel(type = " ")),
        )
        assertEquals(
            SignalVerdict.INVALID,
            intake.receive(MESSAGES_UID, MESSAGES, parcel(itemId = "x".repeat(200))),
        )
        assertEquals(
            SignalVerdict.STALE,
            intake.receive(MESSAGES_UID, MESSAGES, parcel(timestamp = now - 8 * DAY)),
        )
        assertTrue(store.recent().isEmpty())
    }

    @Test
    fun titlesAreOneShortLineAndFutureTimesBecomeNow() {
        enable()
        intake.receive(
            MESSAGES_UID,
            MESSAGES,
            parcel(title = "Sam:\n" + "x".repeat(300), timestamp = now + DAY),
        )
        val kept = store.recent().single()
        assertEquals(Protocol.MAX_SIGNAL_TITLE_CHARS, kept.title?.length)
        assertFalse(kept.title.orEmpty().contains('\n'))
        assertEquals(now, kept.timestamp)
        intake.receive(MESSAGES_UID, MESSAGES, parcel(itemId = "m2", title = "  "))
        assertNull(store.recent().first().title)
    }

    @Test
    fun onlyNotifyWorthySignalsFromAllowedAppsAreShown() {
        enable()
        intake.receive(MESSAGES_UID, MESSAGES, parcel(itemId = "a", notify = true))
        assertTrue(shown.isEmpty())
        notifying += MESSAGES
        intake.receive(MESSAGES_UID, MESSAGES, parcel(itemId = "b", notify = false))
        intake.receive(MESSAGES_UID, MESSAGES, parcel(itemId = "c", notify = true))
        assertEquals(listOf("c"), shown.map { it.itemId })
    }

    @Test
    fun onlyKeptSignalsAreFollowed() {
        enable()
        intake.receive(MESSAGES_UID, MESSAGES, parcel(itemId = "a"))
        intake.receive(MESSAGES_UID, MESSAGES, parcel(itemId = ""))
        assertEquals(listOf("a"), followed.map { it.itemId })
    }

    @Test
    fun suggestionsAreOffUntilTheUserTurnsThemOnApartFromNotifications() {
        val settings = SignalNotificationSettings(context)
        assertFalse(settings.suggests(MESSAGES))
        settings.setSuggest(MESSAGES, true)
        assertTrue(SignalNotificationSettings(context).suggests(MESSAGES))
        assertFalse(SignalNotificationSettings(context).isOn(MESSAGES))
        assertEquals(setOf(MESSAGES), settings.suggesting.value)
        assertEquals(emptySet<String>(), settings.enabled.value)
    }

    @Test
    fun notificationsAreOffUntilTheUserTurnsThemOn() {
        val settings = SignalNotificationSettings(context)
        assertFalse(settings.isOn(MESSAGES))
        settings.set(MESSAGES, true)
        assertTrue(SignalNotificationSettings(context).isOn(MESSAGES))
        assertEquals(setOf(MESSAGES), settings.enabled.value)
        settings.set(MESSAGES, false)
        assertFalse(SignalNotificationSettings(context).isOn(MESSAGES))
    }

    @Test
    fun aNewerSignalAboutTheSameItemReplacesTheOlder() {
        store.add(signal(MESSAGES, "m1", now - 10))
        store.add(signal(MESSAGES, "m1", now))
        assertEquals(listOf(now), store.recent().map { it.timestamp })
    }

    @Test
    fun theStoreKeepsTheNewestWithinItsBounds() {
        (1..4).forEach { store.add(signal(MESSAGES, "m$it", now - 100 + it)) }
        assertEquals(listOf("m4", "m3", "m2"), store.recent(MESSAGES).map { it.itemId })
        (1..3).forEach { store.add(signal(LIST, "l$it", now - 50 + it)) }
        val all = store.recent()
        assertEquals(5, all.size)
        assertEquals(listOf("l3", "l2", "l1", "m4", "m3"), all.map { it.itemId })
    }

    @Test
    fun signalsExpireAfterTheRetentionPeriod() {
        store.add(signal(MESSAGES, "old", now - 6 * DAY))
        store.add(signal(MESSAGES, "new", now))
        now += 2 * DAY
        assertEquals(listOf("new"), store.recent().map { it.itemId })
        assertEquals(1, store.purgeExpired())
        assertEquals(listOf("new"), SignalStore(context, null, { now }).recent().map { it.itemId })
        now += 8 * DAY
        assertTrue(SignalStore(context, null, { now }).signals.value.isEmpty())
    }

    @Test
    fun signalsSurviveARestartAndCanBeForgotten() {
        store.add(signal(MESSAGES, "m1", now))
        store.add(signal(LIST, "l1", now))
        val reopened = SignalStore(context, null, { now })
        assertEquals(setOf(MESSAGES, LIST), reopened.signals.value.keys)
        reopened.retainOnly(setOf(LIST))
        assertEquals(setOf(LIST), SignalStore(context, null, { now }).signals.value.keys)
    }

    @Test
    fun theEngineFindsSignalsOnlyWhenAskedAndWithinTheGrant() = runTest {
        enable(LIST, Sensitivity.PERSONAL)
        store.add(signal(LIST, "l1", now))
        store.add(signal(MESSAGES, "m1", now))
        store.add(Signal(LIST, "Shopping list", "item", "secret", now, SENSITIVE, "Secret", false))
        assertTrue(engine.query(ContextQuery()).items.isEmpty())
        val found = engine.query(ContextQuery(types = setOf(SignalStore.CONTEXT_TYPE))).items
        assertEquals(listOf("item/l1"), found.map { it.id })
        assertEquals("l1", found.single().metadata[SignalStore.META_ITEM])
    }

    @Test
    fun whatsNewListsRecentSignalsNewestFirst() = runTest {
        val handler = handler()
        assertEquals(
            context.getString(R.string.context_nothing_enabled),
            reply(handler, "what's new"),
        )
        enable()
        enable(LIST)
        intake.receive(MESSAGES_UID, MESSAGES, parcel(timestamp = now - 60_000))
        intake.receive(LIST_UID, LIST, parcel(itemId = "l1", type = "item", title = null))
        val reply = reply(handler, "what's new?")
        val lines = reply.lines()
        assertEquals(context.getString(R.string.signals_header), lines[0])
        assertTrue(lines[1], lines[1].startsWith("• Something new (Shopping list"))
        assertTrue(lines[2], lines[2].startsWith("• New message from Sam (Messages"))
    }

    @Test
    fun anythingNewFromAnAppOrAPerson() = runTest {
        val handler = handler()
        enable()
        enable(LIST)
        intake.receive(MESSAGES_UID, MESSAGES, parcel())
        intake.receive(LIST_UID, LIST, parcel(itemId = "l1", type = "item", title = "Added milk"))
        assertEquals(1, reply(handler, "anything new from the shopping list app").lines().size - 1)
        assertTrue(reply(handler, "is there anything new from sam").contains("Sam"))
        assertEquals(
            context.getString(R.string.signals_none_from, "alex"),
            reply(handler, "anything new from alex"),
        )
        now += 2 * DAY
        assertEquals(context.getString(R.string.signals_none), reply(handler, "what did i miss"))
    }

    @Test
    fun otherRequestsAreNotSignals() {
        val handler = handler()
        listOf("what's up", "new message to sam", "news", "what's the date").forEach {
            assertNull(it, handler.match(Utterance(it)))
        }
    }

    private fun handler() =
        SignalsHandler(
            context,
            Lexicon.english(),
            engine,
            grants,
            Provenance(context) { now },
            { now },
        )

    private suspend fun reply(handler: SignalsHandler, text: String): String {
        val match = requireNotNull(handler.match(Utterance(text))) { text }
        return (handler.execute(match) as IntentOutcome.Reply).text
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
        const val MESSAGES = "org.prauga.messages"
        const val LIST = "org.prauga.assistant.sample"
        const val MESSAGES_UID = 10_001
        const val LIST_UID = 10_002
        const val EVIL_UID = 10_003
        const val UNKNOWN_UID = 10_004
        val PUBLIC = Sensitivity.PUBLIC
        val SENSITIVE = Sensitivity.SENSITIVE
        val UIDS =
            mapOf(
                MESSAGES_UID to arrayOf(MESSAGES),
                LIST_UID to arrayOf(LIST),
                EVIL_UID to arrayOf("com.evil.app"),
            )
        val LABELS = mapOf(MESSAGES to "Messages", LIST to "Shopping list")
    }
}
