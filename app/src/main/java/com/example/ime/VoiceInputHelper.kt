package com.example.ime

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat

/**
 * Hỗ trợ nhập liệu giọng nói bằng Android SpeechRecognizer (hỗ trợ vi-VN và en-US).
 */
class VoiceInputHelper(
    private val context: Context,
    private val onStateChanged: (Boolean) -> Unit,
    private val onResultText: (String) -> Unit,
    private val onErrorMessage: (VoiceError) -> Unit,
) {
    enum class VoiceError {
        PERMISSION_DENIED,
        UNAVAILABLE,
        RECOGNITION_FAILED,
    }

    private var recognizer: SpeechRecognizer? = null
    private var isListening: Boolean = false

    fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun toggleListening(language: KeyboardLanguage) {
        if (isListening) {
            stopListening()
        } else {
            startListening(language)
        }
    }

    fun startListening(language: KeyboardLanguage) {
        if (!hasAudioPermission()) {
            onErrorMessage(VoiceError.PERMISSION_DENIED)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onErrorMessage(VoiceError.UNAVAILABLE)
            return
        }

        stopListening()
        val sr = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
            ?: run {
                onErrorMessage(VoiceError.UNAVAILABLE)
                return
            }

        sr.setRecognitionListener(
            object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    onStateChanged(true)
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    isListening = false
                    onStateChanged(false)
                }

                override fun onError(error: Int) {
                    isListening = false
                    onStateChanged(false)
                    if (error != SpeechRecognizer.ERROR_CLIENT && error != SpeechRecognizer.ERROR_NO_MATCH) {
                        onErrorMessage(VoiceError.RECOGNITION_FAILED)
                    } else if (error == SpeechRecognizer.ERROR_NO_MATCH) {
                        onErrorMessage(VoiceError.RECOGNITION_FAILED)
                    }
                    releaseRecognizer()
                }

                override fun onResults(results: Bundle?) {
                    isListening = false
                    onStateChanged(false)
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim()
                    if (!best.isNullOrEmpty()) {
                        onResultText(best)
                    }
                    releaseRecognizer()
                }

                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            },
        )

        val localeTag = when (language) {
            KeyboardLanguage.VIETNAMESE -> "vi-VN"
            KeyboardLanguage.ENGLISH -> "en-US"
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        recognizer = sr
        isListening = true
        onStateChanged(true)
        runCatching { sr.startListening(intent) }.onFailure {
            isListening = false
            onStateChanged(false)
            onErrorMessage(VoiceError.UNAVAILABLE)
            releaseRecognizer()
        }
    }

    fun stopListening() {
        if (isListening) {
            runCatching { recognizer?.stopListening() }
        }
        isListening = false
        onStateChanged(false)
        releaseRecognizer()
    }

    fun release() {
        stopListening()
    }

    private fun releaseRecognizer() {
        runCatching { recognizer?.destroy() }
        recognizer = null
    }
}
