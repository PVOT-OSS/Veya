<!--
SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
SPDX-License-Identifier: AGPL-3.0-or-later
-->

# Privacy Policy — Veya

_Effective 27 November 2026, from version 0.3.0_

Veya (package `org.prauga.assistant`) is an on-device assistant published by Saalim Quadri for
PVOT-OSS. This policy explains what the app does with your data.

**In short: Veya has no accounts, no ads, no analytics and no tracking. It does not have the
internet permission, so Android does not let it open a network connection. Nothing you type and
nothing it reads leaves your phone.**

## How Veya works

Everything you ask is understood on the phone, by rules built into the app. Veya then either answers
itself (time, battery, sums, conversions, dates, your calendar) or opens another app you have with
your request filled in (a timer in your clock app, directions in your maps app, a text in your
messaging app). When it opens another app, that app's own privacy policy applies to what you do
there. Veya never places a call, sends a message or sends an email by itself: you confirm in the
app it opens.

Summaries and drafts are written on the phone. If an on-device language model is present they may
use it; the model runs on the phone too.

## What Veya stores

All of it stays in the app's private storage on your phone:

- **Conversations**: what you asked and what Veya answered, so you can look back. You can delete
  any conversation from the Conversations screen.
- **Preferred apps**: which app you chose for each kind of task.
- **Data shared by connected apps**: when you turn on an app that supports Veya, items that app
  chooses to share (for example message snippets) are kept in a local index so Veya can answer
  quickly. Items expire when the sharing app says so, are removed when that app withdraws them, and
  are never passed to any other app.
- **Words connected apps teach Veya** (such as the names of the kinds of items they hold), so their
  questions are understood while the app is closed.
- **An optional model file**: if you import an on-device language model, Veya copies the file you
  pick into its private storage. Veya never downloads one.

Clearing Veya's storage in Android settings, or uninstalling the app, removes all of it.

## Permissions

| Permission | Why |
| --- | --- |
| Contacts (`READ_CONTACTS`) | To find the number when you ask Veya to call or text someone by name. Asked the first time you do so. Veya looks up only the name you said and does not copy or keep your contacts. |
| Calendar (`READ_CALENDAR`) | To answer "what's my next meeting" and "what's on my calendar tomorrow". Asked the first time you ask. Veya reads only the events for the time you asked about and does not keep them. Veya cannot change your calendar; new events are added in your calendar app. |
| Set alarms (`SET_ALARM`) | To hand alarms and timers to your clock app. It does not reveal any data. |
| Package visibility (`<queries>`) | Android shows an app only the other apps it declares interest in. Veya declares standard actions (maps, web search, media, camera, alarms, calendar, dialer, messaging, email, sharing, opening apps from the launcher) so it can list which installed apps can do each task and open the one you choose. It does not record which apps you have or send that list anywhere. |
| Connect to apps that support Veya (`org.prauga.assistant.permission.BIND_CONTEXT_PROVIDER`) | Veya's own permission, granted only to apps signed by the same developer, so that only Veya can connect to the sharing service inside apps that use the Veya SDK. Apps that support Veya stay off until you turn each one on, and you set the most sensitive kind of data each may share. |
| `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | Added by an Android support library to keep the app's internal broadcasts private to the app. |

Contacts and calendar are optional: if you deny them, everything else keeps working and Veya tells
you why it could not answer.

## Backups

Android may include the app's data in your device backup and in a transfer to a new device,
following your device's backup settings.

## Children

Veya does not collect personal information from anyone, including children.

## Changes

Changes to this policy are published with the app's source and take effect with the release that
ships them.

## Contact

Open an issue at <https://github.com/PVOT-OSS/Veya/issues>.
