// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

import dev.detekt.gradle.extensions.DetektExtension

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.spotless)
    alias(libs.plugins.detekt) apply false
}

val composeRules = libs.detekt.compose

subprojects {
    pluginManager.apply("dev.detekt")
    extensions.configure<DetektExtension> {
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        buildUponDefaultConfig = true
        baseline = file("detekt-baseline.xml")
    }
    dependencies { add("detektPlugins", composeRules) }
}

val generated = listOf("**/build/**", ".gradle/**", ".kotlin/**", ".claude/**", ".idea/**")

spotless {
    kotlin {
        target("**/*.kt")
        targetExclude(generated)
        ktfmt().kotlinlangStyle()
    }
    kotlinGradle {
        target("**/*.gradle.kts")
        targetExclude(generated)
        ktfmt().kotlinlangStyle()
    }
    format("text") {
        target(
            "**/*.md",
            "**/*.xml",
            "**/*.yml",
            "**/*.toml",
            "**/*.lex",
            "**/*.json",
            "**/*.jsonl",
            "**/*.txt",
            "**/*.properties",
            "**/*.pro",
        )
        targetExclude(generated + "local.properties" + "*/dependencies/**")
        trimTrailingWhitespace()
        endWithNewline()
    }
}

extra.apply {
    val versionMajor = 0
    val versionMinor = 3
    val versionPatch = 0
    set("versionCode", versionMajor * 10000 + versionMinor * 100 + versionPatch)
    set("versionName", "$versionMajor.$versionMinor.$versionPatch")
}
