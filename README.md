<!--
SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
SPDX-License-Identifier: AGPL-3.0-or-later
-->

# Veya

Veya is an assistant for Android that runs entirely on your phone. It is command-first, not a
chatbot: you type what you want ("set a timer for 10 minutes", "call Sam", "what's on my calendar
tomorrow") and Veya understands it with fast on-device rules, then either answers straight away or
hands the job to an app you already have.

- **On-device.** Veya has no `INTERNET` permission and never sends what you type or what it reads
  anywhere. Its data leaves the phone only in Android's own device backup, if you use it.
- **Works with any app.** Veya discovers what installed apps can do through standard Android
  contracts (alarms, maps, web search, media, camera, calendar, dialer, messaging, email, sharing)
  and uses them for you. Apps that add the optional
  [Veya SDK](https://github.com/PVOT-OSS/Veya-sdk) can also answer questions from their own data.
- **Predictable.** Every request goes through a classifier with confidence scores. When two
  meanings are equally likely, Veya asks which one you meant instead of guessing; when a detail is
  missing, it asks for that detail.

## What it does (0.3.0)

| Area | Try |
| --- | --- |
| Device | "what's my battery", "turn on the flashlight", "what time is it", "open wifi settings", "open camera" |
| Clock | "set a timer for 5 minutes", "wake me up at 7", "show my alarms" |
| Places and web | "navigate to the station", "search the web for pasta recipes", "open example.org" |
| Media and capture | "play some jazz", "take a photo", "record a voice note" |
| Calendar | "add lunch with Alex tomorrow at 1pm", "what's my next meeting", "am I free on friday" |
| People | "call Sam Lee", "text mom saying hi", "call 555 0100" |
| Calculator | "what's 18% of 240", "seven times six", "square root of 81" |
| Conversions | "5 miles in km", "convert 212 f to celsius", "how many cups in a liter" |
| Dates | "how many days until christmas", "what date is 3 weeks from now", "when is halloween" |
| Connected apps | "search my notes for milk", "messages from Sam", "what did Sam say" (apps that support Veya) |
| Summarize | Shorten a long text to its main points |
| Search | "search my phone for milk", "find sam in my contacts", "search my calendar for dentist": apps, settings pages, contacts and calendar (if already allowed) and connected apps |
| Compose | Draft a message or email, opened in your own app for you to review and send |

Summaries and drafts use Veya's own rules. When an on-device language model is available they can
use it to write more naturally; Veya works fully without one.

**Preferred apps.** The home screen lists each capability and the apps that can do it. Pick one and
Veya uses it for that kind of request; naming an app in the request ("play jazz in VLC") still wins.

Veya does not place calls, send texts or send email by itself: you confirm in the app it opens.

## Privacy

- No internet permission, no accounts, no ads, no analytics.
- Contacts and calendar are read only when you ask something that needs them, after you grant the
  permission, and only on the phone.
- Apps connected through the SDK stay off until you turn each one on, and you choose the most
  sensitive kind of data each may share.

See [PrivacyPolicy.md](PrivacyPolicy.md) for the full policy and every permission.

## Building

Requirements: JDK 21, the Android SDK and a checkout of
[Veya-sdk](https://github.com/PVOT-OSS/Veya-sdk) next to this one. Veya builds the SDK
from that checkout as an included build, in place of `org.prauga.assistant:assistant-sdk`:

```sh
git clone https://github.com/PVOT-OSS/Veya
git clone https://github.com/PVOT-OSS/Veya-sdk
cd Veya
```

To use a checkout elsewhere, pass `-PveyaSdkDir=/path/to/Veya-sdk`.

```sh
./gradlew assembleDebug assembleRelease testDebugUnitTest test lintDebug
```

Before sending a change, run the checks CI runs (`spotlessApply` fixes formatting):

```sh
./gradlew spotlessCheck detekt dependencyGuard :quality:konsist:test
```

A change to the app's dependencies updates the list with `./gradlew :app:dependencyGuardBaseline`.

The debug build installs as `org.prauga.assistant.dev` next to a release build.

The app has two flavours: `standard`, for any Android phone, and `pvotos`, the privileged build
Pvot OS ships as a system app (see [pvotos/README.md](pvotos/README.md)). `assembleDebug`,
`assembleRelease`, `testDebugUnitTest` and `lintDebug` cover both; a single one is, for example,
`assembleStandardRelease` (`app-standard-release.apk`) or `assemblePvotosRelease`. Every assemble
checks the merged manifest: no build may request `INTERNET`, and only `pvotos` may request
privileged permissions.

## Modules

| Module | What it holds |
| --- | --- |
| `:app` | Compose UI (home, Ask Veya, conversations, apps) and Hilt wiring |
| `:understanding` | Language data and parsers: the lexicon (`lexicon/<lang>.lex`), numbers, times, durations, dates, arithmetic, units |
| `:intent-engine` | Utterance normalisation, pattern matching with confidence, ambiguity and missing details |
| `:assistant-core` | Turns a message into assistant events; conversation store contract |
| `:memory-engine` | Room database: conversations and the index of data connected apps share |
| `:context-engine` | Asks connected apps for context, with grants, sensitivity limits and time limits |
| `:capabilities` | Discovers what installed apps can do, the preferred app for each, and the commands handed to them (including calls and texts to contacts) |
| `:platform:android` | On-phone answers: battery, flashlight, opening apps and settings, time, date, device info, calculator, unit conversions, date maths, calendar |
| `:platform:binder` | The service connected apps register with, live providers and their vocabulary |
| `:inference:api`, `:inference:litert` | Optional on-device language model support (LiteRT-LM) |
| `:benchmarks` | Latency harness for understanding and context queries |
| `:quality:konsist` | Tests for Veya's code rules (imports, logging, naming) |

Every word Veya understands lives in `understanding/src/main/resources/org/prauga/assistant/understanding/lexicon/`;
the Kotlin code is language-free. Replies come from Android string resources.

## Licence

Veya is free software under the [GNU Affero General Public License v3.0 or later](LICENSES/AGPL-3.0-or-later.txt).
The [SDK](https://github.com/PVOT-OSS/Veya-sdk), in its own repository, is licensed under the
[Apache License 2.0](LICENSES/Apache-2.0.txt) so any app, open or closed, can integrate with Veya. The project follows [REUSE](https://reuse.software/).
