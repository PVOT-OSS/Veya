// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceCheckTest {
    private val check = SourceCheck.of { LEXICON }

    private fun ok(text: String, source: String) = assertNull(check.unsupported(text, source))

    private fun rejects(word: String, text: String, source: String) =
        assertEquals(word, check.unsupported(text, source))

    @Test
    fun rewordingIsFine() {
        // Seen on a Pixel 9 with Qwen3-0.6B: "moved to" became "was".
        val source = "The team meeting moved to Friday at 3 pm in room B12. Bring your slides."
        ok("The team meeting was on Friday at 3 pm. Bring your slides.", source)
        ok("Meeting: Friday, 3pm, room B12; bring slides.", source)
    }

    @Test
    fun anInventedTimeIsRejected() {
        val source = "The team meeting moved to Friday at 3 pm in room B12."
        rejects("4", "The team meeting is on Friday at 4 pm.", source)
        rejects("3:30", "The team meeting is on Friday at 3:30 pm.", source)
    }

    @Test
    fun anInventedNameIsRejected() {
        val source = "The team meeting moved to Friday. Bring your slides."
        rejects("Sarah", "Sarah moved the team meeting to Friday.", source)
        rejects("Sarah", "The meeting with Sarah moved to Friday.", source)
        rejects("Zoom", "The team meeting moved to Friday on Zoom.", source)
    }

    @Test
    fun daysAndMonthsMustBeTheSourcesOwn() {
        val source = "The library will close early on Friday and open again on 25 December."
        ok("The library closes early on Fri and reopens December 25.", source)
        rejects("Thursday", "The library closes early on Thursday.", source)
        rejects("26", "The library reopens on December 26.", source)
        rejects("January", "The library reopens on 25 January.", source)
        rejects("tomorrow", "The library closes early tomorrow.", source)
        ok("Dinner tomorrow at 7?", "are we still on for dinner tomorrow at 7")
    }

    @Test
    fun aDayNameCountsInLowerCaseToo() {
        val source = "can we meet on friday? I sat in on the review"
        ok("Sure, see you friday.", source)
        rejects("thursday", "Sure, see you thursday.", source)
        // Short forms in lower case are words more often than days.
        ok("I sat through it.", source)
    }

    @Test
    fun numberWordsAreReadAsWholeNumbers() {
        val source = "Twenty-five people signed up, and the hall seats 200."
        ok("25 people signed up; the hall seats two hundred.", source)
        ok("Twenty five signed up.", "25 people signed up.")
        rejects("twenty six", "Only twenty six people signed up.", source)
        rejects("three hundred", "The hall seats three hundred.", source)
    }

    @Test
    fun numbersMayBeWrittenAsWordsOrDigits() {
        val source = "It opens again on Monday at nine. Two of the 12 rooms stay shut."
        ok("It reopens Monday at 9:00. 2 of the twelve rooms stay closed.", source)
        rejects("10", "It reopens Monday at 10.", source)
        rejects("Three", "Three rooms stay closed.", source)
        // "one" and "a" are words more often than counts.
        ok("It reopens Monday; one room stays shut.", source)
    }

    @Test
    fun amountsKeepTheirValueWhateverTheFormat() {
        val source = "The invoice for \$1,250.00 is due on 3/15. Late fees are 2.5%."
        ok("You owe 1250 dollars by 3/15, with a 2.50% late fee.", source)
        rejects("1,500", "You owe \$1,500 by 3/15.", source)
        rejects("3/16", "You owe \$1,250 by 3/16.", source)
    }

    @Test
    fun phoneNumbersMustMatchDigitForDigit() {
        val source = "Call the front desk on +1 (555) 010-0100 before noon."
        ok("Call the front desk at 555-010-0100 before noon.", source)
        ok("Call +1 555 010 0100 before noon.", source)
        rejects("555-010-0199", "Call the front desk at 555-010-0199.", source)
    }

    @Test
    fun emailsAndLinksMustBeCopiedExactly() {
        val source =
            "Send the slides to sam.lee@example.com. The menu is at https://example.com/menu"
        ok("Email the slides to sam.lee@example.com; menu: example.com/menu.", source)
        ok("The menu: www.example.com/menu", source)
        rejects("sam@example.com", "Email the slides to sam@example.com.", source)
        rejects("example.org/menu", "The menu is at example.org/menu.", source)
        rejects("https://example.com/order", "Order at https://example.com/order.", source)
    }

    @Test
    fun draftsMayGreetAndSignOff() {
        val source = "Sam\nlunch tomorrow at noon"
        ok(
            "Hi Sam,\n\nAre we still on for lunch tomorrow at noon? Let me know.\n\nBest regards,",
            source,
        )
        ok("Dear Sam, I’m looking forward to lunch tomorrow. Thanks!", source)
        rejects("Alex", "Hi Sam, Alex is joining us for lunch tomorrow.", source)
        rejects("1", "Hi Sam, lunch tomorrow at 1?", source)
    }

    @Test
    fun repliesMayOnlyRepeatTheMessagesFacts() {
        val source = "Dinner at 7 at Luigi's?"
        ok("Sounds good, see you at 7!", source)
        ok("Sure! See you at Luigi’s.", source)
        rejects("8", "Sure, see you at 8!", source)
        rejects("Mario's", "Can we go to Mario's instead?", source)
    }

    @Test
    fun theModelCheckSampleSummaryPasses() {
        val source =
            "The library will close early on Friday for the staff meeting and open again on " +
                "Monday at nine. Books due over the weekend can be returned on Monday without a " +
                "fine, and the book drop by the main door stays open the whole time."
        ok(
            "The library closes early on Friday for a staff meeting and reopens Monday at 9 am. " +
                "Books due over the weekend can be returned Monday without a fine.",
            source,
        )
        rejects(
            "Saturday",
            "The library closes on Friday and Saturday for a staff meeting.",
            source,
        )
    }

    private companion object {
        val LEXICON = Lexicon.english()
    }
}
