// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

plugins { alias(libs.plugins.pvot.android.library) }

android {
    namespace = "org.prauga.assistant.inference.writer"
    testOptions { unitTests.isIncludeAndroidResources = true }
}

dependencies {
    api(project(":inference:api"))
    api(project(":understanding"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
