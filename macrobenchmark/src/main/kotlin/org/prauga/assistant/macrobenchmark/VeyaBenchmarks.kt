// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.macrobenchmark

import android.content.Intent
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The 1.0 budgets Veya can only measure on a phone: cold start to the home screen, cold start
 * straight into asking, and a command until the app it opens has drawn its first frame. Run with
 * `./gradlew :macrobenchmark:connectedBenchmarkAndroidTest` on a phone with Clock installed.
 */
@RunWith(AndroidJUnit4::class)
class VeyaBenchmarks {
    @get:Rule val rule = MacrobenchmarkRule()

    @Test
    fun coldStart() =
        rule.measureRepeated(
            packageName = VEYA,
            metrics = listOf(StartupTimingMetric()),
            compilationMode = CompilationMode.DEFAULT,
            startupMode = StartupMode.COLD,
            iterations = ITERATIONS,
        ) {
            pressHome()
            startActivityAndWait()
        }

    @Test
    fun coldStartToAsking() =
        rule.measureRepeated(
            packageName = VEYA,
            metrics = listOf(StartupTimingMetric()),
            compilationMode = CompilationMode.DEFAULT,
            startupMode = StartupMode.COLD,
            iterations = ITERATIONS,
        ) {
            pressHome()
            startActivityAndWait(ask())
        }

    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun commandToAppOnScreen() =
        rule.measureRepeated(
            packageName = VEYA,
            metrics =
                listOf(
                    TraceSectionMetric(TURN),
                    TraceSectionMetric("launching: $CLOCK", targetPackageOnly = false),
                ),
            compilationMode = CompilationMode.DEFAULT,
            startupMode = StartupMode.WARM,
            iterations = ITERATIONS,
            setupBlock = {
                killProcess()
                // Clock already running, as it usually is: its own cold start isn't Veya's time.
                device.executeShellCommand("monkey -p $CLOCK -c android.intent.category.LAUNCHER 1")
                device.wait(Until.hasObject(By.pkg(CLOCK).depth(0)), WAIT_MILLIS)
                pressHome()
                startActivityAndWait(ask())
                device.wait(Until.findObject(By.clazz(EDIT_TEXT)), WAIT_MILLIS).text = COMMAND
            },
        ) {
            device.pressEnter()
            device.wait(Until.hasObject(By.pkg(CLOCK).depth(0)), WAIT_MILLIS)
        }

    private fun ask(): (Intent) -> Unit = { it.action = Intent.ACTION_ASSIST }

    private companion object {
        const val VEYA = "org.prauga.assistant.bench"
        const val CLOCK = "com.google.android.deskclock"
        const val COMMAND = "open clock"
        const val TURN = "veya.turn"
        const val EDIT_TEXT = "android.widget.EditText"
        const val ITERATIONS = 10
        const val WAIT_MILLIS = 5_000L
    }
}
