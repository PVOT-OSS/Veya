// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

plugins { alias(libs.plugins.pvot.android.library) }

android {
    namespace = "org.prauga.assistant.inference.litert"
    defaultConfig { consumerProguardFiles("consumer-rules.pro") }
}

dependencies {
    api(project(":inference:api"))
    api(project(":understanding:model"))
    implementation(libs.litert)
    implementation(libs.litertlm.android) {
        // Google Play model downloads (with WorkManager and Play services): Veya never downloads.
        exclude(group = "com.google.android.play", module = "ai-delivery")
    }
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(project(":inference:writer"))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
