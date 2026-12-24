<!--
SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
SPDX-License-Identifier: AGPL-3.0-or-later
-->

# Privacy Policy — Veya

_Effective from version 1.0.0 (first published 27 November 2026 with version 0.3.0)_

Veya (package `org.prauga.assistant`) is an on-device assistant published by Saalim Quadri for
PVOT-OSS. This policy explains what the app does with your data.

**In short: Veya has no accounts, no ads, no analytics and no tracking. It does not have the
internet permission, so Android does not let it open a network connection. Veya never sends what
you type or what it reads anywhere. The only way its data can leave the phone is Android's own
device backup, and then only your settings (see [Backups](#backups)).**

## How Veya works

Everything you ask is understood on the phone, by rules and a small understanding model built into
the app. Veya then either answers itself (time, battery, sums, conversions, dates, your calendar) or
opens another app you have with your request filled in (a timer in your clock app, directions in your maps app, a text in your
messaging app). When it opens another app, that app's own privacy policy applies to what you do
there. Veya never places a call, sends a message or sends an email by itself: you confirm in the
app it opens.

### What's on screen

If Veya is your phone's digital assistant and you press the assist gesture (or hold the power
button) over another app, Android hands Veya the text that app is showing; Veya never sees password
fields. Veya reads it only at that moment, to offer what it can do with it and to know what "this"
means in your request. The text is kept in memory for that one conversation and never written to
storage; what you then ask and what Veya answers are saved like any other conversation. Veya notes
under "What Veya knows" that it read the screen of that app, and when, but not what it said. Nothing
is read on the lock screen. You can turn this off with "Use what's on screen" in Veya's settings.

### Voice

When you tap the microphone, or open Veya with the assist gesture, Veya listens through your phone's
on-device speech recognizer, never one that needs the internet. Nothing is recorded: Veya keeps only
the text you said, in that conversation, like a typed question. Spoken replies use the text-to-speech
engine installed on your phone.

### Other apps' shortcuts and actions

To know what your other apps can do, Veya reads the shortcuts and App Actions that launchable apps
publish in their own package (the same public metadata your launcher reads), and the actions that
apps supporting Veya declare. This lists what an app offers, not anything you did in it. These lists
stay on the phone, and Veya reads an app's again only when the app is updated.

### Veya built into Pvot OS

Pvot OS ships its own build of Veya as part of the system. That build can also run the app
functions other apps offer to the system (such as "create note" in a notes app) and open any
setting by its name from the index the phone keeps for Settings search. It reads only which
functions and settings exist and their names, never what you did in an app; the lists stay on the
phone. A function runs only when you ask for it, the app's answer is saved in that conversation like
any other answer, and the app itself decides what the function may do. This build has no internet
permission either.

### Follow-ups

So you can change what Veya just did ("make it 15", "no, dad"), it remembers the last action it ran
in a conversation, and its details, in memory for 2 minutes. This is never written to storage and is
gone when Veya closes.

### Reminder calls

When you ask Veya to call you with a reminder ("call me at 6 to remind me about the dentist"), Veya
keeps the reminder on the phone and sets an Android alarm for its time. At that time the phone rings
like an incoming call. Over the lock screen the notification shows only that Veya is calling; when
you answer, the call screen shows and Veya says the reminder, and there you can only snooze it, have
Veya call again later, or say it's done. Nothing on that screen unlocks the phone or opens the rest
of Veya. What you say during the call is heard by the on-device speech recognizer like any other
request and is not saved. A call you decline or don't answer within about 30 seconds becomes a
missed-call notification.

### Lock screen

When Veya is opened over the lock screen, it only does things that reveal nothing about you (the
time and date, timers and alarms, setting a reminder call, the torch, the battery, sums and
conversions, and small talk);
anything else waits until you unlock the phone. You can turn this off in Voice and lock screen.

Summaries and drafts are written on the phone. If an on-device language model is present they may
use it; the model runs on the phone too.

## What Veya stores

All of it is kept in the app's private storage on your phone:

- **Conversations**: what you asked and what Veya answered, so you can look back. You can delete
  any conversation from the Conversations screen, delete them all on the Privacy screen, and choose
  there to keep them forever, for 3 months or for 30 days; older ones are deleted when Veya starts
  and once a day while it runs.
- **Your settings**: which app you chose for each kind of task, which connected apps you turned on,
  whether Veya may run their actions, and the most sensitive kind of data each may share.
- **My information**: the name, phone number and email address you give Veya about yourself (typed,
  or copied from your contacts profile or a contact you pick), and the people and places you name by
  their relation to you ("Mom is Sam Lee", "my office is 12 Main Street"). Veya uses them to answer
  "who am I" and to know who "Mom" is. You can change or delete them on the My information screen.
- **Reminders**: the time and what you asked to be reminded of, for each reminder call you set. A
  reminder is deleted when you say it's done, when you cancel it ("cancel the dentist reminder"),
  or when you delete it under "What Veya knows", which lists every one. A missed call stays until
  you open it or delete it. Veya also remembers whether it already asked you once to allow exact
  alarms and full-screen calls, and nothing else about them.
- **Data shared by connected apps**: when you turn on an app that supports Veya, items that app
  chooses to share (for example message snippets) are kept in a local index so Veya can answer
  quickly. Items expire when the sharing app says so, are removed when that app withdraws them, and
  are never passed to any other app.
- **What you taught Veya**: when Veya didn't understand a request, or you said the action it
  guessed was wrong, and you picked what you meant, it remembers that request and your choice (and, when the understanding model is present, a list
  of numbers the model computed from the request), at most 500 of them, so it understands you next
  time. An action you said was wrong is not counted among your habits. You can forget them all on
  the On-device model screen, or under "What Veya knows".
- **How you phrase things**: at most once a night, while the phone charges and is idle, Veya uses
  those choices (and, weakly, how often you run each action) to learn a small set of numbers, a few
  kilobytes, that help it understand new requests worded the way you word them. Before using a new
  set it tests it on requests built into the app and on some of your choices it held back; if the
  new set does worse, Veya keeps the one it had, and it keeps the one before to go back to. "What
  Veya knows" shows when it last learned and from how many choices. Turn off "Learn from my
  choices" on the On-device model screen and Veya stops recording choices and learning from them.
  "Forget what you taught Veya" deletes the choices and everything learned from them.
- **What Veya read from connected apps**: for each app, which kinds of data Veya used to answer
  you (such as "messages") and how many items, with the time. Never what the items said. These
  notes are kept for 30 days, and the "What Veya knows" screen on the Privacy screen lists them
  next to everything else Veya keeps, with a delete button for each.
- **Your habits**: which actions you run (such as "set a timer" or "open Maps"), when, and whether
  that was in the morning, afternoon, evening or night, on a weekday or the weekend. Never what your
  requests said. Veya uses them to order its
  choices and to suggest what you usually do. They are kept for 90 days, and "What Veya knows" and
  the Privacy screen list them with a button to forget them.
- **Words connected apps teach Veya** (such as the names of the kinds of items they hold), so their
  questions are understood while the app is closed.
- **Signals from connected apps**: an app you turned on may tell Veya that something just happened
  ("a new message from Sam"). Veya keeps the last 50 of these per app, 500 in all, for at most 7
  days (a week), so it can answer "what's new". They are dropped when you turn the app off or
  uninstall it. If you turn on "Suggest what I usually do" for an app, a new signal from it may
  bring a quiet notification suggesting the action you most often run with that app at that time of
  day: only an action you already ran, at most once per signal, and never between 22:00 and 08:00.
  Veya remembers which of the last 500 signals it already made a suggestion for, by the app's
  own reference to them, never what they said.
- **An optional model file**: if you import an on-device language model, Veya copies the file you
  pick into its private storage. Veya never downloads one. The copy is left out of backups and
  transfers to a new phone; import it again there.

Clearing Veya's storage in Android settings, or uninstalling the app, removes all of it.

## Permissions

| Permission | Why |
| --- | --- |
| Contacts (`READ_CONTACTS`) | To find the number when you ask Veya to call or text someone by name. Asked the first time you do so. Veya looks up only the name you said and does not copy your contacts. When you search the phone ("search my phone for Sam") and have already allowed contacts, Veya also lists the contact names that match what you searched for; a search never asks for the permission. Its answer (the name and number it found) is saved in that conversation like any other answer. On the My information screen, "Use my profile" and "Choose a contact" read only that one card's name, number and email address, and only when you tap them. |
| Calendar (`READ_CALENDAR`) | To answer "what's my next meeting" and "what's on my calendar tomorrow". Asked the first time you ask. Veya reads only the events for the time you asked about and does not copy your calendar. When you search the phone and have already allowed the calendar, Veya also looks through the next 30 days of events for titles that match what you searched for; a search never asks for the permission. Its answer (the event titles and times) is saved in that conversation like any other answer. Veya cannot change your calendar; new events are added in your calendar app. |
| Microphone (`RECORD_AUDIO`) | To hear what you ask when you tap the microphone, or when you open Veya with the assist gesture. Asked the first time you tap it. Veya listens only while the microphone button shows it is listening, uses only your phone's on-device speech recognizer (never one that needs the internet), and keeps no recording: only the text you said is saved, in that conversation, like a typed question. |
| Set alarms (`SET_ALARM`) | To hand alarms and timers to your clock app. It does not reveal any data. |
| Package visibility (`<queries>`) | Android shows an app only the other apps it declares interest in. Veya declares standard actions (maps, web pages and web search, media, opening photos, audio, video, PDFs and documents, camera and sound recording, alarms, calendar, contacts, dialer, messaging, email, sharing, opening apps from the launcher, text-to-speech engines, and apps that support Veya) so it can list which installed apps can do each task and open the one you choose. It does not keep a list of the apps you have or send it anywhere. |
| Connect to apps that support Veya (`org.prauga.assistant.permission.BIND_CONTEXT_PROVIDER`) | Veya's own permission, granted only to apps signed by the same developer, so that only Veya can connect to the sharing service inside apps that use the Veya SDK. Apps that support Veya stay off until you turn each one on, and you set the most sensitive kind of data each may share. |
| Notifications (`POST_NOTIFICATIONS`) | To ring when a reminder call you set is due, and to show a missed call afterwards; asked the first time you set a reminder. Otherwise only to show a quiet notification when a connected app says something is worth telling you, or to suggest what you usually do when it does, and only for apps you turned these on for; they are all off at first. |
| Alarms and reminders (`SCHEDULE_EXACT_ALARM`) | So a reminder call rings on the minute you asked for, also while the phone saves battery. You allow it in Android's settings; the first time you set a reminder without it, Veya offers to open that page, once. Without it, Veya still rings, but Android may hold the call back a few minutes, and Veya tells you so. It reveals no data. |
| Full-screen calls (`USE_FULL_SCREEN_INTENT`) | So a reminder call can show over the lock screen like an incoming call. On Android 14 and later you allow it in Android's settings, and Veya offers to open that page once. Without it, the call shows as a notification at the top of the screen instead. It reveals no data. |
| Run at startup (`RECEIVE_BOOT_COMPLETED`) | Android forgets alarms when the phone restarts. Veya sets its reminder calls again after a restart, and after the clock or time zone changes; reminders whose time passed while the phone was off show as missed calls. Nothing else runs. |
| Run other apps' functions (`EXECUTE_APP_FUNCTIONS`), Pvot OS build only | Granted only to apps that are part of the system. To list the functions other apps offer and run the one you ask for. |
| Settings search index (`READ_SEARCH_INDEXABLES`), Pvot OS build only | Granted only to apps that are part of the system. To find a setting by its name and open its page. |
| See all apps (`QUERY_ALL_PACKAGES`), Pvot OS build only | To show the name of the app whose function Veya runs. It does not keep a list of your apps or send it anywhere. |
| `org.prauga.assistant.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | Added by an Android support library to keep the app's internal broadcasts private to the app. |

Contacts, calendar, the microphone, exact alarms and full-screen calls are optional: if you deny them, everything else keeps working and Veya tells
you why it could not answer.

## Backups

Veya leaves what it knows about you out of Android's cloud backup and out of a transfer to a new
phone: conversations, My information, reminders, the data, words, actions and signals connected
apps shared, the notes of what Veya read, your habits, what you taught Veya and what it learned
from it never leave the phone that way, and neither does an imported model.

What Android may back up or transfer, following your device's backup settings, is your settings:
your preferred apps, which connected apps you turned on and what they may share, and Veya's own
switches (screen, voice, lock screen, how long conversations are kept). A cloud backup is made and
stored by Android and your backup provider, not by Veya.

## Children

Veya does not collect personal information from anyone, including children.

## Changes

Changes to this policy are published with the app's source and take effect with the release that
ships them.

## Backups with Pvot Cloud

You can back up the app's data with a backup app that uses the open Pvot Cloud contract, such
as Pvot Cloud. The app first asks you to allow that backup app, showing its name and certificate;
after that, the backup app can copy the app's data into its own encrypted backup and put it back
when you restore. Where that backup is stored is chosen in the backup app.

## Contact

Open an issue at <https://github.com/PVOT-OSS/Veya/issues>.
