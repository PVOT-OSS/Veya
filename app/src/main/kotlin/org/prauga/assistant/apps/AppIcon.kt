// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.apps

import android.content.pm.PackageManager
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.drawable.toBitmap
import com.prauga.pvot.designsystem.components.list.PvotListRowDefaults
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * The app's launcher icon, loaded off the main thread and kept, so scrolling back shows it at once.
 * Holds its place while it loads or if it is gone.
 */
@Composable
fun AppIcon(
    packageName: String,
    modifier: Modifier = Modifier,
    size: Dp = PvotListRowDefaults.LeadingSize,
) {
    val packages = LocalContext.current.packageManager
    val pixels = with(LocalDensity.current) { size.roundToPx() }
    val key = "$packageName@$pixels"
    val icon by
        produceState(loaded[key], key) {
            if (value == null) {
                value = withContext(Dispatchers.IO) { packages.icon(packageName, pixels) }
                value?.let { loaded.put(key, it) }
            }
        }
    Box(modifier.size(size)) {
        icon?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize()) }
    }
}

private fun PackageManager.icon(packageName: String, pixels: Int): ImageBitmap? =
    try {
        getApplicationIcon(packageName).toBitmap(pixels, pixels).asImageBitmap()
    } catch (e: PackageManager.NameNotFoundException) {
        Timber.d(e, "No icon for %s", packageName)
        null
    }

private const val KEPT = 128
private val loaded = LruCache<String, ImageBitmap>(KEPT)
