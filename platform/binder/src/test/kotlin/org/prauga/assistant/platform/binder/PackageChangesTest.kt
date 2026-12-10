// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PackageChangesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun send(action: String) =
        context.sendBroadcast(Intent(action, Uri.parse("package:org.example")))

    @Test
    fun aBurstOfChangesIsToldOnceItSettles() {
        var told = 0
        PackageChanges(context, settleMillis = 1_000).watch { told++ }
        send(Intent.ACTION_PACKAGE_REMOVED)
        send(Intent.ACTION_PACKAGE_ADDED)
        send(Intent.ACTION_PACKAGE_REPLACED)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(999))
        assertEquals(0, told)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1))
        assertEquals(1, told)
        send(Intent.ACTION_PACKAGE_CHANGED)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_000))
        assertEquals(2, told)
    }
}
