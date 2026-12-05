<!--
SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
SPDX-License-Identifier: AGPL-3.0-or-later
-->

# Changelog

All notable changes to Veya. Versions follow `MAJOR.MINOR.PATCH`; the Android versionCode is
`MAJOR * 10000 + MINOR * 100 + PATCH`.

## 0.3.0 — unreleased (versionCode 300)

The first release of Veya: an on-device, command-first assistant with no internet permission.

### Understanding
- Requests are classified on the phone with confidence scores. Veya asks which meaning you wanted
  when two are equally likely, and asks for a missing detail ("navigate" → "Which place?"),
  filling it from your next message.
- Every word Veya understands lives in a language file, so languages can be added without code;
  the engine follows the device's language list.
- A leading wake word ("Veya, …") is ignored.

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
- Home shows what Veya can do with an example for each capability, the apps sharing with Veya and
  recent questions; "Try it" fills in an example without sending it.
- Conversations are kept on the phone and can be deleted.

### Privacy
- No `INTERNET` permission, no accounts, ads or analytics. See `PrivacyPolicy.md`.
