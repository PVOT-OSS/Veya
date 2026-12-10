// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.os.RemoteException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import org.prauga.assistant.sdk.protocol.IActionCallback
import org.prauga.assistant.sdk.protocol.IContextProvider
import org.prauga.assistant.sdk.protocol.Protocol

/** What came of asking an app to run one of its actions. */
sealed interface ActionRun {
    /** The app did it; [text] is its short report, possibly empty. */
    data class Done(val text: String) : ActionRun

    /** The app tried and could not; [text] says why, possibly empty. */
    data class Failed(val text: String) : ActionRun

    /** The app no longer offers the action. */
    data object Unknown : ActionRun

    /** The app did not let Veya run it. */
    data object Refused : ActionRun

    data object TimedOut : ActionRun

    /** The app is not installed, not reachable, or went away mid-request. */
    data object Unreachable : ActionRun

    /** The user has not turned the app on, or not let Veya run its actions. */
    data object NotEnabled : ActionRun
}

fun interface ActionPerformer {
    suspend fun perform(
        packageName: String,
        actionId: String,
        slots: Map<String, String>,
        timeoutMillis: Long,
    ): ActionRun
}

/** Asks [this] to run [actionId] and waits for its one answer; never throws for the app's sake. */
internal suspend fun IContextProvider.performAction(
    actionId: String,
    slots: Map<String, String>,
): ActionRun = suspendCancellableCoroutine { continuation ->
    val answered = AtomicBoolean(false)
    fun answer(run: ActionRun) {
        if (answered.compareAndSet(false, true)) continuation.resume(run)
    }
    val names = slots.keys.toTypedArray()
    val values = Array(names.size) { slots.getValue(names[it]).take(Protocol.MAX_SLOT_VALUE_CHARS) }
    val callback =
        object : IActionCallback.Stub() {
            override fun onResult(status: Int, text: String?) {
                answer(runOf(status, text.orEmpty()))
            }
        }
    try {
        remoteCall { perform(actionId, names, values, callback) }
    } catch (e: RemoteException) {
        answer(ActionRun.Unreachable)
    }
}

private val WHITESPACE = Regex("\\s+")

private fun runOf(status: Int, text: String): ActionRun {
    val report =
        WHITESPACE.replace(text.take(Protocol.MAX_RESULT_CHARS * 2), " ")
            .trim()
            .take(Protocol.MAX_RESULT_CHARS)
    return when (status) {
        Protocol.ACTION_DONE -> ActionRun.Done(report)
        Protocol.ACTION_UNKNOWN -> ActionRun.Unknown
        Protocol.ACTION_REFUSED -> ActionRun.Refused
        else -> ActionRun.Failed(report)
    }
}
