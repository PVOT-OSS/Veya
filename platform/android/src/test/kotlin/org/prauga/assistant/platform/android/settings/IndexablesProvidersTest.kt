// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.settings

import android.content.pm.ApplicationInfo
import android.content.pm.ProviderInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IndexablesProvidersTest {
    private fun provider(flags: Int, permission: String? = READ, exported: Boolean = true) =
        ProviderInfo().apply {
            this.exported = exported
            readPermission = permission
            applicationInfo = ApplicationInfo().apply { this.flags = flags }
        }

    @Test
    fun onlyTheSystemsProtectedIndexesAreRead() {
        assertTrue(IndexablesProviders.trusted(provider(ApplicationInfo.FLAG_SYSTEM)))
        assertFalse(IndexablesProviders.trusted(provider(0)))
        assertFalse(IndexablesProviders.trusted(provider(ApplicationInfo.FLAG_SYSTEM, null)))
        assertFalse(
            IndexablesProviders.trusted(provider(ApplicationInfo.FLAG_SYSTEM, exported = false)),
        )
    }

    private companion object {
        const val READ = "android.permission.READ_SEARCH_INDEXABLES"
    }
}
