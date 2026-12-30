package com.example.ime

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat

/**
 * Bộ nhập giọng nói liên tục cho tiếng Việt (vi-VN) và tiếng Anh (en-US):
 * - Ấn micro lần 1 để bắt đầu nghe liên tục (tự khởi động lại giữa các câu)
 * - Trả mức âm lượng (audioLevel 0f..1f) để vẽ sóng âm thanh theo thời gian thực
 * - Trả kết quả tạm thời và kết quả chốt để viết trực tiếp ngay vào ô nhập chữ
 * - Ấn micro lần 2 để chốt đoạn cuối và tắt micro
 */
class VoiceInputHelper(
    private val context: Context,
    private val onStateChanged: (Boolean) -> Unit,
    private val onAudioLevel: (Float) -> Unit = {},
    private val onSessionStarted: () -> Unit = {},
    private val onPartialText: (String) -> Unit = {},
    private val onResultText: (String) -> Unit,
    private val onSessionEnded: () -> Unit = {},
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

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var sessionActive: Boolean = false
    private var recognizerActive: Boolean = false
    private var activeLanguage: KeyboardLanguage = KeyboardLanguage.VIETNAMESE
    private var lastPartial: String = ""
    private var restartRunnable: Runnable? = null
    private var consecutiveBusyOrClientErrors: Int = 0
    private var smoothedLevel: Float = 0f

    fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun toggleListening(language: KeyboardLanguage) {
        if (sessionActive) {
            stopListening()
        } else {
            startListening(language)
        }
    }

    fun startListening(language: KeyboardLanguage) {
        val localeTag = localeTagFor(language)

        if (!hasAudioPermission()) {
            onErrorMessage(VoiceError.PERMISSION_DENIED)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onFallbackToSystemDialog(localeTag)
            return
        }

        cancelPendingRestart()
        releaseRecognizer()

        activeLanguage = language
        sessionActive = true
        lastPartial = ""
        consecutiveBusyOrClientErrors = 0
        smoothedLevel = 0f

        onSessionStarted()
        onStateChanged(true)
        onAudioLevel(0.08f)

        startSingleRecognitionPass()
    }

    fun stopListening() {
        cancelPendingRestart()
        val wasSessionActive = sessionActive
        val rescuedPartial = lastPartial.trim()
        lastPartial = ""
        sessionActive = false

        if (recognizerActive) {
            runCatching { recognizer?.cancel() }
        }
        recognizerActive = false
        releaseRecognizer()

        smoothedLevel = 0f
        onAudioLevel(0f)

        if (wasSessionActive) {
            if (rescuedPartial.isNotEmpty()) {
                onResultText(rescuedPartial)
            }
            onSessionEnded()
        }
        onStateChanged(false)
    }

    fun release() {
        cancelPendingRestart()
        sessionActive = false
        recognizerActive = false
        lastPartial = ""
        releaseRecognizer()
        smoothedLevel = 0f
        onAudioLevel(0f)
        onStateChanged(false)
    }

    private fun startSingleRecognitionPass() {
        if (!sessionActive) return
        val localeTag = localeTagFor(activeLanguage)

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
            finishSessionWithError(null)
            onFallbackToSystemDialog(localeTag)
            return
        }

        sr.setRecognitionListener(
            object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (!sessionActive) return
                    recognizerActive = true
                    consecutiveBusyOrClientErrors = 0
                }

                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {
                    if (!sessionActive) return
                    // SpeechRecognizer typically reports -2f dB (silence) to ~10f dB (loud voice)
                    val normalized = ((rmsdB + 2f) / 11f).coerceIn(0f, 1f)
                    smoothedLevel = smoothedLevel * 0.35f + normalized * 0.65f
                    onAudioLevel(smoothedLevel)
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    recognizerActive = false
                    if (sessionActive) {
                        onAudioLevel(0.06f)
                    }
                }

                override fun onError(error: Int) {
                    recognizerActive = false
                    releaseRecognizer()

                    if (!sessionActive) {
                        return
                    }

                    val rescuedPartial = lastPartial.trim()
                    lastPartial = ""
                    if (rescuedPartial.isNotEmpty() &&
                        (error == SpeechRecognizer.ERROR_NO_MATCH ||
                            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    ) {
                        onResultText(rescuedPartial)
                    }

                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        -> {
                            // Keep listening continuously until the user taps the mic again
                            scheduleRestart(delayMs = 180L)
                        }
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                        SpeechRecognizer.ERROR_CLIENT,
                        -> {
                            consecutiveBusyOrClientErrors++
                            if (consecutiveBusyOrClientErrors <= 4) {
                                scheduleRestart(delayMs = 350L)
                            } else {
                                finishSessionWithError(VoiceError.LANGUAGE_FALLBACK)
                                onFallbackToSystemDialog(localeTag)
                            }
                        }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            finishSessionWithError(VoiceError.PERMISSION_DENIED)
                        }
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                        -> {
                            finishSessionWithError(VoiceError.NETWORK)
                        }
                        SpeechRecognizer.ERROR_AUDIO -> {
                            finishSessionWithError(VoiceError.AUDIO)
                        }
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                        -> {
                            finishSessionWithError(VoiceError.LANGUAGE_FALLBACK)
                            onFallbackToSystemDialog(localeTag)
                        }
                        else -> {
                            scheduleRestart(delayMs = 300L)
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    recognizerActive = false
                    releaseRecognizer()

                    if (!sessionActive) return

                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty().ifEmpty { lastPartial.trim() }
                    lastPartial = ""
                    if (best.isNotEmpty()) {
                        onResultText(best)
                    }
                    // Continue listening for subsequent sentences until user stops the mic
                    scheduleRestart(delayMs = 150L)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    if (!sessionActive) return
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
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
        }

        recognizer = sr
        recognizerActive = true
        runCatching { sr.startListening(intent) }.onFailure {
            recognizerActive = false
            releaseRecognizer()
            finishSessionWithError(null)
            onFallbackToSystemDialog(localeTag)
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        cancelPendingRestart()
        if (!sessionActive) return
        val runnable = Runnable {
            restartRunnable = null
            if (sessionActive) {
                startSingleRecognitionPass()
            }
        }
        restartRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelPendingRestart() {
        restartRunnable?.let { mainHandler.removeCallbacks(it) }
        restartRunnable = null
    }

    private fun finishSessionWithError(error: VoiceError?) {
        cancelPendingRestart()
        sessionActive = false
        recognizerActive = false
        lastPartial = ""
        releaseRecognizer()
        smoothedLevel = 0f
        onAudioLevel(0f)
        onSessionEnded()
        onStateChanged(false)
        if (error != null) {
            onErrorMessage(error)
        }
    }

    private fun localeTagFor(language: KeyboardLanguage): String {
        return when (language) {
            KeyboardLanguage.VIETNAMESE -> "vi-VN"
            KeyboardLanguage.ENGLISH -> "en-US"
        }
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
