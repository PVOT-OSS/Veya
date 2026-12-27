// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.Process
import androidx.core.content.IntentCompat
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.ConcurrentHashMap
import org.prauga.assistant.sdk.protocol.ISignalSink
import org.prauga.assistant.sdk.protocol.Protocol
import org.prauga.assistant.sdk.protocol.SignalParcel
import timber.log.Timber

/**
 * Takes signals apps broadcast while no binder connection is open. The sender is the creator of the
 * PendingIntent token in the broadcast, which Android records and the sender cannot forge; on
 * Android 14 and later the sending UID, when the sender shares it, must be the same.
 */
class SignalReceiver : BroadcastReceiver() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun signalIntake(): SignalIntake
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Protocol.ACTION_SIGNAL) return
        val sender = sender(intent) ?: return
        val intake =
            EntryPointAccessors.fromApplication(context, Dependencies::class.java).signalIntake()
        val verdict = intake.receive(sender.uid, sender.packageName, intent.toSignal())
        Timber.d("Signal from %s: %s", sender.packageName, verdict)
    }

    private class Sender(val uid: Int, val packageName: String)

    private fun sender(intent: Intent): Sender? {
        val token =
            try {
                IntentCompat.getParcelableExtra(
                    intent,
                    Protocol.EXTRA_SENDER,
                    PendingIntent::class.java,
                )
            } catch (e: RuntimeException) {
                Timber.d(e, "Signal broadcast Veya can't read")
                null
            } ?: return null
        val uid = token.creatorUid
        val packageName = token.creatorPackage ?: return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val sentFrom = sentFromUid
            if (sentFrom != Process.INVALID_UID && sentFrom != uid) return null
        }
        return Sender(uid, packageName)
    }

    private fun Intent.toSignal(): SignalParcel =
        SignalParcel(
            type = getStringExtra(Protocol.EXTRA_SIGNAL_TYPE).orEmpty(),
            itemId = getStringExtra(Protocol.EXTRA_SIGNAL_ITEM_ID).orEmpty(),
            timestamp = getLongExtra(Protocol.EXTRA_SIGNAL_TIMESTAMP, 0L),
            sensitivity =
                getIntExtra(Protocol.EXTRA_SIGNAL_SENSITIVITY, Protocol.SENSITIVITY_SENSITIVE),
            title = getStringExtra(Protocol.EXTRA_SIGNAL_TITLE),
            notify = getBooleanExtra(Protocol.EXTRA_SIGNAL_NOTIFY, false),
            link = getStringExtra(Protocol.EXTRA_SIGNAL_LINK),
        )
}

fun interface SignalSinks {
    fun sinkFor(packageName: String): ISignalSink
}

/**
 * One signal sink per app, handed to it while Veya is bound. A sink speaks only for the app it was
 * made for, and the caller's UID must own that app.
 */
class IntakeSignalSinks(private val intake: SignalIntake) : SignalSinks {
    private val sinks = ConcurrentHashMap<String, ISignalSink>()

    override fun sinkFor(packageName: String): ISignalSink =
        sinks.getOrPut(packageName) {
            object : ISignalSink.Stub() {
                override fun signal(signal: SignalParcel?) {
                    if (signal == null) return
                    intake.receive(Binder.getCallingUid(), packageName, signal)
                }
            }
        }
}
