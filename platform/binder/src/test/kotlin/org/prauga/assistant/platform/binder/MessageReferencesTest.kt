// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.context.ContextEngine
import org.prauga.assistant.context.ContextGrant
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.context.ContextProvider
import org.prauga.assistant.context.ContextProviderDescriptor
import org.prauga.assistant.context.ContextQuery
import org.prauga.assistant.context.ContextSource
import org.prauga.assistant.context.ContextTypeInfo
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.intent.Referred
import org.prauga.assistant.understanding.Lexicon
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MessageReferencesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val lexicon = Lexicon.english()
    private val grants = IntegrationGrants(context)
    private val engine = ContextEngine(grants)
    private var enabled = true
    private val readiness =
        object : ContextReadiness {
            override fun anyEnabled() = enabled

            override suspend fun ensureConnected(timeoutMillis: Long) = Unit
        }
    private val source = ContextSource("org.prauga.messages", "Messages")
    private val items = mutableListOf<ContextItem>()
    private val now = ZonedDateTime.of(2026, 12, 19, 15, 0, 0, 0, ZoneOffset.UTC)
    private val places = listOf("221B Baker Street", "10 Downing Street")
    private val android = AndroidMentions(context)
    private val mentions = Mentions { kind, text ->
        if (kind == MentionKind.PLACE) places.filter { it in text } else android.of(kind, text)
    }
    private val references =
        MessageReferences(
            context,
            lexicon,
            engine,
            readiness,
            mentions,
            clock = { now.toInstant().toEpochMilli() },
            zone = { ZoneOffset.UTC },
        )

    private fun message(who: String, text: String, hoursAgo: Long, type: String = "message") {
        val at = now.minusHours(hoursAgo).toInstant().toEpochMilli()
        items +=
            ContextItem(
                "$who:$at",
                type,
                who,
                text,
                source,
                at,
                sensitivity = Sensitivity.SENSITIVE,
            )
    }

    private fun connect(vocabulary: List<ContextTypeInfo> = emptyList()) {
        grants.set(source.packageName, ContextGrant(true, Sensitivity.SENSITIVE))
        engine.register(
            object : ContextProvider {
                override val descriptor =
                    ContextProviderDescriptor(
                        "live:${source.packageName}",
                        source.packageName,
                        source.label,
                        setOf("message", "note"),
                        Sensitivity.SENSITIVE,
                        vocabulary,
                    )

                override suspend fun query(query: ContextQuery): List<ContextItem> = items.filter {
                    (query.types.isEmpty() || it.type in query.types) &&
                        it.title.contains(query.text.orEmpty(), ignoreCase = true)
                }
            },
        )
    }

    private fun find(detail: String): Referred? = runBlocking { references.find(detail) }

    private fun values(detail: String): List<String> =
        (find(detail) as Referred.Values).values.map { it.value }

    @Test
    fun readsTheWaysToNameWhatSomeoneSent() {
        connect()
        message("Sam", "Meet me at 221B Baker Street", hoursAgo = 20)
        listOf(
                "the address Sam sent yesterday",
                "the place sam shared",
                "that location Sam texted me",
                "the restaurant from Sam's message",
                "the address in Sam's text yesterday",
                "the address from sam",
                "address sam sent",
            )
            .forEach { assertEquals(it, listOf("221B Baker Street"), values(it)) }
        listOf("the airport", "sam", "the address", "sam's place", "the place", "address from sam")
            .forEach {
                assertNull(it, find(it))
            }
        assertTrue(find("the place nobody sent") is Referred.Missing)
    }

    @Test
    fun theNewestMessageWithOneWinsAndSaysWhereItCameFrom() {
        connect()
        message("Sam", "Old place: 10 Downing Street", hoursAgo = 50)
        message("Sam", "New place: 221B Baker Street", hoursAgo = 20)
        message("Sam", "see you there", hoursAgo = 1)
        message("Mom", "Come to 10 Downing Street", hoursAgo = 1)
        val found = (find("the place sam sent") as Referred.Values).values.single()
        assertEquals("221B Baker Street", found.value)
        assertTrue(found.label, found.label.startsWith("221B Baker Street, from Sam (Messages"))
    }

    @Test
    fun aDayKeepsToThatDay() {
        connect()
        message("Sam", "Meet at 221B Baker Street", hoursAgo = 20)
        assertEquals(listOf("221B Baker Street"), values("the address sam sent yesterday"))
        val missing = find("the address Sam sent today") as Referred.Missing
        assertEquals(
            "I didn't find any address from “Sam” today in the apps you connected.",
            missing.text,
        )
    }

    @Test
    fun severalInOneMessageAreAskedAbout() {
        connect()
        message("Sam", "Either https://example.com/a or https://example.com/b", hoursAgo = 2)
        val found = find("the link sam sent") as Referred.Values
        assertEquals(
            listOf("https://example.com/a", "https://example.com/b"),
            found.values.map { it.value },
        )
        assertEquals("Which link?", found.question)
    }

    @Test
    fun aNumberHasTheDigitsOfAPhoneNumber() {
        connect()
        message("Sam", "Call at 5 on +1 555 010 1234", hoursAgo = 2)
        assertEquals(listOf("+1 555 010 1234"), values("the number sam sent"))
    }

    @Test
    fun onlyMessagesCountWhenTheAppSaysWhichAreMessages() {
        connect(listOf(ContextTypeInfo("message", "Messages", listOf("messages"))))
        message("Sam", "Sam's office is at 10 Downing Street", hoursAgo = 1, type = "note")
        message("Sam", "Meet at 221B Baker Street", hoursAgo = 30)
        assertEquals(listOf("221B Baker Street"), values("the address sam sent"))
    }

    @Test
    fun saysWhenNoAppIsConnected() {
        enabled = false
        assertEquals(
            Referred.Missing("No apps are sharing with Veya yet. Turn them on in Apps."),
            find("the address sam sent"),
        )
    }
}
