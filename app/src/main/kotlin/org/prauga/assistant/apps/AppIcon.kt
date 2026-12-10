// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.apps

import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.drawable.toBitmap
import com.prauga.pvot.designsystem.components.list.PvotListRowDefaults
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

/** The app's launcher icon, loaded off the main thread; nothing while it loads or if it is gone. */
@Composable
fun AppIcon(
    packageName: String,
    modifier: Modifier = Modifier,
    size: Dp = PvotListRowDefaults.LeadingSize,
) {
    val context = LocalContext.current
    val icon by
        produceState<ImageBitmap?>(null, packageName) {
            value =
                withContext(Dispatchers.IO) {
                    try {
                        context.packageManager
                            .getApplicationIcon(packageName)
                            .toBitmap()
                            .asImageBitmap()
                    } catch (e: PackageManager.NameNotFoundException) {
                        Timber.d(e, "No icon for %s", packageName)
                        null
                    }
                }
        }
    icon?.let { Image(it, contentDescription = null, modifier = modifier.size(size)) }
}
