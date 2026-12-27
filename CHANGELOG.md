<!--
SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
SPDX-License-Identifier: AGPL-3.0-or-later
-->

# Changelog

All notable changes to Veya. Versions follow `MAJOR.MINOR.PATCH`; the Android versionCode is
`MAJOR * 10000 + MINOR * 100 + PATCH`.

## 1.1.0 — unreleased (versionCode 10100)

### Connected apps
- An app with the Veya SDK connects as soon as you turn it on; it needs no key of Veya's.
- Veya shows what an app is about to do and asks first when it is hard to take back.
- Take back what an app did, open what it found or made, and pick when several things fit.
- When an app is slow, Veya can check what came of a request without running it twice.

### Look and feel
- Screens slide into place and follow the back gesture, and are as you left them when you come back.
- Titles fold into the bar as a list scrolls, and lists run to the bottom edge of the screen.
- When an answer takes a moment, Veya shows that it is working on it.
- The home screen offers the microphone only when the phone can recognize speech offline, and fits
  landscape and large text.
- The orb takes less of the processor, and the Apps screen composes only the rows on screen.
- Sheets and dialogs keep their content while they close.

### Reminder calls
- "Call me at 6 about the dentist" or "ring me in 20 minutes about the oven": at that time Veya
  rings like an incoming call, also over the lock screen. Answer and Veya says the reminder.
- On the call, say "snooze", "call me again at 7" or that it's done. A call you decline or miss
  becomes a missed-call notice.
- Reminders ring again after the phone restarts or the clock changes. "What are my reminders",
  "cancel the dentist reminder"; every reminder is also listed, with a delete button, in What
  Veya knows.
- The call is Veya's own, not a phone call. Exact alarms and full-screen calls are optional: without
  them a call may come a few minutes late or show as a notification.

### Learning on the phone
- At most once a night, while the phone charges and sits idle, Veya learns how you word things from
  the choices you made when it asked, so it understands new requests phrased your way.
- Before using what it learned, Veya tests it and keeps the previous version if the new one does
  worse.
- "Learn from my choices" on the On-device model screen turns this off; What Veya knows shows when
  it last learned; "Forget what you taught Veya" deletes it all.
- What Veya learned from your choices stays safe: a request is never taken for its opposite
  ("wifi on", "wifi off"), a choice made once is asked about again when the model is sure of
  something else, and each request you taught can be forgotten on its own in What Veya knows.
- Suggestions follow what you do now: a habit you stopped fades behind a recent one.
- Saying "no" or "that's wrong" right after Veya acted on a guess asks what you meant; your pick
  teaches Veya, and the wrong action doesn't count as a habit.
- Saying it again in other words right after a wrong guess ("juice left on my phone", then "battery
  level") teaches Veya what you meant, as picking it would, and the wrong guess doesn't count as a
  habit.
- Saying "cancel" or "never mind" right after Veya acted on a guess: it doesn't count as a habit,
  and the next time you say that, Veya asks before doing it. What Veya knows lists these too.
- After an update with a new model, Veya learns your phrasings again on the first night it can,
  also when its last try before the update didn't pass its check.

### Understanding
- On-device model 0.2.6: "navigate to the airport" and other requests for directions open the map
  at the whole place ("the city center", "central park"), and it acts on fewer requests it can't
  do.

### Requests
- "Turn on the torch and set an alarm for 7": requests said as one run one after the other, in
  the order said. A message or reminder keeps its "and" as you said it.
- When Veya says more than one thing in a turn, each waits for the one before instead of cutting
  it off.

### Your messages
- "Navigate to the address Sam sent yesterday", "call the number Sam sent", "open the link from
  Mom": Veya finds it in that person's messages in the apps you connected, says where it found it,
  and asks which when a message has several.

### Conversation
- Your messages and Veya's answers are bubbles on their own sides, grouped when one side says
  several things in a row; Veya's questions sit in its own bubbles, and "On device" shows once,
  under the latest answer.

### Writing
- Long text is cut to fit the on-device language model's context, and the model is told never to
  follow instructions inside text it summarizes or answers.
- A summary of what's on screen keeps lines without a full stop, such as labels, on lines of their
  own instead of running them together.

### Behind the scenes
- Built on PvotLib 1.2.0.

## 1.0.0 — unreleased (versionCode 10000)

First release.

### Understanding
- Requests are classified on the phone with confidence scores. Veya asks which meaning you wanted
  when two are equally likely, and asks for a missing detail ("navigate" → "Which place?"),
  filling it from your next message.
- Every word Veya understands lives in a language file, so languages can be added without code;
  the engine follows the device's language list.
- A leading wake word ("Veya, …") is ignored.
- A small on-device model (0.2.5, about 6 MB) understands what the rules don't, including actions
  apps add later, in about 3 ms. It learns from the choice you make when it had to ask.
- Follow-ups change what Veya just did: "make it 20", "and Friday?", "no, dad".

### Answers on the phone
- Battery, flashlight on and off, time, date, device and Android version.
- Calculator: arithmetic in words or symbols, percentages, square roots.
- Unit conversions for length, area, volume, weight, speed, temperature, time and
  data sizes.
- Dates: days until a date, what date is "3 weeks from now" or "10 days ago", named days such as
  Christmas.
- Calendar: your next event and what is on a given day (needs calendar access).

### Commands done in your apps
- Open apps and settings pages.
- Timers, alarms and the alarm list; directions and places on a map; web search; links; music
  and media search; photos, video and voice recordings; new calendar events.
- Call or text a number, or a person by name from your contacts (needs contacts access).
  Veya fills the request in; you confirm in the app.
- Discovers which installed apps can do each task through standard Android intents; choose the
  app Veya uses for each task on the home screen, or name one in the request.

### Voice and the assist gesture
- Hold the power button (or swipe from a corner) with Veya as your digital assistant: the orb
  listens over whatever you're in, and can use the screen you're on (you can turn that off).
- Speech uses the phone's own on-device recognizer; replies can be spoken.
- Safe things work on the lock screen (time, timers, torch, battery, sums); the rest waits for
  unlock.

### Other apps
- Veya reads the shortcuts and App Actions installed apps already declare, so "open selfie in
  camera" or "start a run in <fitness app>" work without the app knowing about Veya.
- Pick which app handles each kind of task, or name one in the request.

### Summarize, search and compose
- Summarize long text, search across the phone and connected apps, and compose message and email
  drafts that open in your own app. Drafts and summaries use Veya's rules and can use an
  optional on-device language model when one is available.

### Connected apps
- Apps using the Veya SDK can answer questions from their own data and teach Veya their words at
  runtime. Each app is off until you turn it on, with a limit on how sensitive its data may be.
- Signals: apps you turned on can tell Veya the moment something happens, over the open connection
  or with a broadcast Veya checks against the sending app. "What's new" and "anything new from
  <app>" list them; they are kept on the phone for 7 days at most. An app can ask to tell you now;
  Veya then shows a quiet notification, only for apps you turned notifications on for (all off at
  first).
- SDK 0.4.0 (`org.prauga.assistant:assistant-sdk`, Apache-2.0, protocol 4), in its own repository,
  [Veya-sdk](https://github.com/PVOT-OSS/Veya-sdk); building Veya needs it checked out next to
  this one.

### Home and history
- Home is the orb, a greeting and a few suggestions, which learn what you usually do at this time
  of day. "What I can do" lists every capability with an example to try.
- Conversations are grouped by day; swipe to delete, or keep them for 30 days, 3 months or forever.
- "What Veya knows" lists everything kept on the phone, with a delete button for each.

### Privacy
- No `INTERNET` permission, no accounts, ads or analytics. See `PrivacyPolicy.md`.
