// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

plugins {
    alias(libs.plugins.pvot.android.application)
    alias(libs.plugins.pvot.android.compose)
    alias(libs.plugins.pvot.hilt)
}

android {
    namespace = "org.prauga.assistant"

    buildFeatures { buildConfig = true }

    defaultConfig {
        applicationId = "org.prauga.assistant"
        versionCode = rootProject.extra["versionCode"] as Int
        versionName = rootProject.extra["versionName"] as String
    }

    buildTypes {
        debug { applicationIdSuffix = ".dev" }
        release {
            optimization { enable = true }
            // LiteRT-LM ships no 32-bit library and x86_64 is only for emulators: phones get arm64.
            ndk { abiFilters += "arm64-v8a" }
        }
    }
}

dependencies {
    implementation(project(":memory-engine"))
    implementation(project(":platform:android"))
    implementation(project(":platform:binder"))
    implementation(project(":capabilities"))
    implementation(project(":inference:litert"))
    implementation(project(":inference:writer"))
    implementation(libs.timber)
    implementation(libs.pvot.design.system)
    implementation(libs.pvot.core.ui)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    testImplementation(libs.kotlinx.coroutines.test)
}
