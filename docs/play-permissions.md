<!--
SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
SPDX-License-Identifier: AGPL-3.0-or-later
-->

# Play Console permission declarations (drafts)

Drafts for Veya 0.3.0 (`org.prauga.assistant`, versionCode 300). Paste them where the Play Console
asks; adjust wording to the field limits.

Veya's release APK requests only: `READ_CONTACTS`, `READ_CALENDAR`, `SET_ALARM`, `POST_NOTIFICATIONS`
(quiet notes from connected apps, off until the user turns them on per app), its own
signature permission `org.prauga.assistant.permission.BIND_CONTEXT_PROVIDER`, and the AndroidX
`DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. It does **not** request `INTERNET`,
`QUERY_ALL_PACKAGES`, SMS, call log, location, microphone or storage permissions. Check this again
on every release with `aapt2 dump badging app-release.apk | grep uses-permission`.

None of these permissions is on Play's restricted list that needs the Permissions Declaration Form
(SMS, Call Log, All files access, `QUERY_ALL_PACKAGES`, background location, and so on). Contacts and
calendar are still runtime ("dangerous") permissions that reviewers check against the listing and
the Data safety form, so the texts below are for the app content questions, the review notes and
any policy follow-up.

## READ_CONTACTS

**Core functionality:** Calling and texting people by name.

**Declaration text:**

> Veya is an on-device assistant. When the user types a request such as "call Sam" or "text mom
> saying hi", Veya looks up that one name in the phone's contacts to find the number, then opens
> the user's own dialer or messaging app with the number filled in for the user to confirm. The
> permission is requested only the first time the user makes such a request. The lookup happens on
> the device; Veya has no internet permission, does not copy or share contacts, and never places a
> call or sends a message itself. Its on-screen answer (the name and number found) is kept only in
> the conversation history on the phone, which the user can delete. Without the permission, every other feature keeps
> working and calling or texting a number still works. If the user has already granted the
> permission, a phone search the user types ("search my phone for Sam") also lists the contact
> names that match the search; a search never requests the permission.

**User-initiated:** yes, only in response to a request the user typed.

## READ_CALENDAR

**Core functionality:** Answering questions about the user's own schedule.

**Declaration text:**

> Veya is an on-device assistant. When the user asks "what's my next meeting", "what's on my
> calendar tomorrow" or "am I free on Friday", Veya reads the events in that time range from the
> phone's calendars and answers on screen. The permission is requested only the first time the user
> asks such a question. The events are read on the device and are not copied or shared; the
> on-screen answer is kept only in the conversation history on the phone, which the user can
> delete. Veya has no internet permission. Veya cannot change calendars: new events are created by opening
> the user's calendar app with the details filled in. Without the permission, every other feature
> keeps working. If the user has already granted the permission, a phone search the user types
> ("search my phone for dentist") also lists events in the next 30 days whose titles match the
> search; a search never requests the permission.

**User-initiated:** yes, only in response to a question the user typed.

## Package visibility (`<queries>`)

Veya does not use `QUERY_ALL_PACKAGES`. It declares intent `<queries>` for standard Android
actions so it can show which installed apps can do each task and hand requests to the one the user
chooses.

**Justification text:**

> Veya is an assistant that carries out requests with the apps already on the phone. It declares
> package visibility only for standard Android intents: launcher apps (to open an app by name),
> maps (`geo:`), web pages, web and system search, media search and playback, viewers for photos,
> audio, video, PDFs and office documents (`content:` URIs), camera and sound recording,
> alarms and timers, calendar inserts, contact inserts, the dialer (`tel:`), messaging (`smsto:`),
> email (`mailto:`), plain-text sharing, and apps that offer Veya's own provider service. The list of
> matching apps is used on the device to show the user which apps can do each task, to let the user
> pick a preferred app, and to open that app. It is never stored as an inventory, logged or sent
> anywhere; Veya has no internet permission.

The launcher `<queries>` entry (`MAIN` + `LAUNCHER`) makes every app with a launcher icon visible.
Intent `<queries>` entries, the launcher one included, are not covered by the `QUERY_ALL_PACKAGES`
declaration, so there is no form to fill in. "open <app>" is a core Veya command; keep the entry and
give the justification above if a reviewer asks.

## Data safety form

- **Does the app collect or share user data?** No. Contacts and calendar events are processed only
  on the device and are not transmitted (Play does not count on-device processing as collection).
  The app allows Android backup (`allowBackup`, cloud backup and device transfer); that copy is made
  by Android and the user's backup provider, not sent to the developer.
- **Is data encrypted in transit?** Not applicable: the app makes no network connections.
- **Can users request deletion?** Yes: conversations can be deleted in the app; clearing app
  storage or uninstalling removes everything Veya stored, including data from connected apps.
- **Ads:** none. **Target audience:** general; not designed for children.

## Privacy policy URL

Point the listing at the published `PrivacyPolicy.md` (for example
<https://github.com/PVOT-OSS/Veya/blob/main/PrivacyPolicy.md>).
