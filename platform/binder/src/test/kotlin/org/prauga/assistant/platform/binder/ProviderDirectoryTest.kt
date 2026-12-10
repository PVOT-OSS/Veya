// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.ComponentName
import android.content.Context
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.ServiceInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.sdk.protocol.Protocol
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ProviderDirectoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val packages = context.packageManager

    private fun provider(packageName: String, permission: String?) {
        val service =
            ServiceInfo().apply {
                this.packageName = packageName
                name = "org.prauga.assistant.sdk.ContextProviderService"
                this.permission = permission
                exported = true
                applicationInfo = ApplicationInfo().apply { this.packageName = packageName }
            }
        shadowOf(packages).addOrUpdateService(service)
        shadowOf(packages)
            .addIntentFilterForService(
                ComponentName(packageName, service.name),
                IntentFilter(Protocol.ACTION_PROVIDER),
            )
    }

    @Test
    fun listsOnlyProvidersOnlyVeyaCanBind() {
        provider("org.prauga.messages", Protocol.PERMISSION_BIND_PROVIDER)
        provider("org.example.open", null)
        provider("org.example.other", "org.example.permission.OTHER")
        val found = PackageManagerDirectory(packages, context.packageName).discover()
        assertEquals(listOf("org.prauga.messages"), found.map { it.packageName })
    }

    @Test
    fun neverListsVeyaItself() {
        provider(context.packageName, Protocol.PERMISSION_BIND_PROVIDER)
        assertEquals(
            emptyList<ProviderComponent>(),
            PackageManagerDirectory(packages, context.packageName).discover(),
        )
    }
}
