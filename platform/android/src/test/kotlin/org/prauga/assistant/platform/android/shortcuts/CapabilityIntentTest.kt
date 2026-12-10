// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.shortcuts

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CapabilityIntentTest {
    private val withType =
        DeclaredIntent(
            "android.intent.action.VIEW",
            "org.fit",
            "org.fit.Start",
            null,
            parameters = listOf(DeclaredParameter("exercise.name", "type", required = true)),
        )
    private val fallback =
        DeclaredIntent("android.intent.action.VIEW", "org.fit", "org.fit.Home", null)
    private val start =
        DeclaredCapability("actions.intent.START_EXERCISE", listOf(withType, fallback))

    @Test
    fun picksTheFirstIntentWhoseRequiredValuesAreThere() {
        assertEquals(withType, CapabilityIntent.pick(start, mapOf("exercise.name" to "run")))
        assertEquals(fallback, CapabilityIntent.pick(start, emptyMap()))
        assertNull(CapabilityIntent.pick(start.copy(intents = listOf(withType)), emptyMap()))
    }

    @Test
    fun passesValuesAsExtrasKeyedByTheAppsKey() {
        val intent = CapabilityIntent.build(withType, mapOf("exercise.name" to "run"))
        assertEquals("run", intent.getStringExtra("type"))
        assertEquals("org.fit.Start", intent.component?.className)
    }

    @Test
    fun fillsAUrlTemplateInstead() {
        val templated =
            DeclaredIntent(
                null,
                null,
                null,
                null,
                "fit://start{?type,length}",
                listOf(DeclaredParameter("exercise.name", "type", required = false)),
            )
        val intent = CapabilityIntent.build(templated, mapOf("exercise.name" to "trail run"))
        assertEquals("fit://start?type=trail%20run", intent.dataString)
        assertNull(intent.getStringExtra("type"))
    }

    @Test
    fun expandsTheTemplateFormsAppActionsUse() {
        val values = mapOf("q" to "latte", "size" to "large")
        assertEquals("app://order/latte", CapabilityIntent.expand("app://order/{q}", values))
        assertEquals(
            "app://o?q=latte&size=large",
            CapabilityIntent.expand("app://o{?q,size}", values),
        )
        assertEquals("app://o?x=1&q=latte", CapabilityIntent.expand("app://o?x=1{&q}", values))
        assertEquals("app://o", CapabilityIntent.expand("app://o{?missing}", values))
    }
}
