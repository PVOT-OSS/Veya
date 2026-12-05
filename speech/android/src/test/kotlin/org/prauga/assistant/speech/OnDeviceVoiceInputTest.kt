// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.speech

import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OnDeviceVoiceInputTest {
    private val recognizer = FakeRecognizer()
    private val input = OnDeviceVoiceInput(available = { true }, recognizers = { recognizer })

    @Test
    fun partialResultsArriveLiveAndTheFinalResultEndsListening() =
        runTest(UnconfinedTestDispatcher()) {
            val events = mutableListOf<VoiceEvent>()
            val job = launch { input.listen().toList(events) }
            val listener = recognizer.listener()
            listener.onPartialResults(results("what"))
            listener.onPartialResults(results("what time"))
            listener.onResults(results(" what time is it "))

            assertTrue(job.isCompleted)
            assertEquals(
                listOf(
                    VoiceEvent.Partial("what"),
                    VoiceEvent.Partial("what time"),
                    VoiceEvent.Heard("what time is it"),
                ),
                events,
            )
            assertTrue(recognizer.destroyed)
        }

    @Test
    fun asksForPartialResultsAndPrefersOffline() =
        runTest(UnconfinedTestDispatcher()) {
            val job = launch { input.listen().collect {} }
            val request = checkNotNull(recognizer.request)
            assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, request.action)
            assertTrue(request.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false))
            assertTrue(request.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false))
            job.cancel()
        }

    @Test
    fun anEmptyResultIsNothingHeard() =
        runTest(UnconfinedTestDispatcher()) {
            val events = mutableListOf<VoiceEvent>()
            launch { input.listen().toList(events) }
            recognizer.listener().onResults(results("  "))

            assertEquals(listOf(VoiceEvent.Failed(VoiceFailure.NOTHING_HEARD)), events)
        }

    @Test
    fun errorsMapToFailuresTheUserCanAct() =
        runTest(UnconfinedTestDispatcher()) {
            val cases =
                mapOf(
                    SpeechRecognizer.ERROR_NO_MATCH to VoiceFailure.NOTHING_HEARD,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT to VoiceFailure.NOTHING_HEARD,
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS to VoiceFailure.NO_PERMISSION,
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY to VoiceFailure.BUSY,
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE to VoiceFailure.LANGUAGE_MISSING,
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED to VoiceFailure.LANGUAGE_MISSING,
                    SpeechRecognizer.ERROR_AUDIO to VoiceFailure.FAILED,
                )
            cases.forEach { (code, failure) ->
                val events = mutableListOf<VoiceEvent>()
                val job = launch { input.listen().toList(events) }
                recognizer.listener().onError(code)
                assertTrue(job.isCompleted)
                assertEquals(listOf(VoiceEvent.Failed(failure)), events)
            }
        }

    @Test
    fun finishStopsTheRecognizerAndCancellingDestroysIt() =
        runTest(UnconfinedTestDispatcher()) {
            val job = launch { input.listen().collect {} }
            input.finish()
            assertTrue(recognizer.stopped)
            assertFalse(recognizer.destroyed)

            job.cancel()
            assertTrue(recognizer.destroyed)
            recognizer.stopped = false
            input.finish()
            assertFalse(recognizer.stopped)
        }

    private fun results(text: String) =
        Bundle().apply {
            putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
        }

    private class FakeRecognizer : Recognizer {
        var request: Intent? = null
        private var listener: RecognitionListener? = null
        var stopped = false
        var destroyed = false

        fun listener(): RecognitionListener = checkNotNull(listener) { "Not listening" }

        override fun start(request: Intent, listener: RecognitionListener) {
            this.request = request
            this.listener = listener
            destroyed = false
        }

        override fun stop() {
            stopped = true
        }

        override fun destroy() {
            destroyed = true
        }
    }
}
