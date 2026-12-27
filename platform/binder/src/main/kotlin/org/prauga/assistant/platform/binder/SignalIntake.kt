// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import org.prauga.assistant.context.ContextGrant
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.sdk.protocol.Protocol
import org.prauga.assistant.sdk.protocol.SignalParcel

enum class SignalVerdict {
    STORED,
    CALLER_MISMATCH,
    NOT_ENABLED,
    RATE_LIMITED,
    INVALID,
    STALE,
    TOO_SENSITIVE,
}

/** Told of every signal Veya kept, after it was kept. */
fun interface SignalFollower {
    fun follow(signal: Signal)

    companion object {
        val NONE = SignalFollower {}
    }
}

/**
 * Where every signal enters Veya, whether it came over binder or as a broadcast. The caller must
 * own the package it speaks for, the user must have turned that app on, the app must stay within
 * its rate, and the signal must be well formed and no more sensitive than the user allowed. Only
 * then is it kept, and shown when the app asked to tell the user and the user allowed it.
 */
class SignalIntake(
    private val packagesForUid: (Int) -> Array<String>?,
    private val labelFor: (String) -> String,
    private val grants: (String) -> ContextGrant,
    private val limiter: RateLimiter,
    private val log: SignalLog,
    private val mayNotify: (String) -> Boolean,
    private val notifier: SignalNotifier,
    private val retentionMillis: Long,
    private val clock: () -> Long = System::currentTimeMillis,
    private val follower: SignalFollower = SignalFollower.NONE,
) {
    fun receive(uid: Int, packageName: String, parcel: SignalParcel): SignalVerdict {
        if (packagesForUid(uid)?.contains(packageName) != true) return SignalVerdict.CALLER_MISMATCH
        val grant = grants(packageName)
        if (!grant.enabled) return SignalVerdict.NOT_ENABLED
        if (!limiter.tryAcquire(uid)) return SignalVerdict.RATE_LIMITED
        val type = parcel.type.trim()
        val itemId = parcel.itemId.trim()
        if (type.isEmpty() || type.length > Protocol.MAX_TYPE_CHARS) return SignalVerdict.INVALID
        if (itemId.isEmpty() || itemId.length > Protocol.MAX_ID_CHARS) return SignalVerdict.INVALID
        val now = clock()
        if (parcel.timestamp < now - retentionMillis) return SignalVerdict.STALE
        val sensitivity = sensitivity(parcel.sensitivity)
        if (sensitivity > grant.maxSensitivity) return SignalVerdict.TOO_SENSITIVE
        val signal =
            Signal(
                packageName = packageName,
                label = labelFor(packageName),
                type = type,
                itemId = itemId,
                timestamp = minOf(parcel.timestamp, now),
                sensitivity = sensitivity,
                title =
                    parcel.title
                        ?.replace(WHITESPACE, " ")
                        ?.trim()
                        ?.take(Protocol.MAX_SIGNAL_TITLE_CHARS)
                        ?.ifEmpty { null },
                notify = parcel.notify,
                link = AppLinks.checked(parcel.link),
            )
        log.add(signal)
        if (signal.notify && mayNotify(packageName)) notifier.show(signal)
        follower.follow(signal)
        return SignalVerdict.STORED
    }

    private fun sensitivity(code: Int): Sensitivity =
        when (code) {
            Protocol.SENSITIVITY_PUBLIC -> Sensitivity.PUBLIC
            Protocol.SENSITIVITY_PERSONAL -> Sensitivity.PERSONAL
            else -> Sensitivity.SENSITIVE
        }

    private companion object {
        val WHITESPACE = Regex("\\s+")
    }
}
