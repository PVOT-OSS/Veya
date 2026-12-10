// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.os.RemoteException

/**
 * Runs [call] against another app. Binder hands Veya some of that app's own exceptions, and a reply
 * it can't read fails in Veya; so that no app can crash Veya, each is a [RemoteException] here. A
 * reply can also claim an array far longer than it carries: reading it fails its one allocation
 * before anything is kept, so that too is only a bad reply.
 */
@Suppress("TooGenericExceptionCaught")
internal inline fun <T> remoteCall(call: () -> T): T =
    try {
        call()
    } catch (e: RuntimeException) {
        throw RemoteException(e.message).apply { initCause(e) }
    } catch (e: OutOfMemoryError) {
        throw RemoteException(e.message).apply { initCause(e) }
    }
