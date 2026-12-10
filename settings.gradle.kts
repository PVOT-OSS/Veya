// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://pvot-oss.github.io/PvotLib/maven") {
            content { includeGroup("com.prauga.pvot") }
        }
    }
}

rootProject.name = "Veya"

include(":app")

include(":intent-engine")

include(":assistant-core")

include(":memory-engine")

include(":platform:android")

include(":platform:binder")

include(":speech:android")

include(":inference:api")

include(":inference:litert")

include(":inference:writer")

include(":context-engine")

include(":capabilities")

include(":understanding")

include(":understanding:model")

include(":benchmarks")

include(":quality:konsist")

// The SDK lives in its own Apache-2.0 repository, checked out next to this one.
includeBuild(providers.gradleProperty("veyaSdkDir").orElse("../Veya-sdk").get()) {
    dependencySubstitution {
        substitute(module("org.prauga.assistant:assistant-sdk")).using(project(":sdk"))
    }
}

providers.gradleProperty("pvotLibDir").orNull?.let { includeBuild(it) }
