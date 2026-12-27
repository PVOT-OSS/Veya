// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.os.RemoteException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import org.prauga.assistant.sdk.protocol.ActionReplyParcel
import org.prauga.assistant.sdk.protocol.ActionRequestParcel
import org.prauga.assistant.sdk.protocol.IActionCallback
import org.prauga.assistant.sdk.protocol.IActionReplyCallback
import org.prauga.assistant.sdk.protocol.IContextProvider
import org.prauga.assistant.sdk.protocol.Protocol

/** What came of asking an app to run one of its actions. */
sealed interface ActionRun {
    /** The app did it; [text] is its short report, possibly empty. */
    data class Done(val text: String, val link: String? = null, val undo: String? = null) :
        ActionRun

    /** The app did nothing yet: [picks] are what the request could mean. */
    data class Choose(val question: String, val picks: List<Pick>) : ActionRun

    /** The app tried and could not; [text] says why, possibly empty. */
    data class Failed(val text: String) : ActionRun

    /** The app no longer offers the action. */
    data object Unknown : ActionRun

    /** The app did not let Veya run it. */
    data object Refused : ActionRun

    /** With [repeatable], asking again tells what came of it and runs nothing twice. */
    data class TimedOut(val repeatable: Boolean = false) : ActionRun

    /** The app is not installed, not reachable, or went away mid-request. */
    data object Unreachable : ActionRun

    /** The user has not turned the app on, or not let Veya run its actions. */
    data object NotEnabled : ActionRun
}

/** One thing a request could mean, and the slots that say so. */
data class Pick(val label: String, val slots: Map<String, String>)

/**
 * A request to an app: run [actionId] with [texts] as the user said them and the [values] Veya read
 * in them, or take back what [undo] names. The app runs one [id] once.
 */
data class ActionCall(
    val packageName: String,
    val actionId: String,
    val texts: Map<String, String> = emptyMap(),
    val values: Map<String, String> = emptyMap(),
    val id: String = "",
    val confirmed: Boolean = false,
    val undo: String? = null,
)

fun interface ActionPerformer {
    suspend fun perform(call: ActionCall, timeoutMillis: Long): ActionRun
}

/** Sends [call] to [this], which speaks [version], and waits for its one answer; never throws. */
internal suspend fun IContextProvider.performAction(call: ActionCall, version: Int): ActionRun =
    suspendCancellableCoroutine { continuation ->
        val answered = AtomicBoolean(false)
        fun answer(run: ActionRun) {
            if (answered.compareAndSet(false, true)) continuation.resume(run)
        }
        val names = call.texts.keys.toTypedArray()
        val texts = Array(names.size) { call.texts.getValue(names[it]).capped() }
        try {
            remoteCall {
                if (version >= Protocol.VERSION_REQUESTS) {
                    val values = Array(names.size) { call.values[names[it]].orEmpty() }
                    request(
                        ActionRequestParcel(
                            call.id,
                            call.actionId,
                            names,
                            texts,
                            values,
                            call.confirmed,
                            call.undo,
                        ),
                        object : IActionReplyCallback.Stub() {
                            override fun onReply(reply: ActionReplyParcel?) {
                                answer(reply?.toRun() ?: ActionRun.Failed(""))
                            }
                        },
                    )
                } else {
                    perform(
                        call.actionId,
                        names,
                        texts,
                        object : IActionCallback.Stub() {
                            override fun onResult(status: Int, text: String?) {
                                answer(ActionReplyParcel(status, text.orEmpty()).toRun())
                            }
                        },
                    )
                }
            }
        } catch (e: RemoteException) {
            answer(ActionRun.Unreachable)
        }
    }

private val WHITESPACE = Regex("\\s+")

private fun String.capped() = take(Protocol.MAX_SLOT_VALUE_CHARS)

private fun String.line(limit: Int) = WHITESPACE.replace(take(limit * 2), " ").trim().take(limit)

private fun ActionReplyParcel.toRun(): ActionRun {
    val report = text.line(Protocol.MAX_RESULT_CHARS)
    return when (status) {
        Protocol.ACTION_DONE ->
            ActionRun.Done(
                report,
                AppLinks.checked(link),
                undo?.takeIf { it.length in 1..Protocol.MAX_TOKEN_CHARS },
            )
        Protocol.ACTION_CHOOSE -> {
            val picks = options.mapNotNull { it.toPick() }
            if (picks.isEmpty()) ActionRun.Failed(report) else ActionRun.Choose(report, picks)
        }
        Protocol.ACTION_UNKNOWN -> ActionRun.Unknown
        Protocol.ACTION_REFUSED -> ActionRun.Refused
        else -> ActionRun.Failed(report)
    }
}

private fun ActionReplyParcel.Option.toPick(): Pick? {
    val slots = buildMap {
        slotNames.asList<String?>().take(Protocol.MAX_SLOTS).forEachIndexed { i, name ->
            val value = slotTexts.getOrNull(i)
            if (name != null && SLOT_NAME.matches(name) && value != null) put(name, value.capped())
        }
    }
    val shown = label.line(Protocol.MAX_CHOICE_CHARS)
    return Pick(shown, slots).takeIf { shown.isNotEmpty() && slots.isNotEmpty() }
}
