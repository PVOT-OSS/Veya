// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.appfunctions

import android.app.appfunctions.AppFunctionException
import android.app.appfunctions.AppFunctionManager
import android.app.appfunctions.AppFunctionMetadata
import android.app.appfunctions.AppFunctionName
import android.app.appfunctions.AppFunctionSearchSpec
import android.app.appfunctions.AppFunctionState
import android.app.appfunctions.ExecuteAppFunctionRequest
import android.app.appfunctions.ExecuteAppFunctionResponse
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import androidx.annotation.RequiresApi
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * The phone's app functions through [AppFunctionManager]. Listing other apps' functions and running
 * them needs `EXECUTE_APP_FUNCTIONS`, which Android grants only to privileged apps such as Veya
 * inside Pvot OS.
 */
@RequiresApi(Build.VERSION_CODES.CINNAMON_BUN)
class PlatformAppFunctions(private val context: Context) : AppFunctions {
    private val manager: AppFunctionManager? =
        context.getSystemService(AppFunctionManager::class.java)
    private val direct = Executor { it.run() }

    override fun read(): List<DeclaredFunction> {
        val manager = manager ?: return emptyList()
        // Activity-scoped functions live only while their screen does; Veya runs global ones.
        val spec =
            AppFunctionSearchSpec.Builder()
                .setScopes(setOf(AppFunctionMetadata.SCOPE_GLOBAL))
                .build()
        val found =
            await<List<AppFunctionMetadata>> { manager.searchAppFunctions(spec, direct, it) }
                ?.filter { it.name.packageName != context.packageName }
                .orEmpty()
        if (found.isEmpty()) return emptyList()
        val enabled =
            await<List<AppFunctionState>> {
                    manager.getAppFunctionStates(found.map { it.name }, direct, it)
                }
                ?.filter { it.isEnabled }
                ?.mapTo(HashSet<AppFunctionName>()) { it.functionName } ?: return emptyList()
        val labels = HashMap<String, String>()
        return found
            .filter { it.name in enabled }
            .map { metadata ->
                val name = metadata.name
                DeclaredFunction(
                    packageName = name.packageName,
                    appLabel = labels.getOrPut(name.packageName) { label(name.packageName) },
                    id = name.functionIdentifier,
                    label = FunctionLabels.of(name.functionIdentifier),
                    description = description(metadata),
                    schema = metadata.schemaMetadata?.name,
                )
            }
    }

    override suspend fun run(function: DeclaredFunction): FunctionResult {
        val manager = manager ?: return FunctionResult.Gone
        return withTimeoutOrNull(RUN_TIMEOUT_MILLIS) { execute(manager, function) }
            ?: FunctionResult.Failed.also { Timber.d("App function %s took too long", function.id) }
    }

    private suspend fun execute(
        manager: AppFunctionManager,
        function: DeclaredFunction,
    ): FunctionResult {
        val request = ExecuteAppFunctionRequest.Builder(function.packageName, function.id).build()
        val signal = CancellationSignal()
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { signal.cancel() }
            manager.executeAppFunction(
                request,
                direct,
                signal,
                object : OutcomeReceiver<ExecuteAppFunctionResponse, AppFunctionException> {
                    override fun onResult(result: ExecuteAppFunctionResponse) {
                        val said =
                            result.resultDocument.getPropertyString(
                                ExecuteAppFunctionResponse.PROPERTY_RETURN_VALUE,
                            )
                        continuation.resume(FunctionResult.Done(said?.let(FunctionResult::tidy)))
                    }

                    override fun onError(error: AppFunctionException) {
                        Timber.d(error, "App function %s failed", function.id)
                        continuation.resume(resultOf(error.errorCode))
                    }
                },
            )
        }
    }

    private fun label(packageName: String): String =
        try {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            Timber.d(e, "App of a function not visible")
            packageName
        }

    /** Apps describe a function in a property the platform passes on but doesn't define. */
    private fun description(metadata: AppFunctionMetadata): String? =
        metadata.metadataDocument.getPropertyString(DESCRIPTION)?.takeIf { it.isNotBlank() }

    private fun <T> await(call: (OutcomeReceiver<T, Exception>) -> Unit): T? {
        val future = CompletableFuture<T>()
        call(
            object : OutcomeReceiver<T, Exception> {
                override fun onResult(result: T) {
                    future.complete(result)
                }

                override fun onError(error: Exception) {
                    future.completeExceptionally(error)
                }
            },
        )
        return try {
            future.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        } catch (e: ExecutionException) {
            Timber.d(e, "App functions unreadable")
            null
        } catch (e: TimeoutException) {
            Timber.d(e, "App functions took too long")
            null
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            Timber.d(e, "Reading app functions interrupted")
            null
        }
    }

    companion object {
        private const val DESCRIPTION = "description"
        private const val TIMEOUT_MILLIS = 2_000L
        private const val RUN_TIMEOUT_MILLIS = 10_000L

        fun resultOf(code: Int): FunctionResult =
            when (code) {
                AppFunctionException.ERROR_INVALID_ARGUMENT -> FunctionResult.NeedsMore
                AppFunctionException.ERROR_DENIED,
                AppFunctionException.ERROR_ENTERPRISE_POLICY_DISALLOWED -> FunctionResult.Refused
                AppFunctionException.ERROR_DISABLED,
                AppFunctionException.ERROR_FUNCTION_NOT_FOUND -> FunctionResult.Gone
                else -> FunctionResult.Failed
            }
    }
}
