// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.search

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.capabilities.R
import org.prauga.assistant.capabilities.commands.CapabilityCommands
import org.prauga.assistant.capabilities.commands.ContactDirectory
import org.prauga.assistant.capabilities.commands.ContactPhone
import org.prauga.assistant.capabilities.commands.WebSearchCommand
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.context.ContextQuery
import org.prauga.assistant.context.ContextSource
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.PlatformGate
import org.prauga.assistant.intent.Resolution
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.platform.android.DeviceHandlers
import org.prauga.assistant.platform.android.R as PlatformR
import org.prauga.assistant.platform.android.handlers.CalendarEvent
import org.prauga.assistant.platform.android.handlers.CalendarEvents
import org.prauga.assistant.platform.android.handlers.LaunchableApp
import org.prauga.assistant.understanding.Lexicon
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PhoneSearchTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val lexicon = Lexicon.english()
    private val gate =
        object : PlatformGate {
            override val sdkInt = 35

            override fun isGranted(permission: String) = true
        }
    private val notes = ContextSource("org.prauga.notes", "Notes")
    private val shared =
        listOf(
            ContextItem("n1", "note", "Groceries", "milk, eggs", notes, 1L),
            ContextItem("n2", "note", "Milk", "", notes, 2L),
        )
    private val asked = mutableListOf<ContextQuery>()
    private val connected: suspend (ContextQuery) -> List<ContextItem> = { query ->
        asked += query
        shared.filter {
            it.title.contains(query.text.orEmpty(), ignoreCase = true) ||
                it.content.contains(query.text.orEmpty(), ignoreCase = true)
        }
    }

    private val vocabulary =
        object : IntentHandler {
            private val matcher =
                PatternMatcher.from(
                    VOCABULARY_ID,
                    lexicon.phrases(
                        VOCABULARY_ID,
                        mapOf("types" to setOf("memos"), "flags" to setOf("unread")),
                    ),
                )
            override val descriptor = IntentDescriptor(VOCABULARY_ID, VOCABULARY_ID)

            override fun match(utterance: Utterance) = matcher.match(utterance)

            override suspend fun execute(match: IntentMatch) = IntentOutcome.Reply("")
        }

    private fun source(scope: SearchScope, group: String, vararg titles: String) =
        object : SearchSource {
            override val scope = scope

            override suspend fun search(query: String) =
                titles
                    .map { SearchHit(it, SearchRank.of(query, it), group) }
                    .filter { it.rank > SearchRank.NONE }
        }

    private fun handler(sources: List<SearchSource>) =
        PhoneSearchHandler(context, lexicon, sources, Dispatchers.Unconfined)

    private val everything =
        listOf(
            source(SearchScope.APPS, "Apps", "Milk Tracker"),
            source(SearchScope.CONTACTS, "Contacts", "Sam Milk"),
            ConnectedAppsSource(context, connected),
        )

    private val engine =
        IntentEngine(
            DeviceHandlers.create(context, lexicon) +
                CapabilityCommands.create(
                    context,
                    lexicon,
                    contacts = ContactDirectory { emptyList() },
                ) +
                handler(everything) +
                vocabulary,
            gate,
            Utterance.Fillers.of(lexicon),
        )

    private fun intentOf(text: String): String? =
        (engine.resolve(text) as? Resolution.Matched)?.candidate?.match?.intentId

    private fun reply(text: String): String = runBlocking {
        val candidate = (engine.resolve(text) as Resolution.Matched).candidate
        (candidate.handler.execute(candidate.match) as IntentOutcome.Reply).text
    }

    @Test
    fun everySearchPhraseMeansOneIntent() {
        listOf(
                "search for milk",
                "find milk",
                "look up milk",
                "search my phone for milk",
                "search the phone for milk",
                "look up milk on my phone",
                "search for milk on my phone",
                "find sam in my contacts",
                "search my contacts for sam",
                "search spotify for jazz",
            )
            .forEach { assertEquals(it, PhoneSearchHandler.ID, intentOf(it)) }
    }

    @Test
    fun looksForWhatFollowsMyOrThe() {
        mapOf(
                "find my notes" to "notes",
                "look up the weather" to "weather",
                "find a restaurant" to "restaurant",
                "find the dentist in my calendar" to "dentist",
                "look up my mom on my phone" to "mom",
                "find my" to "my",
            )
            .forEach { (text, query) ->
                val match = (engine.resolve(text) as Resolution.Matched).candidate.match
                assertEquals(text, PhoneSearchHandler.ID, match.intentId)
                assertEquals(text, query, match.entities["query"])
            }
    }

    @Test
    fun aSearchWithNothingToLookForAsksWhatToFind() {
        listOf("search", "find", "look up", "search for", "search my phone", "search my phone for")
            .forEach {
                val resolution = engine.resolve(it)
                assertTrue(it, resolution is Resolution.MissingParameter)
                assertEquals(
                    it,
                    PhoneSearchHandler.ID,
                    (resolution as Resolution.MissingParameter).candidate.match.intentId,
                )
            }
    }

    @Test
    fun aMisspelledSearchIsSuggested() {
        assertEquals(Resolution.NoMatch, engine.resolve("serch for milk"))
        assertEquals(PhoneSearchHandler.ID, engine.suggest("serch for milk").first().match.intentId)
        assertTrue(
            engine.suggest("serch my phone for milk").any {
                it.match.intentId == PhoneSearchHandler.ID
            },
        )
    }

    @Test
    fun webAndAppWordsKeepTheirOwnIntents() {
        assertEquals(WebSearchCommand.ID, intentOf("search the web for kotlin"))
        assertEquals(WebSearchCommand.ID, intentOf("search for kotlin online"))
        assertEquals(WebSearchCommand.ID, intentOf("search google for kotlin"))
        assertEquals(WebSearchCommand.ID, intentOf("search for kotlin on google"))
        listOf("search for kotlin online", "search for kotlin on google").forEach {
            val match = (engine.resolve(it) as Resolution.Matched).candidate.match
            assertEquals(it, "kotlin", match.entities["subject"])
        }
        assertEquals(VOCABULARY_ID, intentOf("search my memos for milk"))
        assertEquals("command.map", intentOf("find coffee near me"))
    }

    @Test
    fun aSettingsWordIsASearchNotABatteryQuestion() {
        assertEquals(PhoneSearchHandler.ID, intentOf("search for battery"))
        assertEquals(PhoneSearchHandler.ID, intentOf("find battery settings"))
        assertEquals("device.battery", intentOf("battery level"))
        assertEquals("device.battery", intentOf("find battery level"))
        assertEquals("device.battery", intentOf("search for my battery percentage"))
    }

    @Test
    fun forInTheQueryIsNotAnAppName() {
        assertEquals(
            context.getString(R.string.search_nothing, "milk for dinner"),
            reply("search for milk for dinner"),
        )
    }

    @Test
    fun groupsWhatEachPlaceFoundBestFirst() {
        val text = reply("search my phone for milk")
        assertEquals(
            listOf(
                context.resources.getQuantityString(R.plurals.search_found, 4, 4, "milk"),
                "Notes: Milk, Groceries (milk, eggs)",
                "Apps: Milk Tracker",
                "Contacts: Sam Milk",
            ),
            text.lines(),
        )
        assertEquals("milk", asked.last().text)
    }

    @Test
    fun saysHonestlyWhenNothingMatches() {
        assertEquals(context.getString(R.string.search_nothing, "zebra"), reply("search for zebra"))
        assertEquals(
            context.getString(R.string.search_nothing_in, "milk", "spotify"),
            reply("search spotify for milk"),
        )
    }

    @Test
    fun namingAPlaceSearchesOnlyThere() {
        assertEquals(
            listOf(
                context.resources.getQuantityString(R.plurals.search_found, 1, 1, "milk"),
                "Contacts: Sam Milk",
            ),
            reply("search my contacts for milk").lines(),
        )
        assertTrue(reply("search notes for eggs").contains("Notes: Groceries (milk, eggs)"))
    }

    @Test
    fun namingAConnectedAppLooksOnlyInConnectedApps() = runBlocking {
        val looked = mutableListOf<SearchScope>()
        val recording =
            SearchScope.entries.map { place ->
                object : SearchSource {
                    override val scope = place

                    override suspend fun search(query: String): List<SearchHit> {
                        looked += place
                        return emptyList()
                    }
                }
            }
        val search = handler(recording)
        search.execute(
            IntentMatch(PhoneSearchHandler.ID, 1f, mapOf("query" to "jazz", "app" to "spotify")),
        )
        assertEquals(listOf(SearchScope.CONNECTED), looked)
        looked.clear()
        search.execute(
            IntentMatch(PhoneSearchHandler.ID, 1f, mapOf("query" to "milk", "app" to "apps")),
        )
        assertEquals(setOf(SearchScope.APPS, SearchScope.CONNECTED), looked.toSet())
    }

    @Test
    fun findsInAConnectedAppNamedAtTheEnd() {
        assertEquals(
            listOf(
                context.resources.getQuantityString(R.plurals.search_found, 2, 2, "milk"),
                "Notes: Milk, Groceries (milk, eggs)",
            ),
            reply("find milk in my notes").lines(),
        )
        assertEquals(
            context.getString(R.string.search_nothing_in, "jazz", "spotify"),
            reply("look for jazz in the spotify app"),
        )
    }

    @Test
    fun inMyAppsNamesTheAppsPlace() {
        val match = (engine.resolve("find milk in my apps") as Resolution.Matched).candidate.match
        assertEquals(mapOf("query" to "milk", "app" to "apps"), match.entities)
    }

    @Test
    fun myAppsIncludesWhatConnectedAppsShare() {
        assertEquals(
            listOf(
                context.resources.getQuantityString(R.plurals.search_found, 3, 3, "milk"),
                "Notes: Milk, Groceries (milk, eggs)",
                "Apps: Milk Tracker",
            ),
            reply("search for milk in my apps").lines(),
        )
    }

    @Test
    fun capsEachPlaceAndTheWholeReply() = runBlocking {
        val many =
            listOf(
                source(SearchScope.APPS, "Apps", "Pay 1", "Pay 2", "Pay 3", "Pay 4", "Pay 5"),
                source(SearchScope.SETTINGS, "Settings", "Pay settings"),
                source(SearchScope.CONTACTS, "Contacts", "Payton A", "Payton B", "Payton C"),
                source(SearchScope.CALENDAR, "Calendar", "Pay rent", "Pay tax", "Pay bill"),
            )
        val text =
            (handler(many).execute(IntentMatch(PhoneSearchHandler.ID, 1f, mapOf("query" to "pay")))
                    as IntentOutcome.Reply)
                .text
        val lines = text.lines()
        assertEquals(
            context.resources.getQuantityString(R.plurals.search_found, 12, 12, "pay"),
            lines[0],
        )
        val shown = lines.drop(1).sumOf { line -> line.substringAfter(": ").split(", ").size }
        assertEquals(8, shown)
        assertTrue(lines.contains("Apps: Pay 1, Pay 2, Pay 3 and 2 more"))
        assertTrue(lines.contains("Settings: Pay settings"))
    }

    @Test
    fun aSlowPlaceDoesNotHoldUpTheRest() = runBlocking {
        val slow =
            object : SearchSource {
                override val scope = SearchScope.CONNECTED
                override val timeoutMillis = 50L

                override suspend fun search(query: String): List<SearchHit> {
                    delay(10_000)
                    return listOf(SearchHit("Late", SearchRank.EXACT, "Slow"))
                }
            }
        val sources = listOf(slow, source(SearchScope.APPS, "Apps", "Milk Tracker"))
        val text =
            (handler(sources)
                    .execute(IntentMatch(PhoneSearchHandler.ID, 1f, mapOf("query" to "milk")))
                    as IntentOutcome.Reply)
                .text
        assertEquals("Apps: Milk Tracker", text.lines().last())
    }

    @Test
    fun aPlaceThatBlocksOrFailsDoesNotHoldUpTheRest() = runBlocking {
        val release = CountDownLatch(1)
        val blocking =
            object : SearchSource {
                override val scope = SearchScope.CONTACTS
                override val timeoutMillis = 100L

                override suspend fun search(query: String): List<SearchHit> {
                    // Like a content provider query: blocks and ignores cancellation.
                    release.await(5, TimeUnit.SECONDS)
                    return listOf(SearchHit("Late", SearchRank.EXACT, "Blocked"))
                }
            }
        val failing =
            object : SearchSource {
                override val scope = SearchScope.CALENDAR

                override suspend fun search(query: String): List<SearchHit> =
                    throw IllegalStateException("provider went away")
            }
        val sources = listOf(blocking, failing, source(SearchScope.APPS, "Apps", "Milk Tracker"))
        val started = System.nanoTime()
        val text =
            (PhoneSearchHandler(context, lexicon, sources, Dispatchers.IO)
                    .execute(IntentMatch(PhoneSearchHandler.ID, 1f, mapOf("query" to "milk")))
                    as IntentOutcome.Reply)
                .text
        release.countDown()
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) < 2_000)
        assertEquals(
            listOf(
                context.resources.getQuantityString(R.plurals.search_found, 1, 1, "milk"),
                "Apps: Milk Tracker",
            ),
            text.lines(),
        )
    }

    @Test
    fun findsInstalledAppsByName() = runBlocking {
        val apps = listOf("Google Calendar", "Calculator", "Calendar", "Cal", "Camera")
        val source = AppsSource(context) { apps.map { LaunchableApp(it, it.lowercase()) } }
        assertEquals(
            listOf("Cal", "Calendar", "Calculator", "Google Calendar"),
            source.search("cal").map { it.title },
        )
    }

    @Test
    fun findsSettingsPagesByNameAndByTheirWords() = runBlocking {
        val source = SettingsSource(context, lexicon)
        assertEquals(
            listOf(context.getString(PlatformR.string.settings_page_display)),
            source.search("brightness").map { it.title },
        )
        assertEquals(
            context.getString(PlatformR.string.settings_page_bluetooth),
            source.search("bluetooth").first().title,
        )
        assertTrue(source.search("zebra").isEmpty())
    }

    @Test
    fun thePhoneSearchLooksInSettings() = runBlocking {
        val search =
            PhoneSearch.create(context, lexicon, { emptyList() }, io = Dispatchers.Unconfined)
        val match = checkNotNull(search.match(Utterance("search my phone for wifi")))
        val text = (search.execute(match) as IntentOutcome.Reply).text
        assertEquals(
            context.getString(R.string.search_source_settings) +
                ": " +
                context.getString(PlatformR.string.settings_page_wifi),
            text.lines().last(),
        )
    }

    @Test
    fun findsContactsOnlyWhenVeyaMayAlreadyReadThem() = runBlocking {
        val people =
            listOf(
                ContactPhone(1, "Sam Lee", "+15550101", primary = false, mobile = true),
                ContactPhone(1, "Sam Lee", "+15550102", primary = true, mobile = false),
                ContactPhone(2, "Samira Khan", "+15550300", primary = false, mobile = true),
                ContactPhone(3, "Sam", "+15550400", primary = false, mobile = true),
            )
        val asked = mutableListOf<String>()
        val directory = ContactDirectory { word ->
            asked += word
            people.filter { person ->
                person.name.split(' ').any { it.startsWith(word, ignoreCase = true) }
            }
        }
        var granted = true
        val permissions =
            object : PlatformGate {
                override val sdkInt = 35

                override fun isGranted(permission: String) = granted
            }
        val source = ContactsSource(context, directory, permissions)
        assertEquals(listOf("Sam", "Sam Lee", "Samira Khan"), source.search("sam").map { it.title })
        assertEquals(listOf("Sam Lee"), source.search("sam lee").map { it.title })
        granted = false
        asked.clear()
        assertTrue(source.search("sam").isEmpty())
        assertTrue(asked.isEmpty())
    }

    @Test
    fun findsUpcomingEventsOnlyWhenVeyaMayAlreadyReadThem() = runBlocking {
        val now = Instant.parse("2026-11-24T10:00:00Z")
        val day = TimeUnit.DAYS.toMillis(1)
        val start = now.toEpochMilli()
        val all =
            listOf(
                CalendarEvent("Team standup", start + day, start + day + 900_000, false),
                CalendarEvent("Team standup", start + 2 * day, start + 2 * day + 900_000, false),
                CalendarEvent("Dentist", start + 3 * day, start + 3 * day + 3_600_000, false),
                CalendarEvent("Standup retro", start + 4 * day, start + 4 * day + 3_600_000, false),
            )
        val windows = mutableListOf<Pair<Long, Long>>()
        val calendar = CalendarEvents { from, to ->
            windows += from to to
            all.filter { it.begin in from until to }
        }
        var granted = true
        val permissions =
            object : PlatformGate {
                override val sdkInt = 35

                override fun isGranted(permission: String) = granted
            }
        val source =
            CalendarSource(context, calendar, permissions, Clock.fixed(now, ZoneOffset.UTC))
        val found = source.search("standup")
        assertEquals(2, found.size)
        assertTrue(found[0].title.startsWith("Standup retro ("))
        assertTrue(found[1].title.startsWith("Team standup ("))
        assertEquals(start to start + 30 * day, windows.single())
        assertTrue(source.search("zebra").isEmpty())
        granted = false
        windows.clear()
        assertTrue(source.search("dentist").isEmpty())
        assertTrue(windows.isEmpty())
    }

    @Test
    fun ranksExactThenPrefixThenWordThenAnywhere() {
        assertEquals(SearchRank.EXACT, SearchRank.kind("milk", "Milk"))
        assertEquals(SearchRank.PREFIX, SearchRank.kind("milk", "Milk Tracker"))
        assertEquals(SearchRank.WORD, SearchRank.kind("milk", "Sam Milk"))
        assertEquals(SearchRank.WORD, SearchRank.kind("milk", "oat-milk"))
        assertEquals(SearchRank.CONTAINS, SearchRank.kind("milk", "Buttermilk"))
        assertEquals(SearchRank.NONE, SearchRank.kind("milk", "Mil"))
        assertEquals(SearchRank.NONE, SearchRank.kind("milk", "Eggs"))
    }

    @Test
    fun ignoresSpacesHyphensAndAccents() {
        assertEquals(SearchRank.EXACT, SearchRank.kind("whats app", "WhatsApp"))
        assertEquals(SearchRank.EXACT, SearchRank.kind("you tube", "YouTube"))
        assertEquals(SearchRank.EXACT, SearchRank.kind("wifi", "Wi-Fi"))
        assertEquals(SearchRank.EXACT, SearchRank.kind("cafe", "Café"))
        assertEquals(SearchRank.PREFIX, SearchRank.kind("whats app", "WhatsApp Business"))
        assertEquals(SearchRank.PREFIX, SearchRank.kind("wifi", "Wi-Fi calling"))
        assertEquals(SearchRank.WORD, SearchRank.kind("wifi", "Turn on Wi-Fi"))
        assertEquals(SearchRank.NONE, SearchRank.kind("- ", "Wi-Fi"))
        assertEquals(SearchRank.NONE, SearchRank.kind("whats up", "WhatsApp"))
    }

    @Test
    fun findsEveryWordInAnyOrder() {
        assertEquals(SearchRank.WORDS, SearchRank.kind("calling wifi", "Wi-Fi calling"))
        assertEquals(SearchRank.WORDS, SearchRank.kind("call wi", "Wi-Fi calling"))
        assertEquals(SearchRank.WORDS, SearchRank.kind("tracker milk", "Milk Tracker"))
        assertEquals(SearchRank.NONE, SearchRank.kind("calling wifo", "Wi-Fi calling"))
        assertEquals(SearchRank.NONE, SearchRank.kind("alling wifi", "Wi-Fi calling"))
        assertTrue(SearchRank.kind("calling wifi", "Wi-Fi calling") > SearchRank.CONTAINS)
        assertTrue(SearchRank.kind("calling wifi", "Wi-Fi calling") < SearchRank.WORD)
    }

    @Test
    fun aMatchInTheNameBeatsOneInADetail() {
        assertTrue(SearchRank.of("milk", "Buttermilk") > SearchRank.ofDetail("milk", "Milk"))
        assertEquals(SearchRank.NONE, SearchRank.of("milk", "Eggs"))
        assertEquals(SearchRank.NONE, SearchRank.ofDetail("milk", "Eggs"))
        val found = runBlocking {
            ConnectedAppsSource(context) {
                    listOf(
                        ContextItem("n1", "note", "Shopping", "milk", notes, 1L),
                        ContextItem("n2", "note", "Buttermilk pancakes", "", notes, 2L),
                    )
                }
                .search("milk")
        }
        assertEquals("Buttermilk pancakes", found.sortedWith(SearchResults.BEST_FIRST)[0].title)
    }

    @Test
    fun ofEqualRanksTheCloserLengthComesFirst() = runBlocking {
        val apps = listOf("Wi-Fi calling", "Wi-Fi", "WhatsApp", "Whats New")
        val source = AppsSource(context) { apps.map { LaunchableApp(it, it.lowercase()) } }
        assertEquals(listOf("Wi-Fi", "Wi-Fi calling"), source.search("wi").map { it.title })
        assertEquals(listOf("WhatsApp"), source.search("whats app").map { it.title })
        val grouped =
            SearchResults.group(
                listOf(
                    SearchHit("Wi-Fi calling", SearchRank.PREFIX, "Settings", 10),
                    SearchHit("Wi-Fi", SearchRank.PREFIX, "Settings", 3),
                ),
                perGroup = 3,
                total = 8,
            )
        assertEquals(listOf("Wi-Fi", "Wi-Fi calling"), grouped.single().shown.map { it.title })
    }

    private companion object {
        const val VOCABULARY_ID = "context.vocabulary"
    }

    @Test
    fun searchesForSharedTextOnlyWhenItIsShort() {
        fun searched(text: String) =
            engine.offers(text).firstOrNull { it.match.intentId == PhoneSearchHandler.ID }
        val offered = checkNotNull(searched("milk"))
        assertEquals(
            reply("search for milk"),
            runBlocking { (offered.handler.execute(offered.match) as IntentOutcome.Reply).text },
        )
        assertEquals(null, searched("milk\neggs"))
        assertEquals(null, searched("milk ".repeat(20)))
    }
}
