package com.example.ime

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat

/**
 * Bộ nhập giọng nói hỗ trợ tốt tiếng Việt (vi-VN) và tiếng Anh (en-US):
 * - Ưu tiên RecognitionService của Google (TTS / Google App) khi có sẵn
 * - Hỗ trợ kết quả tạm thời (partial results) hiển thị trực tiếp khi đang nói
 * - Tự động báo lỗi rõ ràng hoặc kích hoạt fallback hộp thoại giọng nói hệ thống nếu thiếu gói ngôn ngữ
 */
class VoiceInputHelper(
    private val context: Context,
    private val onStateChanged: (Boolean) -> Unit,
    private val onPartialText: (String) -> Unit = {},
    private val onResultText: (String) -> Unit,
    private val onErrorMessage: (VoiceError) -> Unit,
    private val onFallbackToSystemDialog: (String) -> Unit = {},
) {
    enum class VoiceError {
        PERMISSION_DENIED,
        UNAVAILABLE,
        NETWORK,
        AUDIO,
        NO_MATCH,
        LANGUAGE_FALLBACK,
    }

    private var recognizer: SpeechRecognizer? = null
    private var isListening: Boolean = false
    private var lastPartial: String = ""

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
        val localeTag = when (language) {
            KeyboardLanguage.VIETNAMESE -> "vi-VN"
            KeyboardLanguage.ENGLISH -> "en-US"
        }

        if (!hasAudioPermission()) {
            onErrorMessage(VoiceError.PERMISSION_DENIED)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onFallbackToSystemDialog(localeTag)
            return
        }

        stopListening()
        lastPartial = ""

        val preferredComponent = findPreferredRecognitionComponent(context)
        val sr = runCatching {
            if (preferredComponent != null) {
                SpeechRecognizer.createSpeechRecognizer(context, preferredComponent)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        }.getOrElse {
            runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        }

        if (sr == null) {
            onFallbackToSystemDialog(localeTag)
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
                    val rescuedPartial = lastPartial.trim()
                    lastPartial = ""
                    releaseRecognizer()

                    if (rescuedPartial.isNotEmpty() && error == SpeechRecognizer.ERROR_NO_MATCH) {
                        onResultText(rescuedPartial)
                        return
                    }

                    when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                            onErrorMessage(VoiceError.PERMISSION_DENIED)
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                        -> onErrorMessage(VoiceError.NETWORK)
                        SpeechRecognizer.ERROR_AUDIO ->
                            onErrorMessage(VoiceError.AUDIO)
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                        SpeechRecognizer.ERROR_CLIENT,
                        -> {
                            onErrorMessage(VoiceError.LANGUAGE_FALLBACK)
                            onFallbackToSystemDialog(localeTag)
                        }
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        -> onErrorMessage(VoiceError.NO_MATCH)
                        else -> onFallbackToSystemDialog(localeTag)
                    }
                }

                override fun onResults(results: Bundle?) {
                    isListening = false
                    onStateChanged(false)
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty().ifEmpty { lastPartial.trim() }
                    lastPartial = ""
                    if (best.isNotEmpty()) {
                        onResultText(best)
                    } else {
                        onErrorMessage(VoiceError.NO_MATCH)
                    }
                    releaseRecognizer()
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                    if (!partial.isNullOrEmpty()) {
                        lastPartial = partial
                        onPartialText(partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            },
        )

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        }

        recognizer = sr
        isListening = true
        onStateChanged(true)
        runCatching { sr.startListening(intent) }.onFailure {
            isListening = false
            onStateChanged(false)
            releaseRecognizer()
            onFallbackToSystemDialog(localeTag)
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

    private fun findPreferredRecognitionComponent(context: Context): ComponentName? {
        val services = runCatching {
            context.packageManager.queryIntentServices(
                Intent(RecognitionService.SERVICE_INTERFACE),
                0,
            )
        }.getOrNull().orEmpty()

        val preferredPackages = listOf(
            "com.google.android.tts",
            "com.google.android.googlequicksearchbox",
            "com.google.android.as",
        )
        for (pkg in preferredPackages) {
            val match = services.firstOrNull { it.serviceInfo?.packageName == pkg }
            if (match != null) {
                return ComponentName(match.serviceInfo.packageName, match.serviceInfo.name)
            }
        }
        return null
    }
}
