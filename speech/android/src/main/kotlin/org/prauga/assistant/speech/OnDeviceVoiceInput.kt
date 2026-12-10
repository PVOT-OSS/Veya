// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.speech

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import timber.log.Timber

/**
 * The phone's own on-device speech recognizer (Android 12 and later). Never falls back to a
 * recognizer that may use the network: without an on-device one, [isAvailable] is false.
 */
class OnDeviceVoiceInput
internal constructor(
    private val available: () -> Boolean,
    private val recognizers: () -> Recognizer,
) : VoiceInput {
    constructor(
        context: Context,
    ) : this(
        available = {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        },
        recognizers = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SystemRecognizer(SpeechRecognizer.createOnDeviceSpeechRecognizer(context))
            } else {
                error("On-device recognition needs Android 12")
            }
        },
    )

    private var current: Recognizer? = null

    override val isAvailable: Boolean
        get() = available()

    override fun listen(): Flow<VoiceEvent> = callbackFlow {
        val recognizer = recognizers()
        current = recognizer
        recognizer.start(
            request(),
            object : RecognitionListener {
                override fun onPartialResults(partialResults: Bundle?) {
                    best(partialResults)?.let { trySend(VoiceEvent.Partial(it)) }
                }

                override fun onResults(results: Bundle?) {
                    val text = best(results)
                    trySend(
                        if (text == null) VoiceEvent.Failed(VoiceFailure.NOTHING_HEARD)
                        else VoiceEvent.Heard(text),
                    )
                    close()
                }

                override fun onError(error: Int) {
                    Timber.i("On-device speech recognition ended with error %d", error)
                    trySend(VoiceEvent.Failed(failure(error)))
                    close()
                }

                override fun onReadyForSpeech(params: Bundle?) = Unit

                override fun onBeginningOfSpeech() = Unit

                override fun onRmsChanged(rmsdB: Float) {
                    trySend(VoiceEvent.Level(level(rmsdB)))
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() = Unit

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            },
        )
        awaitClose {
            if (current === recognizer) current = null
            recognizer.destroy()
        }
    }

    override fun finish() {
        current?.stop()
    }

    /** Recognizers report roughly -2 dB in a quiet room and 10 dB for clear speech. */
    private fun level(rmsdB: Float): Float =
        ((rmsdB - QUIET_DB) / (LOUD_DB - QUIET_DB)).coerceIn(0f, 1f)

    private fun request(): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)

    private fun best(results: Bundle?): String? =
        results
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    private fun failure(error: Int): VoiceFailure =
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> VoiceFailure.NOTHING_HEARD
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> VoiceFailure.NO_PERMISSION
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> VoiceFailure.BUSY
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> VoiceFailure.LANGUAGE_MISSING
            else -> VoiceFailure.FAILED
        }

    private companion object {
        const val QUIET_DB = -2f
        const val LOUD_DB = 10f
    }
}
