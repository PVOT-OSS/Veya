// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.commands

import android.app.Application
import android.app.SearchManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.capabilities.Capability
import org.prauga.assistant.capabilities.R
import org.prauga.assistant.capabilities.example
import org.prauga.assistant.context.MyCard
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.PlatformGate
import org.prauga.assistant.intent.Resolution
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.platform.android.DeviceHandlers
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.Writer
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CapabilityCommandsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val packages = shadowOf(context.packageManager)
    private val lexicon = Lexicon.english()
    private val now = ZonedDateTime.of(2026, 11, 24, 10, 15, 0, 0, ZoneOffset.UTC)
    private val gate =
        object : PlatformGate {
            override val sdkInt = 35

            override fun isGranted(permission: String) = true
        }
    private val people =
        listOf(
            ContactPhone(1, "Sam Lee", "+15550101", primary = false, mobile = true),
            ContactPhone(1, "Sam Lee", "+15550102", primary = true, mobile = false),
            ContactPhone(2, "Mom", "+15550200", primary = false, mobile = true),
            ContactPhone(2, "Mom", "(555) 0200", primary = false, mobile = true),
            ContactPhone(3, "Samira Khan", "+15550300", primary = false, mobile = true),
            ContactPhone(4, "Alex Roy", "+15550400", primary = false, mobile = true),
            ContactPhone(5, "Alex Kim", "+15550500", primary = false, mobile = true),
            ContactPhone(6, "Jo Park", "+15550601", primary = false, mobile = true),
            ContactPhone(6, "Jo Park", "+15550602", primary = false, mobile = true),
            ContactPhone(6, "Jo Park", "+15550603", primary = false, mobile = false),
        )
    private val contacts = ContactDirectory { word ->
        people.filter { person ->
            person.name.split(' ').any { it.startsWith(word, ignoreCase = true) }
        }
    }
    private val addresses =
        listOf(
            ContactEmail(1, "Sam Lee", "sam@work.example", primary = false),
            ContactEmail(1, "Sam Lee", "Sam.Lee@example.com", primary = true),
            ContactEmail(4, "Alex Roy", "alex@roy.example", primary = false),
            ContactEmail(5, "Alex Kim", "alex@kim.example", primary = false),
            ContactEmail(6, "Jo Park", "jo@old-job.example", primary = false),
            ContactEmail(6, "Jo Park", "jo@park.example", primary = false),
            ContactEmail(6, "Jo Park", "JO@park.example", primary = false),
        )
    private val emails = EmailDirectory { word ->
        addresses.filter { person ->
            person.name.split(' ').any { it.startsWith(word, ignoreCase = true) }
        }
    }
    private val me = FakeMyInformationStore()
    private val engine =
        IntentEngine(
            DeviceHandlers.create(context, lexicon) +
                CapabilityCommands.create(
                    context,
                    lexicon,
                    { now },
                    contacts,
                    emails,
                    myInformation = me,
                ),
            gate,
            Utterance.Fillers.of(lexicon),
        )

    private fun app(packageName: String, label: String, vararg filters: IntentFilter) {
        val info =
            ApplicationInfo().apply {
                this.packageName = packageName
                nonLocalizedLabel = label
            }
        val activity =
            ActivityInfo().apply {
                this.packageName = packageName
                name = "$packageName.Main"
                applicationInfo = info
                exported = true
            }
        packages.installPackage(
            PackageInfo().apply {
                this.packageName = packageName
                applicationInfo = info
            },
        )
        val component = ComponentName(packageName, activity.name)
        packages.addOrUpdateActivity(activity)
        filters.forEach { packages.addIntentFilterForActivity(component, it) }
    }

    private fun filter(action: String, scheme: String? = null, type: String? = null) =
        IntentFilter(action).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            if (action == Intent.ACTION_VIEW && scheme == "https")
                addCategory(Intent.CATEGORY_BROWSABLE)
            scheme?.let(::addDataScheme)
            type?.let(::addDataType)
        }

    private fun intentOf(text: String): String? =
        (engine.resolve(text) as? Resolution.Matched)?.candidate?.match?.intentId

    private fun run(text: String): IntentOutcome {
        val candidate = (engine.resolve(text) as Resolution.Matched).candidate
        return runBlocking { candidate.handler.execute(candidate.match) }
    }

    private fun started(): Intent = shadowOf(context).nextStartedActivity

    @Test
    fun understandsEachCommand() {
        listOf(
                "set a timer for 10 minutes" to TimerCommand.ID,
                "10 minute timer" to TimerCommand.ID,
                "set an alarm for 7am" to AlarmCommand.ID,
                "wake me up at 6:30" to AlarmCommand.ID,
                "show my alarms" to ShowAlarmsCommand.ID,
                "directions to the eiffel tower" to MapCommand.ID,
                "find coffee near me" to MapCommand.ID,
                "search the web for kotlin flows" to WebSearchCommand.ID,
                "play lo-fi beats" to PlayCommand.ID,
                "open example.org" to LinkCommand.ID,
                "open the https://example.com/menu" to LinkCommand.ID,
                "take a photo" to "command.photo",
                "record a video" to "command.video",
                "start recording" to "command.audio",
                "add dinner with sam tomorrow at 8" to EventCommand.ID,
                "call +1 555 123 4567" to CallCommand.ID,
                "text 5551234 running late" to TextCommand.ID,
            )
            .forEach { (text, id) -> assertEquals(text, id, intentOf(text)) }
    }

    /** The examples README.md and the store listing promise; keep them in step with this list. */
    @Test
    fun everyDocumentedExampleIsUnderstood() {
        listOf(
                "what's my battery" to "device.battery",
                "turn on the flashlight" to "device.torch.on",
                "turn off the flashlight" to "device.torch.off",
                "what time is it" to "time.now",
                "open wifi settings" to "settings.open",
                "open camera" to "app.open",
                "set a timer for 5 minutes" to TimerCommand.ID,
                "wake me up at 7" to AlarmCommand.ID,
                "show my alarms" to ShowAlarmsCommand.ID,
                "navigate to the station" to MapCommand.ID,
                "search the web for pasta recipes" to WebSearchCommand.ID,
                "open example.org" to LinkCommand.ID,
                "play some jazz" to PlayCommand.ID,
                "take a photo" to "command.photo",
                "record a voice note" to "command.audio",
                "add lunch with Alex tomorrow at 1pm" to EventCommand.ID,
                "what's my next meeting" to "calendar.next",
                "am I free on friday" to "calendar.day",
                "call Sam Lee" to ContactCommand.CALL_ID,
                "text mom saying hi" to ContactCommand.TEXT_ID,
                "call 555 0100" to CallCommand.ID,
                "what's 18% of 240" to "math.calculate",
                "seven times six" to "math.calculate",
                "square root of 81" to "math.calculate",
                "5 miles in km" to "math.convert",
                "convert 212 f to celsius" to "math.convert",
                "how many cups in a liter" to "math.convert",
                "how many days until christmas" to "date.until",
                "what date is 3 weeks from now" to "date.which",
                "when is halloween" to "date.which",
            )
            .forEach { (text, id) -> assertEquals(text, id, intentOf(text)) }
    }

    @Test
    fun everyHomeExampleIsUnderstoodAsItsCommand() {
        Capability.entries.forEach { capability ->
            val example = capability.example?.let(context::getString) ?: return@forEach
            val id = intentOf(example)
            assertTrue(
                "$capability: “$example” → $id",
                id?.startsWith("command.") == true || id?.startsWith("compose.") == true,
            )
        }
    }

    @Test
    fun leavesOtherRequestsToTheirHandlers() {
        assertEquals("app.open", intentOf("open camera"))
        assertEquals("app.open", intentOf("start maps"))
        assertEquals("settings.open", intentOf("open wifi settings"))
        assertNull(intentOf("add a contact"))
        assertEquals(ContactCommand.CALL_ID, intentOf("call mom"))
    }

    @Test
    fun startsATimerWithoutShowingTheClock() {
        app("org.lineageos.deskclock", "Clock", filter(AlarmClock.ACTION_SET_TIMER))
        val outcome = run("set a timer for an hour and a half")
        val intent = started()
        assertEquals(AlarmClock.ACTION_SET_TIMER, intent.action)
        assertEquals(5_400, intent.getIntExtra(AlarmClock.EXTRA_LENGTH, 0))
        assertTrue(intent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false))
        assertEquals("org.lineageos.deskclock", intent.`package`)
        assertTrue(outcome.toString(), (outcome as IntentOutcome.Reply).text.contains("Clock"))
    }

    @Test
    fun setsAlarmsOnlyWithinADay() {
        app("org.lineageos.deskclock", "Clock", filter(AlarmClock.ACTION_SET_ALARM))
        run("wake me up at 6:30 am")
        val intent = started()
        assertEquals(6, intent.getIntExtra(AlarmClock.EXTRA_HOUR, -1))
        assertEquals(30, intent.getIntExtra(AlarmClock.EXTRA_MINUTES, -1))
        assertTrue(run("set an alarm for next friday at 8am") is IntentOutcome.Failed)
    }

    @Test
    fun aNamedAppGetsTheWorkAndKeepsTheUsersCapitals() {
        app("app.organicmaps", "Organic Maps", filter(Intent.ACTION_VIEW, scheme = "geo"))
        app(
            "com.google.android.apps.maps",
            "Google Maps",
            filter(Intent.ACTION_VIEW, scheme = "geo"),
        )
        val outcome = run("Directions to the Eiffel Tower in Organic Maps")
        val intent = started()
        assertEquals("app.organicmaps", intent.`package`)
        assertEquals("geo:0,0?q=the%20Eiffel%20Tower", intent.dataString)
        assertEquals(
            "Showing the Eiffel Tower in Organic Maps.",
            (outcome as IntentOutcome.Reply).text,
        )
    }

    @Test
    fun wordsThatAreNotAnAppStayInTheSubject() {
        app(
            "com.android.calendar",
            "Samsung Calendar",
            filter(Intent.ACTION_INSERT, type = "vnd.android.cursor.dir/event"),
        )
        run("add Dinner with Sam tomorrow at 8pm")
        val intent = started()
        assertEquals("Dinner with Sam", intent.getStringExtra(CalendarContract.Events.TITLE))
        val begin = ZonedDateTime.of(2026, 11, 25, 20, 0, 0, 0, ZoneOffset.UTC)
        assertEquals(
            begin.toInstant().toEpochMilli(),
            intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0),
        )
    }

    @Test
    fun webSearchSaysItGoesOnline() {
        app("org.mozilla.firefox", "Firefox", filter(Intent.ACTION_WEB_SEARCH))
        val outcome = run("search the web for kotlin flows") as IntentOutcome.Reply
        assertEquals("kotlin flows", started().getStringExtra(SearchManager.QUERY))
        assertTrue(outcome.text, outcome.text.contains("online through Firefox"))
    }

    @Test
    fun linksKeepTheirCase() {
        app("org.mozilla.firefox", "Firefox", filter(Intent.ACTION_VIEW, scheme = "https"))
        run("open Example.org/Docs/Intro")
        assertEquals("https://Example.org/Docs/Intro", started().dataString)
    }

    @Test
    fun numbersAreDialledAndTextedButNeverSent() {
        app("com.android.dialer", "Phone", filter(Intent.ACTION_DIAL, scheme = "tel"))
        app("com.android.messaging", "Messaging", filter(Intent.ACTION_SENDTO, scheme = "smsto"))
        run("call +1 (555) 123-4567")
        assertEquals("+15551234567", started().data?.schemeSpecificPart)
        run("text 555 1234 running late")
        val text = started()
        assertEquals(Intent.ACTION_SENDTO, text.action)
        assertEquals("smsto:5551234", text.dataString)
        assertEquals("running late", text.getStringExtra("sms_body"))
    }

    @Test
    fun capturesOpenTheCameraApp() {
        app("org.lineageos.aperture", "Camera", filter(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        val outcome = run("take a photo of the sunset") as IntentOutcome.Reply
        assertEquals(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA, started().action)
        assertEquals("Opening Camera to take a photo.", outcome.text)
    }

    @Test
    fun saysSoWhenNoAppCanDoIt() {
        val outcome = run("record a video")
        assertTrue(outcome is IntentOutcome.Failed)
        assertNull(shadowOf(context).nextStartedActivity)
    }

    @Test
    fun aMissingDetailIsAskedFor() {
        listOf(
                "set a timer",
                "set an alarm",
                "call",
                "navigate",
                "search the web",
                "play",
                "open a website",
                "add an event",
                "email",
                "write an email",
                "draft a text",
                "compose a message to sam lee",
            )
            .forEach { text ->
                val resolution = engine.resolve(text)
                assertTrue("$text → $resolution", resolution is Resolution.MissingParameter)
                val question = (resolution as Resolution.MissingParameter).parameter.question
                assertTrue(text, !question.isNullOrBlank())
            }
    }

    @Test
    fun callsAndTextsPeopleByName() {
        app("com.android.dialer", "Phone", filter(Intent.ACTION_DIAL, scheme = "tel"))
        app("com.android.messaging", "Messaging", filter(Intent.ACTION_SENDTO, scheme = "smsto"))
        assertEquals(ContactCommand.CALL_ID, intentOf("call Sam Lee"))
        assertEquals(CallCommand.ID, intentOf("call 555 0100"))
        val call = run("Call Sam Lee") as IntentOutcome.Reply
        assertEquals("+15550102", started().data?.schemeSpecificPart)
        assertEquals(
            "Opening Phone with Sam Lee (+15550102, from your contacts) ready to call.",
            call.text,
        )
        run("text mom saying running late")
        val text = started()
        assertEquals("+15550200", text.data?.schemeSpecificPart)
        assertEquals("running late", text.getStringExtra("sms_body"))
        run("message Sam Lee I'm outside")
        assertEquals("I'm outside", started().getStringExtra("sms_body"))
    }

    @Test
    fun saysWhenANameIsMissingOrUnclear() {
        val several = run("call alex") as IntentOutcome.Failed
        assertEquals(
            "Several contacts match “alex”: Alex Roy, Alex Kim. Say the full name.",
            several.text,
        )
        assertTrue(run("call bob") is IntentOutcome.Failed)
        assertNull(shadowOf(context).nextStartedActivity)
    }

    @Test
    fun asksWhichNumberWhenAContactHasTwoEquallyGoodOnes() {
        app("com.android.dialer", "Phone", filter(Intent.ACTION_DIAL, scheme = "tel"))
        app("com.android.messaging", "Messaging", filter(Intent.ACTION_SENDTO, scheme = "smsto"))
        val asked = run("text Jo Park saying on my way") as IntentOutcome.Choices
        assertNull(shadowOf(context).nextStartedActivity)
        assertEquals("Jo Park has 2 numbers in your contacts.", asked.text)
        assertEquals("Which number should I use?", asked.question)
        assertEquals(listOf("+15550601", "+15550602"), asked.options.map { it.label })
        val picked = asked.options[1]
        val candidate = (engine.resolve(picked.intentId, picked.entities) as Resolution.Matched)
        runBlocking { candidate.candidate.handler.execute(candidate.candidate.match) }
        val text = started()
        assertEquals("+15550602", text.data?.schemeSpecificPart)
        assertEquals("on my way", text.getStringExtra("sms_body"))
        assertTrue(run("call jo") is IntentOutcome.Choices)
        assertEquals(
            "I couldn't find “Jo Park soon” in your contacts.",
            (run("call Jo Park soon") as IntentOutcome.Failed).text,
        )
        assertEquals(run("call Sam Lee soon")::class, run("call Jo Park soon")::class)
    }

    @Test
    fun theSameNumberSavedTwiceIsNotAskedAbout() {
        assertEquals(
            ContactMatch.Found.One("Mom", "+15550200", ""),
            ContactMatch.find("mom", contacts),
        )
    }

    @Test
    fun asksWhichAddressWhenAContactHasTwoEquallyGoodOnes() {
        app("org.example.mail", "Mail", filter(Intent.ACTION_SENDTO, scheme = "mailto"))
        val asked = run("email Jo Park about the invoice") as IntentOutcome.Choices
        assertNull(shadowOf(context).nextStartedActivity)
        assertEquals("Jo Park has 2 email addresses in your contacts.", asked.text)
        assertEquals("Which address should I use?", asked.question)
        assertEquals(
            listOf("jo@old-job.example", "jo@park.example"),
            asked.options.map { it.label },
        )
        val picked = asked.options[1]
        val candidate = (engine.resolve(picked.intentId, picked.entities) as Resolution.Matched)
        runBlocking { candidate.candidate.handler.execute(candidate.candidate.match) }
        val intent = started()
        assertEquals("jo@park.example", intent.data?.schemeSpecificPart)
        assertEquals("The invoice", intent.getStringExtra(Intent.EXTRA_SUBJECT))
    }

    @Test
    fun aFirstNameIsEnoughWhenOnlyOnePersonHasIt() {
        assertEquals(
            ContactMatch.Found.One("Samira Khan", "+15550300", "hi"),
            ContactMatch.find("samira hi", contacts),
        )
    }

    @Test
    fun contactsNeedPermissionFirst() {
        val denied =
            IntentEngine(
                CapabilityCommands.create(context, lexicon, { now }, contacts),
                object : PlatformGate {
                    override val sdkInt = 35

                    override fun isGranted(permission: String) = false
                },
                Utterance.Fillers.of(lexicon),
            )
        assertTrue(denied.resolve("call Sam Lee") is Resolution.NeedsPermission)
        assertTrue(denied.resolve("call 555 0100") is Resolution.Matched)
        assertTrue(denied.resolve("email Sam Lee") is Resolution.NeedsPermission)
        assertTrue(denied.resolve("email sam@example.com") is Resolution.Matched)
    }

    @Test
    fun thePreferredAppWinsOverTheDefaultButNotOverANamedOne() {
        app("app.organicmaps", "Organic Maps", filter(Intent.ACTION_VIEW, scheme = "geo"))
        app("net.osmand", "OsmAnd", filter(Intent.ACTION_VIEW, scheme = "geo"))
        val preferring =
            IntentEngine(
                CapabilityCommands.create(
                    context,
                    lexicon,
                    { now },
                    contacts,
                    preferred = { if (it == Capability.MAP) "net.osmand" else null },
                ),
                gate,
                Utterance.Fillers.of(lexicon),
            )
        fun open(text: String): String? {
            val candidate = (preferring.resolve(text) as Resolution.Matched).candidate
            runBlocking { candidate.handler.execute(candidate.match) }
            return started().`package`
        }
        assertEquals("net.osmand", open("directions to the station"))
        assertEquals("app.organicmaps", open("directions to the station in organic maps"))
    }

    @Test
    fun emailsAContactWithTheSubjectAndTextReady() {
        app("org.example.mail", "Mail", filter(Intent.ACTION_SENDTO, scheme = "mailto"))
        listOf(
                "email sam about the meeting tomorrow" to EmailCommand.CONTACT_ID,
                "draft an email to Alex Roy about the report" to EmailCommand.CONTACT_ID,
                "write an email to sam@example.com saying hi" to EmailCommand.ADDRESS_ID,
                "send an email about lunch to sam" to EmailCommand.CONTACT_ID,
            )
            .forEach { (text, id) -> assertEquals(text, id, intentOf(text)) }
        val outcome = run("Email Sam about the meeting tomorrow") as IntentOutcome.Reply
        val intent = started()
        assertEquals(Intent.ACTION_SENDTO, intent.action)
        assertEquals("org.example.mail", intent.`package`)
        assertEquals("mailto", intent.data?.scheme)
        assertEquals("Sam.Lee@example.com", intent.data?.schemeSpecificPart)
        assertEquals(
            listOf("Sam.Lee@example.com"),
            intent.getStringArrayExtra(Intent.EXTRA_EMAIL)?.toList(),
        )
        assertEquals("The meeting tomorrow", intent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals(
            "Hi Sam,\n\nI'm writing about the meeting tomorrow.",
            intent.getStringExtra(Intent.EXTRA_TEXT),
        )
        assertEquals(
            "Opening Mail with an email to Sam Lee (Sam.Lee@example.com, from your contacts) ready to send.",
            outcome.text,
        )
    }

    @Test
    fun understandsEmailingToSomeoneAndAboutSomething() {
        app("org.example.mail", "Mail", filter(Intent.ACTION_SENDTO, scheme = "mailto"))
        val to = engine.resolve("email to Sam Lee about lunch") as Resolution.Matched
        assertEquals(mapOf("to" to "Sam Lee", "about" to "lunch"), to.candidate.match.entities)
        val reversed = engine.resolve("email about lunch to sam") as Resolution.Matched
        assertEquals(mapOf("to" to "sam", "about" to "lunch"), reversed.candidate.match.entities)
        val asked = engine.resolve("send an email about the report") as Resolution.MissingParameter
        assertEquals(EmailCommand.CONTACT_ID, asked.candidate.match.intentId)
        assertEquals("Who should I email?", asked.parameter.question)
        assertEquals(mapOf("about" to "the report"), asked.candidate.match.entities)
        assertTrue(engine.resolve("email from sam") !is Resolution.Matched)
    }

    @Test
    fun aCommaAfterTheNameOrAddressIsNotPartOfIt() {
        app("org.example.mail", "Mail", filter(Intent.ACTION_SENDTO, scheme = "mailto"))
        app("com.android.messaging", "Messaging", filter(Intent.ACTION_SENDTO, scheme = "smsto"))
        run("Email Sam, about lunch")
        assertEquals("Sam.Lee@example.com", started().data?.schemeSpecificPart)
        run("Email pat@example.org, saying hi")
        assertEquals("pat@example.org", started().data?.schemeSpecificPart)
        run("Draft a text to Mom, saying hi")
        assertEquals("+15550200", started().data?.schemeSpecificPart)
    }

    @Test
    fun aTypedAddressIsUsedAsItIs() {
        app("org.example.mail", "Mail", filter(Intent.ACTION_SENDTO, scheme = "mailto"))
        val outcome =
            run("Write an email to Pat@Example.org saying I'll be late tonight")
                as IntentOutcome.Reply
        val intent = started()
        assertEquals("Pat@Example.org", intent.data?.schemeSpecificPart)
        assertEquals("I'll be late tonight", intent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals("Hi,\n\nI'll be late tonight.", intent.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("Opening Mail with an email to Pat@Example.org ready to send.", outcome.text)
    }

    @Test
    fun saysWhenNoEmailAddressIsKnown() {
        app("org.example.mail", "Mail", filter(Intent.ACTION_SENDTO, scheme = "mailto"))
        assertEquals(
            "I couldn't find an email address for “Mom” in your contacts.",
            (run("email Mom") as IntentOutcome.Failed).text,
        )
        assertTrue(run("email alex about dinner") is IntentOutcome.Failed)
        assertNull(shadowOf(context).nextStartedActivity)
    }

    @Test
    fun anEmailWithNoMailAppSaysSo() {
        assertTrue(run("email sam@example.com about lunch") is IntentOutcome.Failed)
    }

    @Test
    fun aLoadedWriterWordsTheEmailButTheSubjectStaysTheUsers() {
        app("org.example.mail", "Mail", filter(Intent.ACTION_SENDTO, scheme = "mailto"))
        val asked = mutableListOf<String>()
        val writer =
            object : Writer {
                override val ready = true

                override suspend fun write(
                    task: Writer.Task,
                    input: String,
                    language: String,
                    maxWords: Int,
                ): String {
                    asked += "$task|$input|$language"
                    return " Hi Sam, shall we meet tomorrow at ten? "
                }
            }
        val writing =
            IntentEngine(
                CapabilityCommands.create(context, lexicon, { now }, contacts, emails, writer),
                gate,
                Utterance.Fillers.of(lexicon),
            )
        val candidate =
            (writing.resolve("email sam about the meeting tomorrow") as Resolution.Matched)
                .candidate
        runBlocking { candidate.handler.execute(candidate.match) }
        val intent = started()
        assertEquals(
            "Hi Sam, shall we meet tomorrow at ten?",
            intent.getStringExtra(Intent.EXTRA_TEXT),
        )
        assertEquals("The meeting tomorrow", intent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals(listOf("DRAFT_EMAIL|Sam Lee\nthe meeting tomorrow|en"), asked)
    }

    @Test
    fun draftsATextAndAsksForTheWordsWhenMissing() {
        app("com.android.messaging", "Messaging", filter(Intent.ACTION_SENDTO, scheme = "smsto"))
        assertEquals(DraftMessageCommand.ID, intentOf("draft a text to mom saying I'm late"))
        assertEquals(TextCommand.ID, intentOf("write a text to 555 0100 saying hi"))
        val outcome = run("Draft a text to Mom saying I'm late") as IntentOutcome.Reply
        val text = started()
        assertEquals("+15550200", text.data?.schemeSpecificPart)
        assertEquals("I'm late", text.getStringExtra("sms_body"))
        assertEquals(
            "Opening Messaging with a text to Mom (+15550200, from your contacts) ready to send.",
            outcome.text,
        )
        val asked = engine.resolve("compose a message to Sam Lee") as Resolution.MissingParameter
        assertEquals("What should the message say?", asked.parameter.question)
        assertTrue("“hi” or “call me” is the message, not a request", asked.parameter.verbatim)
        val answered =
            engine.resolve(
                DraftMessageCommand.ID,
                asked.candidate.match.entities + (asked.parameter.name to "On my way"),
            ) as Resolution.Matched
        runBlocking { answered.candidate.handler.execute(answered.candidate.match) }
        val draft = started()
        assertEquals("+15550102", draft.data?.schemeSpecificPart)
        assertEquals("On my way", draft.getStringExtra("sms_body"))
    }

    @Test
    fun aMessageKeepsTheWordsAndPunctuationTheUserTyped() {
        app("com.android.messaging", "Messaging", filter(Intent.ACTION_SENDTO, scheme = "smsto"))
        app("org.example.mail", "Mail", filter(Intent.ACTION_SENDTO, scheme = "mailto"))
        run("Draft a text to Mom saying: Could you call me back?!")
        assertEquals("Could you call me back?!", started().getStringExtra("sms_body"))
        run("Email sam@example.com saying Would you like to come on Friday?")
        assertEquals(
            "Hi,\n\nWould you like to come on Friday?",
            started().getStringExtra(Intent.EXTRA_TEXT),
        )
    }

    @Test
    fun aNearMissSuggestsWritingAnEmailOrDraftingAText() {
        assertEquals(Resolution.NoMatch, engine.resolve("emal sam lee"))
        val suggested = engine.suggest("emal sam lee").map { it.match.intentId }
        assertEquals(EmailCommand.CONTACT_ID, suggested.first())
        assertTrue(EmailCommand.ADDRESS_ID !in suggested)
        val draft =
            CapabilityCommands.create(context, lexicon, { now }, contacts, emails).first {
                it.descriptor.id == DraftMessageCommand.ID
            }
        assertEquals(
            1f,
            draft.closeness(Utterance("draft a txt to mom", Utterance.Fillers.of(lexicon))),
        )
    }

    @Test
    fun aNumberGivenAsTheRecipientOfADraftIsTexted() {
        app("com.android.messaging", "Messaging", filter(Intent.ACTION_SENDTO, scheme = "smsto"))
        val asked = engine.resolve("draft a text") as Resolution.MissingParameter
        val answered =
            engine.resolve(
                DraftMessageCommand.ID,
                asked.candidate.match.entities + mapOf("to" to "555 0100", "body" to "On my way"),
            ) as Resolution.Matched
        val outcome = runBlocking { answered.candidate.handler.execute(answered.candidate.match) }
        assertTrue(outcome is IntentOutcome.Reply)
        val text = started()
        assertEquals("5550100", text.data?.schemeSpecificPart)
        assertEquals("On my way", text.getStringExtra("sms_body"))
    }

    @Test
    fun aPickedReplyOpensMessagingWithIt() {
        app("com.android.messaging", "Messaging", filter(Intent.ACTION_SENDTO, scheme = "smsto"))
        fun pick(to: String, body: String): Intent {
            val option = ContactCommand.textOption(to, body)
            val picked = engine.resolve(option.intentId, option.entities) as Resolution.Matched
            runBlocking { picked.candidate.handler.execute(picked.candidate.match) }
            return started()
        }
        val named = pick("Sam Lee", "Sounds good!")
        assertEquals("+15550102", named.data?.schemeSpecificPart)
        assertEquals("Sounds good!", named.getStringExtra("sms_body"))
        val numbered = pick("+1 555 0199", "Got it.")
        assertEquals("+15550199", numbered.data?.schemeSpecificPart)
        assertEquals("Got it.", numbered.getStringExtra("sms_body"))
    }

    @Test
    fun startingSomethingThatIsACommandIsNotOpeningAnApp() {
        assertEquals(EmailCommand.CONTACT_ID, intentOf("start an email about lunch to sam"))
        assertEquals("device.torch.on", intentOf("start the torch"))
        assertEquals("app.open", intentOf("start camera"))
    }

    @Test
    fun toSayAfterTheTopicIsTheTextNotTheRecipient() {
        val asked = engine.resolve("email about lunch to say hi") as Resolution.MissingParameter
        assertEquals(mapOf("about" to "lunch", "body" to "hi"), asked.candidate.match.entities)
        val drafted =
            engine.resolve("write an email about lunch to say hi") as Resolution.MissingParameter
        assertEquals(mapOf("about" to "lunch", "body" to "hi"), drafted.candidate.match.entities)
        val named = engine.resolve("email about lunch to sam") as Resolution.Matched
        assertEquals("sam", named.candidate.match.entities["to"])
    }

    @Test
    fun reStartsTheTopicAndMailAloneAsksWhoToEmail() {
        val about = engine.resolve("email re lunch") as Resolution.MissingParameter
        assertEquals(EmailCommand.CONTACT_ID, about.candidate.match.intentId)
        assertEquals(mapOf("about" to "lunch"), about.candidate.match.entities)
        val named = engine.resolve("email re lunch to sam") as Resolution.Matched
        assertEquals(mapOf("about" to "lunch", "to" to "sam"), named.candidate.match.entities)
        val bare = engine.resolve("mail") as Resolution.MissingParameter
        assertEquals(EmailCommand.CONTACT_ID, bare.candidate.match.intentId)
    }

    @Test
    fun emailingANumberSaysHowToTextItInstead() {
        app("org.example.mail", "Mail", filter(Intent.ACTION_SENDTO, scheme = "mailto"))
        listOf("email 555 0100", "draft an email to 555 0100", "email +1 555 0100 about lunch")
            .forEach { text ->
                assertEquals(text, EmailCommand.ADDRESS_ID, intentOf(text))
                val outcome = run(text) as IntentOutcome.Failed
                assertTrue(text, outcome.text.contains("is a phone number, not an email address"))
            }
        assertEquals(
            context.getString(R.string.email_number, "555 0100"),
            (run("email 555 0100") as IntentOutcome.Failed).text,
        )
        assertNull(shadowOf(context).nextStartedActivity)
    }

    @Test
    fun aBlankRecipientIsNotTakenForANumber() {
        val asked = (engine.resolve("email") as Resolution.MissingParameter).candidate
        val blank = asked.match.copy(entities = mapOf("to" to " "))
        val outcome = runBlocking { asked.handler.execute(blank) }
        assertTrue(outcome is IntentOutcome.Failed)
        assertFalse(
            (outcome as IntentOutcome.Failed)
                .text
                .contains("is a phone number, not an email address"),
        )
    }

    @Test
    fun aVoiceMemoIsOneThingToRecord() {
        listOf("record a voice memo", "record a voice note", "record a voice recording").forEach {
            val match = (engine.resolve(it) as Resolution.Matched).candidate.match
            assertEquals(it, "command.audio", match.intentId)
            assertEquals(it, emptyMap<String, String>(), match.entities)
        }
    }

    @Test
    fun callingSomeoneAsksWhoAndPhoneQuestionsAreNotCalls() {
        listOf("call someone", "dial a number", "call anyone", "dial anybody").forEach {
            val asked = engine.resolve(it) as Resolution.MissingParameter
            assertEquals(it, CallCommand.ID, asked.candidate.match.intentId)
        }
        assertEquals("device.battery", intentOf("phone battery left"))
        assertEquals("device.info", intentOf("phone info"))
        assertEquals(ContactCommand.CALL_ID, intentOf("call sam"))
        assertEquals(ContactCommand.CALL_ID, intentOf("phone mom"))
    }

    @Test
    fun addingAnAlarmIsAnAlarmAndScheduleTomorrowShowsTheDay() {
        assertEquals(AlarmCommand.ID, intentOf("add an alarm for 7am"))
        assertEquals(AlarmCommand.ID, intentOf("add alarm at 6:30"))
        val asked = engine.resolve("add an alarm") as Resolution.MissingParameter
        assertEquals(AlarmCommand.ID, asked.candidate.match.intentId)
        assertEquals("calendar.day", intentOf("schedule tomorrow"))
        assertEquals(EventCommand.ID, intentOf("schedule dinner tomorrow at 8pm"))
    }

    @Test
    fun addingATimerSetsATimer() {
        val timer = (engine.resolve("add a timer for 5 minutes") as Resolution.Matched).candidate
        assertEquals(TimerCommand.ID, timer.match.intentId)
        assertEquals(mapOf("subject" to "5 minutes"), timer.match.entities)
        assertEquals(TimerCommand.ID, intentOf("add a 10 minute timer"))
        val asked = engine.resolve("add a timer") as Resolution.MissingParameter
        assertEquals(TimerCommand.ID, asked.candidate.match.intentId)
    }

    @Test
    fun understandsQuestionsAboutTheUserAndWhatTheySaved() {
        listOf(
                "who am i" to "me.name",
                "what's my name" to "me.name",
                "what's my number" to "me.number",
                "what is my phone number" to "me.number",
                "what's my email address" to "me.email",
                "who is my mom" to "me.relation",
                "remember that Sam Lee is my brother" to "me.relation.save",
                "remember my office is 12 Main St" to "me.relation.save",
                "remember mom is Jane Doe" to "me.relation.save",
                "my office is at 12 Main St" to "me.relation.save",
                "my name is Alex" to "me.relation.save",
                "call my mom" to ContactCommand.CALL_ID,
                "directions to my office" to MapCommand.ID,
                "what's my battery" to "device.battery",
                "my battery is low" to "device.battery",
                "call me Mary" to "me.relation.save",
                "is my phone charged" to "device.battery",
                "phone full" to "device.battery",
                "phone charged enough" to "device.battery",
                "show battery" to "device.battery",
                "start battery" to "device.battery",
                "show wifi" to "settings.open",
                "call me back later" to null,
            )
            .forEach { (text, id) -> assertEquals(text, id, intentOf(text)) }
        assertTrue(intentOf("my what is in new messages") != "me.relation.save")
    }

    @Test
    fun savesWhatTheUserSaysAndAnswersFromIt() {
        val unknown = run("who am i") as IntentOutcome.Reply
        assertEquals(context.getString(R.string.me_name_unknown), unknown.text)
        val saved = run("remember that Sam Lee is my brother") as IntentOutcome.Reply
        assertEquals(
            context.getString(R.string.me_saved_relation, "brother", "Sam Lee"),
            saved.text,
        )
        assertEquals("Sam Lee", me.current.value.relation("brother")?.value)
        run("call me Al")
        assertEquals("Al", me.current.value.card.name)
        run("My name is Alex Doe.")
        run("my number is +1 555 0199")
        assertEquals(MyCard("Alex Doe", "+1 555 0199", ""), me.current.value.card)
        assertEquals(
            context.getString(R.string.me_name, "Alex Doe"),
            (run("who am i") as IntentOutcome.Reply).text,
        )
        assertEquals(
            context.getString(R.string.me_number, "+1 555 0199"),
            (run("what's my number") as IntentOutcome.Reply).text,
        )
        assertEquals(
            context.getString(R.string.me_relation, "brother", "Sam Lee"),
            (run("who is my brother") as IntentOutcome.Reply).text,
        )
        assertEquals(
            context.getString(R.string.me_relation_unknown, "sister"),
            (run("who's my sister") as IntentOutcome.Reply).text,
        )
    }

    @Test
    fun aCardFieldOnlyTakesAValueOfItsKind() {
        assertTrue(run("my phone is lost") is IntentOutcome.Failed)
        assertTrue(run("my email is broken") is IntentOutcome.Failed)
        assertTrue(me.current.value.card.isEmpty)
    }

    @Test
    fun callsAndTextsTheSavedRelationBeforeSearchingContacts() {
        app("com.android.dialer", "Phone", filter(Intent.ACTION_DIAL, scheme = "tel"))
        app("com.android.messaging", "Messaging", filter(Intent.ACTION_SENDTO, scheme = "smsto"))
        run("call mom")
        assertEquals("+15550200", started().data?.schemeSpecificPart)
        run("remember that Sam Lee is my mom")
        run("call mom")
        assertEquals("+15550102", started().data?.schemeSpecificPart)
        run("text my mom saying on my way")
        val text = started()
        assertEquals("+15550102", text.data?.schemeSpecificPart)
        assertEquals("on my way", text.getStringExtra("sms_body"))
        run("remember that 555 0100 is my dentist")
        val call = run("call my dentist") as IntentOutcome.Reply
        assertEquals("5550100", started().data?.schemeSpecificPart)
        assertEquals(
            context.getString(R.string.command_call_saved_done, "dentist", "5550100", "Phone"),
            call.text,
        )
    }

    @Test
    fun directionsToASavedPlaceUseItsAddress() {
        app("app.organicmaps", "Organic Maps", filter(Intent.ACTION_VIEW, scheme = "geo"))
        run("my office is 12 Main St")
        val outcome = run("directions to my office") as IntentOutcome.Reply
        assertEquals("geo:0,0?q=12%20Main%20St", started().dataString)
        assertEquals(
            context.getString(
                R.string.command_map_saved_done,
                "12 Main St",
                "office",
                "Organic Maps",
            ),
            outcome.text,
        )
        run("directions to the office party")
        assertEquals("geo:0,0?q=the%20office%20party", started().dataString)
    }

    @Test
    fun sharedTextIsOfferedAsAnEventOnlyWhenItHoldsATime() {
        fun offered(text: String) = engine.offers(text).map { it.match.intentId }
        val event = engine.offers("Dinner with Sam\ntomorrow at 8.").first()
        assertEquals(EventCommand.ID, event.match.intentId)
        assertEquals(
            "Dinner with Sam tomorrow at 8",
            event.match.entities[CapabilityCommand.SUBJECT],
        )
        assertEquals(
            listOf(EventCommand.ID, DraftMessageCommand.ID),
            offered("Lunch tomorrow at 1pm"),
        )
        assertEquals(listOf(DraftMessageCommand.ID), offered("The keys are under the mat"))
        val draft = engine.offers("I'm running late").single()
        assertEquals(
            DraftMessageCommand.ID,
            (engine.resolve(draft.match.intentId, draft.match.entities)
                    as Resolution.MissingParameter)
                .candidate
                .match
                .intentId,
        )
    }
}
