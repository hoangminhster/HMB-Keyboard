package com.example.ime

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import com.example.R

/**
 * Activity trong suốt dùng làm phương án dự phòng gọi hộp thoại giọng nói hệ thống
 * khi SpeechRecognizer nền trong IME không hỗ trợ hoặc từ chối ngôn ngữ tiếng Việt (vi-VN).
 */
class VoiceCaptureActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val langCode = intent?.getStringExtra(EXTRA_LANGUAGE_TAG) ?: "vi-VN"
        val prompt = if (langCode.startsWith("vi")) {
            getString(R.string.label_listening_vi)
        } else {
            getString(R.string.label_listening_en)
        }

        val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langCode)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langCode)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        val launched = runCatching {
            @Suppress("DEPRECATION")
            startActivityForResult(speechIntent, REQ_VOICE)
            true
        }.getOrDefault(false)

        if (!launched) {
            VoiceResultBus.emitError(getString(R.string.msg_voice_unavailable))
            finish()
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_VOICE && resultCode == RESULT_OK) {
            val matches = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val text = matches?.firstOrNull()?.trim()
            if (!text.isNullOrEmpty()) {
                VoiceResultBus.emitResult(text)
            }
        }
        finish()
        overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_LANGUAGE_TAG = "extra_language_tag"
        private const val REQ_VOICE = 7021
    }
}
