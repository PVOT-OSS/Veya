// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: Apache-2.0

package org.prauga.assistant.sdk

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.RemoteException
import org.prauga.assistant.sdk.protocol.ActionParcel
import org.prauga.assistant.sdk.protocol.ContextItemParcel
import org.prauga.assistant.sdk.protocol.ContextQueryParcel
import org.prauga.assistant.sdk.protocol.ContextTypeParcel
import org.prauga.assistant.sdk.protocol.IActionCallback
import org.prauga.assistant.sdk.protocol.IContextProvider
import org.prauga.assistant.sdk.protocol.Protocol

class ContextProviderService : Service() {
    private val binder =
        object : IContextProvider.Stub() {
            override fun protocolVersion(): Int = Protocol.VERSION

            override fun requestSync() {
                verifiedProvider()
            }

            override fun query(query: ContextQueryParcel?): Array<ContextItemParcel> {
                val provider = verifiedProvider() ?: return NO_ITEMS
                val request = query?.toQuery() ?: return NO_ITEMS
                val ceiling = provider.maxSensitivity
                return provider
                    .query(request)
                    .asSequence()
                    .filter { it.sensitivity <= ceiling }
                    .take(request.limit)
                    .map { it.toParcel() }
                    .toList()
                    .toTypedArray()
            }

            override fun types(): Array<String> =
                verifiedProvider()?.types?.take(Protocol.MAX_TYPES)?.map { it.id }?.toTypedArray()
                    ?: emptyArray()

            override fun describe(): Array<ContextTypeParcel> =
                verifiedProvider()
                    ?.types
                    ?.take(Protocol.MAX_TYPES)
                    ?.map { it.toParcel() }
                    ?.toTypedArray() ?: emptyArray()

            override fun maxSensitivity(): Int =
                verifiedProvider()?.maxSensitivity?.toCode() ?: Protocol.SENSITIVITY_PUBLIC

            override fun actions(): Array<ActionParcel> {
                if (!trustedCaller()) return NO_ACTIONS
                val provider = AssistantSDK.actionProvider() ?: return NO_ACTIONS
                return provider.actions
                    .take(Protocol.MAX_ACTIONS)
                    .map { it.toParcel() }
                    .toTypedArray()
            }

            override fun perform(
                actionId: String?,
                slotNames: Array<String>?,
                slotValues: Array<String>?,
                callback: IActionCallback?,
            ) {
                if (callback == null) return
                val provider = AssistantSDK.actionProvider()?.takeIf { trustedCaller() }
                val outcome =
                    if (provider == null) ActionRunner.REFUSED
                    else ActionRunner.run(provider, actionId.orEmpty(), slotNames, slotValues)
                try {
                    callback.onResult(outcome.status, outcome.text)
                } catch (e: RemoteException) {
                    return
                }
            }
        }

    override fun onBind(intent: Intent?): IBinder = binder

    private fun verifiedProvider(): ContextProvider? =
        if (trustedCaller()) AssistantSDK.provider() else null

    private fun trustedCaller(): Boolean =
        AssistantSDK.verifier(applicationContext).isTrusted(Binder.getCallingUid())

    private companion object {
        val NO_ITEMS = emptyArray<ContextItemParcel>()
        val NO_ACTIONS = emptyArray<ActionParcel>()
    }
}
