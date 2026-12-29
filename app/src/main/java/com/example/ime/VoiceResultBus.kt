package com.example.ime

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Kênh truyền kết quả văn bản từ VoiceCaptureActivity về VKeyInputMethodService.
 */
object VoiceResultBus {
    private val _results = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val results: SharedFlow<String> = _results.asSharedFlow()

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errors: SharedFlow<String> = _errors.asSharedFlow()

    fun emitResult(text: String) {
        if (text.isNotBlank()) {
            _results.tryEmit(text.trim())
        }
    }

    fun emitError(message: String) {
        if (message.isNotBlank()) {
            _errors.tryEmit(message)
        }
    }
}
