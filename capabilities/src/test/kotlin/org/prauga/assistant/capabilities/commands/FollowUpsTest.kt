// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.commands

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.provider.AlarmClock
import androidx.test.core.app.ApplicationProvider
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.intent.FollowUps
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.PlatformGate
import org.prauga.assistant.intent.Resolution
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.platform.android.DeviceHandlers
import org.prauga.assistant.understanding.Lexicon
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FollowUpsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val lexicon = Lexicon.english()
    private val now = ZonedDateTime.of(2026, 11, 24, 10, 15, 0, 0, ZoneOffset.UTC)
    private val gate =
        object : PlatformGate {
            override val sdkInt = 35

            override fun isGranted(permission: String) = true
        }
    private val people =
        listOf(
            ContactPhone(1, "Sam Lee", "+15550101", primary = true, mobile = true),
            ContactPhone(2, "Mom", "+15550200", primary = true, mobile = true),
            ContactPhone(3, "Dad", "+15550300", primary = true, mobile = true),
        )
    private val contacts = ContactDirectory { word ->
        people.filter { person ->
            person.name.split(' ').any { it.startsWith(word, ignoreCase = true) }
        }
    }
    private val engine =
        IntentEngine(
            DeviceHandlers.create(context, lexicon, calendar = { _, _ -> emptyList() }) +
                CapabilityCommands.create(context, lexicon, { now }, contacts),
            gate,
            Utterance.Fillers.of(lexicon),
            followUps = FollowUps.of(lexicon),
        )

    private fun app(packageName: String, action: String, scheme: String? = null) {
        val info = ApplicationInfo().apply { this.packageName = packageName }
        val activity =
            ActivityInfo().apply {
                this.packageName = packageName
                name = "$packageName.Main"
                applicationInfo = info
                exported = true
            }
        val packages = shadowOf(context.packageManager)
        packages.installPackage(
            PackageInfo().apply {
                this.packageName = packageName
                applicationInfo = info
            },
        )
        packages.addOrUpdateActivity(activity)
        val filter =
            IntentFilter(action).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                scheme?.let(::addDataScheme)
            }
        packages.addIntentFilterForActivity(ComponentName(packageName, activity.name), filter)
    }

    private fun ran(text: String): IntentMatch =
        (engine.resolve(text) as Resolution.Matched).candidate.match

    private fun follow(text: String, last: IntentMatch): IntentMatch =
        (engine.follow(text, last) as Resolution.Matched).candidate.match

    private fun execute(match: IntentMatch): IntentOutcome {
        val candidate = (engine.resolve(match.intentId, match.entities) as Resolution.Matched)
        return runBlocking { candidate.candidate.handler.execute(candidate.candidate.match) }
    }

    @Test
    fun aBareNumberChangesTheTimerKeepingItsUnit() {
        app("org.example.clock", AlarmClock.ACTION_SET_TIMER)
        val changed = follow("make it 15", ran("set a timer for 10 minutes"))
        assertEquals(TimerCommand.ID, changed.intentId)
        assertEquals("15 minutes", changed.entities["subject"])
        execute(changed)
        val intent = shadowOf(context).nextStartedActivity
        assertEquals(900, intent.getIntExtra(AlarmClock.EXTRA_LENGTH, 0))
    }

    @Test
    fun anotherDayReadsTheCalendarForThatDay() {
        val changed = follow("and Friday?", ran("what's on my calendar tomorrow"))
        assertEquals("calendar.day", changed.intentId)
        assertEquals("Friday", changed.entities["subject"])
        assertTrue(execute(changed) is IntentOutcome.Reply)
    }

    @Test
    fun whatToSayFillsTheMessageForTheSamePerson() {
        app("org.example.messages", Intent.ACTION_SENDTO, "smsto")
        val changed = follow("say I'm running late", ran("text Sam"))
        assertEquals(ContactCommand.TEXT_ID, changed.intentId)
        assertEquals(mapOf("subject" to "Sam", "body" to "I'm running late"), changed.entities)
        execute(changed)
        val intent = shadowOf(context).nextStartedActivity
        assertEquals("+15550101", intent.data?.schemeSpecificPart)
        assertEquals("I'm running late", intent.getStringExtra("sms_body"))
    }

    @Test
    fun anotherNameCallsThatPersonInstead() {
        app("org.example.dialer", Intent.ACTION_DIAL, "tel")
        val changed = follow("no, dad", ran("call mom"))
        assertEquals(ContactCommand.CALL_ID, changed.intentId)
        assertEquals("dad", changed.entities["subject"])
        execute(changed)
        assertEquals("+15550300", shadowOf(context).nextStartedActivity.data?.schemeSpecificPart)
    }

    @Test
    fun aBareNumberConvertsTheNewAmountOfTheSameUnit() {
        val changed = follow("and 10?", ran("convert 5 km to miles"))
        assertEquals(mapOf("source" to "10 km", "target" to "miles"), changed.entities)
        val reply = execute(changed) as IntentOutcome.Reply
        assertTrue(reply.text, reply.text.contains("6.21"))
    }

    @Test
    fun aMissStaysAMissWithOrWithoutALastAction() {
        assertEquals(Resolution.NoMatch, engine.resolve("what's the weather"))
        assertEquals(
            Resolution.NoMatch,
            engine.follow("what's the weather", ran("set a timer for 10 minutes")),
        )
    }

    @Test
    fun aValueNoDetailReadsAsksForTheDetailAgain() {
        val asked = engine.follow("make it pizza", ran("set a timer for 10 minutes"))
        assertTrue(asked.toString(), asked is Resolution.MissingParameter)
        assertEquals("subject", (asked as Resolution.MissingParameter).parameter.name)
    }

    @Test
    fun aRequestOfItsOwnWinsOverAFollowUp() {
        val own = engine.follow("and set an alarm for 7 am", ran("set a timer for 10 minutes"))
        assertEquals(
            AlarmCommand.ID,
            (own as Resolution.Matched).candidate.match.intentId,
        )
    }

    @Test
    fun andAloneIsNoFollowUp() {
        val resolution = engine.follow("and", ran("set a timer for 10 minutes"))
        assertNotEquals(
            TimerCommand.ID,
            (resolution as? Resolution.Matched)?.candidate?.match?.intentId,
        )
    }
}
