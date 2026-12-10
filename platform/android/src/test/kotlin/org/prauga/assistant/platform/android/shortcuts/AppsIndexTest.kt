// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.shortcuts

import org.junit.Assert.assertEquals
import org.junit.Test

class AppsIndexTest {
    private val camera =
        AppDeclared("org.cam", "Camera", 1L, DeclaredActions(emptyList(), emptyList()))

    @Test
    fun buildsOnceAndAgainOnlyWhenTheAppsChange() {
        var apps = listOf(camera)
        var reads = 0
        var builds = 0
        val index =
            AppsIndex(
                source = {
                    reads++
                    apps
                },
                background = { it.run() },
            ) { list ->
                builds++
                list.size
            }
        repeat(100) { assertEquals(1, index.current()) }
        assertEquals(1, builds)
        apps = emptyList()
        assertEquals(0, index.current())
        repeat(100) { index.current() }
        assertEquals(2, builds)
        assertEquals(203, reads)
    }
}
