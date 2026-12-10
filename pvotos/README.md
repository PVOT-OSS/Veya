<!--
SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
SPDX-License-Identifier: AGPL-3.0-or-later
-->

# Veya in Pvot OS

Veya has two builds from one source: `standard` for any Android phone and `pvotos`, which Pvot OS
ships as a privileged system app. Both have the package `org.prauga.assistant` and neither has the
`INTERNET` permission; every assemble checks the merged manifest for that, and that only `pvotos`
asks for privileged permissions.

| | `standard` | `pvotos` |
| --- | --- | --- |
| Commands, search, SDK, App Actions and shortcuts of launcher apps | yes | yes |
| Run other apps' **app functions** (`AppFunctionManager`, Android 17+) as Veya actions, understood by the rules and the model | no | yes |
| Open **any setting** by its name or keywords from the phone's settings index, highlighted on its page | no | yes |
| `QUERY_ALL_PACKAGES` (names of apps whose functions it runs) | no | yes |

Installed any other way than as a privileged app, the `pvotos` build gets none of its extra
permissions and behaves like `standard`.

## Building

```sh
./gradlew assemblePvotosRelease
# app/build/outputs/apk/pvotos/release/app-pvotos-release.apk
```

## What the OS tree adds

In `vendor/partner_pvot` (the layout `platform_vendor_partner_pvot` already uses for Messages):

1. `apps/Veya/`: the APK renamed to `Veya-pvotos-release.apk`, [Android.bp](Android.bp) and
   [privapp-permissions-org.prauga.assistant.xml](privapp-permissions-org.prauga.assistant.xml).
   Without the allowlist entry a privileged app with ungranted privileged permissions stops the
   phone from booting (`ro.control_privapp_permissions=enforce`).
2. `products/apps_arm64.mk`: `PRODUCT_PACKAGES += Veya`.
3. To make Veya the default assistant: the `config_defaultAssistant` overlay set to
   `org.prauga.assistant` (and `config_defaultDigitalAssistant` where present).
4. To open a setting that has no intent of its own, Settings' `SEARCH_RESULT_TRAMPOLINE` must
   accept Veya: it accepts only the package in `config_settingsintelligence_package_name` (and
   Settings itself), so either patch the trampoline's caller check to also allow
   `org.prauga.assistant`, or leave it: Veya then opens only settings that have their own intent
   and says so for the rest.

The APK keeps the release signature, so it is `presigned`; platform signing is not needed.
