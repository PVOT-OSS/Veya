<!--
SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
SPDX-License-Identifier: AGPL-3.0-or-later
-->

# Veya

Veya is an open source assistant for Android that stays on your phone. Say or type what you want and
it does it, or opens the app that can. It has no internet permission and no account.

<a href="https://play.google.com/store/apps/details?id=org.prauga.assistant"><img src="https://play.google.com/intl/en_us/badges/images/generic/en_badge_web_generic.png" alt="Get it on Google Play" height="80"></a>

<p>
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" alt="Veya's home screen with its orb and a few things to try" width="230">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" alt="The list of what Veya can do and the app it uses for each" width="230">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" alt="The privacy screen, where everything Veya keeps can be deleted" width="230">
</p>

## Features

- Timers, alarms, calls, texts, emails, calendar, maps, music and photos, through the apps you
  already have
- Maths, units, dates, battery, flashlight and settings, answered right there
- Follow-ups: "make it 20", "no, dad"
- Works with your apps' own shortcuts, and with the data and actions of apps that use the
  [Veya SDK](https://github.com/PVOT-OSS/Veya-sdk)
- Asks when a request could mean two things, instead of guessing
- Learns how you word things, on the phone; see and delete everything it keeps
- Voice, the assistant gesture, a quick settings tile and the lock screen
- Reminders that ring like a call (from 1.1.0)

## Things to try

```
set a timer for 10 minutes
text mom I'm on my way
what's my next meeting
what's 18% of 240
5 miles in km
make it 20
```

## Privacy

Veya can't go online: it doesn't ask for the internet permission, and the build fails if anything adds
it. Requests are understood by a small model inside the app. Each app you have stays off until you
let Veya use its data. The [privacy policy](PrivacyPolicy.md) has the details.

## For developers

Add the [Veya SDK](https://github.com/PVOT-OSS/Veya-sdk) to your app so people can ask Veya about its
data and have it do things there. The model that understands requests is trained in
[Veya-model](https://github.com/PVOT-OSS/Veya-model); [docs/ai.md](docs/ai.md) explains how the parts
work together.

To build Veya:

```sh
git clone --recurse-submodules https://github.com/PVOT-OSS/Veya
cd Veya
./gradlew :app:assembleStandardDebug
```

You need JDK 21 and the Android SDK.

## Chat

You can chat with the community on [Discord](https://discord.gg/mkYWaJhV6U).

## Reporting bugs

Open an [issue](https://github.com/PVOT-OSS/Veya/issues) with:

- What you said or typed, and what Veya did
- Steps to reproduce it
- Veya version
- Device / OS information

Leave out anything private, such as names or numbers.

## Contributing

Contributions welcome! Please see the [contributing guidelines](CONTRIBUTING.md) for details.

## Contact

Veya is developed and maintained by [Saalim Quadri](https://github.com/danascape) and
[Bhoomi Agrawal](https://github.com/BhoomiAgrawal12).

## License

Copyright (c) Saalim Quadri

Licensed under the AGPL-3.0-or-later: [LICENSE.md](LICENSE.md). Files shared with the Pvot app template
are Apache-2.0, as their headers say.

Google Play and the Google Play logo are trademarks of Google LLC.
