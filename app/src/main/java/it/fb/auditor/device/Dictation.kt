// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.device

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Wrapper around the system SpeechRecognizer, offline preferred.
 * Callbacks from an old session (after cancel) are ignored.
 */
class Dictation(private val ctx: Context) {
    private var rec: SpeechRecognizer? = null
    private var session = 0

    var listening = false
        private set

    fun available(): Boolean = SpeechRecognizer.isRecognitionAvailable(ctx)

    fun start(
        languageTag: String,
        onPartialText: (String) -> Unit,
        onFinalText: (String) -> Unit,
        onFailure: (Int) -> Unit
    ) {
        val r = rec ?: SpeechRecognizer.createSpeechRecognizer(ctx).also { rec = it }
        val my = ++session
        r.setRecognitionListener(object : RecognitionListener {
            private fun first(b: Bundle?): String =
                b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

            override fun onPartialResults(partialResults: Bundle?) {
                if (my == session) onPartialText(first(partialResults))
            }

            override fun onResults(results: Bundle?) {
                if (my != session) return
                listening = false
                onFinalText(first(results))
            }

            override fun onError(error: Int) {
                if (my != session) return
                listening = false
                onFailure(error)
            }

            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
        }
        listening = true
        r.startListening(intent)
    }

    /** Stops listening; the final result still arrives through onFinalText. */
    fun stop() {
        rec?.stopListening()
    }

    /** Stops immediately, no further callbacks. */
    fun cancel() {
        session++
        rec?.cancel()
        listening = false
    }

    fun destroy() {
        session++
        rec?.destroy()
        rec = null
        listening = false
    }
}
