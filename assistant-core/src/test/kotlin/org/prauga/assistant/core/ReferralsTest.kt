// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.core

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.prauga.assistant.intent.Found
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.IntentParameter
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.PlatformGate
import org.prauga.assistant.intent.References
import org.prauga.assistant.intent.Referred
import org.prauga.assistant.intent.Utterance

class ReferralsTest {
    private val store = InMemoryConversationStore()

    private fun handler(
        id: String,
        pattern: String,
        slot: String,
        confidence: Float = 0.9f,
        permissions: Set<String> = emptySet(),
    ) =
        object : IntentHandler {
            override val descriptor =
                IntentDescriptor(
                    id,
                    id,
                    listOf(IntentParameter(slot, required = true)),
                    requiredPermissions = permissions,
                )
            private val matcher =
                PatternMatcher(id, listOf(PatternMatcher.rule(pattern, confidence, slot)))

            override fun match(utterance: Utterance) = matcher.match(utterance)

            override suspend fun execute(match: IntentMatch) =
                IntentOutcome.Reply("$id ${match.entities[slot]}")
        }

    private val references = References { detail ->
        when (detail.lowercase()) {
            "the number sam sent" ->
                Referred.Values(listOf(Found("+15550101", "+15550101, from Sam")), "Which number?")
            "the place sam sent" ->
                Referred.Values(
                    listOf(
                        Found("221B Baker Street", "Baker St, from Sam"),
                        Found("10 Downing Street", "Downing St, from Sam"),
                    ),
                    "Which place?",
                )
            "the link mom sent" -> Referred.Missing("No link from Mom.")
            else -> null
        }
    }

    private val assistant =
        Assistant(
            IntentEngine(
                listOf(
                    handler(
                        "call.number",
                        "call (?<number>\\+?\\d+)",
                        "number",
                        confidence = 0.95f,
                    ),
                    handler("call.contact", "call (?<subject>.+)", "subject", confidence = 0.8f),
                    handler("map", "navigate to (?<subject>.+)", "subject"),
                    handler("link", "open (?<subject>.+)", "subject"),
                ),
                object : PlatformGate {
                    override val sdkInt = 36

                    override fun isGranted(permission: String) = true
                },
                references = references,
            ),
            store,
        )

    @Test
    fun aDetailNamingOneThingRunsWithItAndSaysWhereItCameFrom() = runTest {
        val events = assistant.submit(null, "Call the number Sam sent").toList()
        assertEquals(
            listOf("+15550101, from Sam", "call.number +15550101"),
            events.filterIsInstance<AssistantEvent.Reply>().map { it.text },
        )
    }

    @Test
    fun aDetailIsReadBeforeAPermissionTheWholeRequestWouldNeed() = runTest {
        val withoutContacts =
            Assistant(
                IntentEngine(
                    listOf(
                        handler(
                            "call.number",
                            "call (?<number>\\+?\\d+)",
                            "number",
                            confidence = 0.95f,
                        ),
                        handler(
                            "call.contact",
                            "call (?<subject>.+)",
                            "subject",
                            confidence = 0.8f,
                            permissions = setOf(CONTACTS),
                        ),
                    ),
                    object : PlatformGate {
                        override val sdkInt = 36

                        override fun isGranted(permission: String) = permission != CONTACTS
                    },
                    references = references,
                ),
                store,
            )
        val events = withoutContacts.submit(null, "call the number Sam sent").toList()
        assertEquals(
            listOf("+15550101, from Sam", "call.number +15550101"),
            events.filterIsInstance<AssistantEvent.Reply>().map { it.text },
        )
    }

    @Test
    fun severalAreAskedAboutAndThePickRuns() = runTest {
        val events = assistant.submit(null, "navigate to the place sam sent").toList()
        val id = (events[0] as AssistantEvent.TurnStarted).conversationId
        val asked = events.filterIsInstance<AssistantEvent.Clarify>().single()
        assertEquals("Which place?", asked.question)
        assertEquals(
            listOf("Baker St, from Sam", "Downing St, from Sam"),
            asked.choices.map { it.displayName },
        )
        val ran = assistant.choose(id, asked.choices[1]).toList()
        assertEquals(
            "map 10 downing street",
            ran.filterIsInstance<AssistantEvent.Reply>().single().text.lowercase(),
        )
    }

    @Test
    fun nothingFoundSaysSoAndOtherDetailsAreLeftAlone() = runTest {
        val missing = assistant.submit(null, "open the link mom sent").toList()
        assertEquals(
            AssistantEvent.ActionFailed("No link from Mom.", "link"),
            missing.filterIsInstance<AssistantEvent.ActionFailed>().single(),
        )
        val plain = assistant.submit(null, "navigate to the airport").toList()
        assertEquals(
            listOf("map the airport"),
            plain.filterIsInstance<AssistantEvent.Reply>().map { it.text },
        )
    }

    private companion object {
        const val CONTACTS = "android.permission.READ_CONTACTS"
    }
}
