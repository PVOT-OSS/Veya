// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

plugins { alias(libs.plugins.pvot.jvm.library) }

dependencies { testImplementation(libs.konsist) }

// The rules read every module's sources, so any of them changing runs the tests again.
tasks.test {
    inputs
        .files(
            rootProject.fileTree(rootProject.rootDir) {
                include("**/*.kt", "**/*.kts")
                exclude(
                    "**/build/**",
                    "**/dependencies/**",
                    ".gradle/**",
                    ".kotlin/**",
                    ".claude/**",
                )
            },
        )
        .withPathSensitivity(PathSensitivity.RELATIVE)
}
