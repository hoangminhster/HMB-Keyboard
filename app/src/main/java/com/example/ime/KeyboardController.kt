package com.example.ime

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class CursorPreviewState(
    val textBefore: String,
    val textAfter: String,
    val cursorPos: Int,
    val totalLength: Int,
    val lastDirection: CursorDirection? = null,
)

/**
 * Cầu nối trừu tượng cho thao tác nhập/xóa/di chuyển con trỏ văn bản, dùng chung cho:
 * 1) Android InputConnection trong VKeyInputMethodService
 * 2) Ô gõ thử tương tác trong PlaygroundScreen
 */
interface TextOutputBridge {
    fun getTextBeforeCursor(maxChars: Int = 500): String
    fun replaceBeforeCursor(deleteCount: Int, newText: String)
    fun commitText(text: String)
    fun deleteBackward()
    fun performEnter()
    fun replaceEntireSessionText(previousText: String, targetText: String)
    fun getCursorPreview(direction: CursorDirection? = null): CursorPreviewState? = null
    fun moveCursor(direction: CursorDirection): CursorPreviewState? = null
    fun getSelectionEnd(): Int? = null
    fun setSelectionRange(start: Int, end: Int) {}
}

data class KeyboardUiState(
    val language: KeyboardLanguage = KeyboardLanguage.VIETNAMESE,
    val page: KeyboardPage = KeyboardPage.LETTERS,
    val activePanel: KeyboardPanel = KeyboardPanel.KEYS,
    val shiftState: ShiftState = ShiftState.ONCE,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val composingWord: String = "",
    val suggestions: List<String> = emptyList(),
    val isListening: Boolean = false,
    val audioLevel: Float = 0f,
    val statusBanner: String? = null,
    val cursorPreview: CursorPreviewState? = null,
)

class KeyboardController(
    private val bridge: TextOutputBridge,
    private val settingsProvider: () -> KeyboardSettings,
) {
    private val history = TypingHistory()
    private var telexMeta = TelexMeta()
    private var lastSpaceTimestampMs: Long = 0L
    private var lastShiftTapTimestampMs: Long = 0L

    private var trackedText: String = ""
    private var swipeDeleteAnchorEnd: Int? = null
    private var swipeDeleteSnapshotText: String? = null
    private var swipeDeleteLastCharCount: Int = 0

    // Live continuous voice dictation tracking (raw while mic is ON; formatted once mic stops)
    private var voiceLiveLength: Int = 0
    private var voiceSessionInsertedLength: Int = 0
    private var voiceSessionBaseText: String = ""
    private var voiceSessionRawSegments = mutableListOf<String>()
    private var voiceCurrentPartialRaw: String = ""
    private var voiceSessionBaseSnapshot: HistorySnapshot? = null
    private var voiceSessionWroteAnyText: Boolean = false

    val isSwipeDeleting: Boolean
        get() = swipeDeleteAnchorEnd != null

    private val _uiState = MutableStateFlow(
        KeyboardUiState(language = settingsProvider().defaultLanguage),
    )
    val uiState: StateFlow<KeyboardUiState> = _uiState.asStateFlow()

    fun syncWithEditorStart(defaultLanguage: KeyboardLanguage) {
        history.clear()
        telexMeta = TelexMeta()
        clearSwipeDeleteState()
        trackedText = bridge.getTextBeforeCursor(500)
        val shouldCapitalize = isStartOfSentence(trackedText)
        val composing = extractTrailingWord(trackedText)
        _uiState.value = KeyboardUiState(
            language = defaultLanguage,
            page = KeyboardPage.LETTERS,
            activePanel = KeyboardPanel.KEYS,
            shiftState = if (shouldCapitalize) ShiftState.ONCE else ShiftState.OFF,
            canUndo = false,
            canRedo = false,
            composingWord = composing,
            suggestions = computeSuggestions(defaultLanguage, trackedText, composing),
        )
    }

    fun syncTrackedTextFromExternal(text: String) {
        if (text != trackedText) {
            trackedText = text
            telexMeta = TelexMeta()
            val composing = extractTrailingWord(text)
            _uiState.update {
                it.copy(
                    composingWord = composing,
                    suggestions = computeSuggestions(it.language, text, composing),
                    shiftState = if (it.shiftState == ShiftState.CAPS_LOCK) {
                        ShiftState.CAPS_LOCK
                    } else if (isStartOfSentence(text)) {
                        ShiftState.ONCE
                    } else {
                        ShiftState.OFF
                    },
                )
            }
        }
    }

    fun onKeyChar(rawChar: String) {
        if (rawChar.isEmpty()) return
        val settings = settingsProvider()
        val state = _uiState.value

        val isLetter = rawChar.length == 1 && rawChar[0].isLetter()
        val outputStr = if (isLetter && state.shiftState != ShiftState.OFF) {
            rawChar.uppercase()
        } else {
            rawChar
        }

        val beforeSnapshot = HistorySnapshot(trackedText, telexMeta)

        if (isLetter && state.language == KeyboardLanguage.VIETNAMESE) {
            val currentWord = extractTrailingWord(trackedText)
            val result = TelexEngine.processKey(
                word = currentWord,
                inputChar = outputStr[0],
                standaloneWToU = settings.standaloneWToU,
                escapedKeys = telexMeta.escapedKeys,
            )
            val nextText = trackedText.dropLast(currentWord.length) + result.newWord
            bridge.replaceBeforeCursor(currentWord.length, result.newWord)
            trackedText = nextText
            telexMeta = result.rawMeta
            history.recordChange(beforeSnapshot, HistorySnapshot(trackedText, telexMeta))
        } else {
            bridge.commitText(outputStr)
            trackedText += outputStr
            if (!isLetter) {
                telexMeta = TelexMeta()
            }
            history.recordChange(beforeSnapshot, HistorySnapshot(trackedText, telexMeta))
        }

        val nextShift = when {
            state.shiftState == ShiftState.CAPS_LOCK -> ShiftState.CAPS_LOCK
            isLetter && state.shiftState == ShiftState.ONCE -> ShiftState.OFF
            !isLetter && isStartOfSentence(trackedText) -> ShiftState.ONCE
            else -> ShiftState.OFF
        }

        val composing = extractTrailingWord(trackedText)
        _uiState.update {
            it.copy(
                shiftState = nextShift,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                composingWord = composing,
                suggestions = computeSuggestions(it.language, trackedText, composing),
                statusBanner = null,
            )
        }
    }

    fun onInsertRawText(text: String, appendSpaceIfWord: Boolean = false) {
        if (text.isEmpty()) return
        val beforeSnapshot = HistorySnapshot(trackedText, telexMeta)
        val payload = if (appendSpaceIfWord &&
            trackedText.isNotEmpty() &&
            !trackedText.last().isWhitespace() &&
            !text.first().isWhitespace()
        ) {
            " $text"
        } else {
            text
        }
        bridge.commitText(payload)
        trackedText += payload
        telexMeta = TelexMeta()
        history.recordChange(beforeSnapshot, HistorySnapshot(trackedText, telexMeta))

        val composing = extractTrailingWord(trackedText)
        _uiState.update {
            it.copy(
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                composingWord = composing,
                suggestions = computeSuggestions(it.language, trackedText, composing),
                statusBanner = null,
            )
        }
    }

    fun onAcceptSuggestion(suggestion: String) {
        if (suggestion.isBlank()) return
        val beforeSnapshot = HistorySnapshot(trackedText, telexMeta)
        val currentWord = extractTrailingWord(trackedText)
        val replacement = "$suggestion "

        if (currentWord.isNotEmpty()) {
            bridge.replaceBeforeCursor(currentWord.length, replacement)
            trackedText = trackedText.dropLast(currentWord.length) + replacement
        } else {
            val needsLeadingSpace = trackedText.isNotEmpty() && !trackedText.last().isWhitespace()
            val insert = if (needsLeadingSpace) " $replacement" else replacement
            bridge.commitText(insert)
            trackedText += insert
        }

        telexMeta = TelexMeta()
        history.recordChange(beforeSnapshot, HistorySnapshot(trackedText, telexMeta))

        val nextShift = if (_uiState.value.shiftState == ShiftState.CAPS_LOCK) {
            ShiftState.CAPS_LOCK
        } else {
            ShiftState.OFF
        }

        _uiState.update {
            it.copy(
                shiftState = nextShift,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                composingWord = "",
                suggestions = computeSuggestions(it.language, trackedText, ""),
            )
        }
    }

    fun onSpace() {
        val settings = settingsProvider()
        val now = System.currentTimeMillis()
        val beforeSnapshot = HistorySnapshot(trackedText, telexMeta)

        val shouldInsertPeriod = settings.doubleSpacePeriod &&
            (now - lastSpaceTimestampMs in 1..450L) &&
            trackedText.endsWith(" ") &&
            trackedText.length >= 2 &&
            trackedText[trackedText.length - 2].isLetterOrDigit()

        if (shouldInsertPeriod) {
            bridge.replaceBeforeCursor(1, ". ")
            trackedText = trackedText.dropLast(1) + ". "
            lastSpaceTimestampMs = 0L
        } else {
            bridge.commitText(" ")
            trackedText += " "
            lastSpaceTimestampMs = now
        }

        telexMeta = TelexMeta()
        history.recordChange(beforeSnapshot, HistorySnapshot(trackedText, telexMeta))

        val nextShift = when {
            _uiState.value.shiftState == ShiftState.CAPS_LOCK -> ShiftState.CAPS_LOCK
            isStartOfSentence(trackedText) -> ShiftState.ONCE
            else -> ShiftState.OFF
        }

        _uiState.update {
            it.copy(
                page = KeyboardPage.LETTERS,
                shiftState = nextShift,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                composingWord = "",
                suggestions = computeSuggestions(it.language, trackedText, ""),
            )
        }
    }

    fun onBackspace() {
        if (trackedText.isEmpty()) {
            bridge.deleteBackward()
            return
        }
        val beforeSnapshot = HistorySnapshot(trackedText, telexMeta)
        bridge.deleteBackward()
        trackedText = trackedText.dropLast(1)
        telexMeta = TelexMeta()
        history.recordChange(beforeSnapshot, HistorySnapshot(trackedText, telexMeta))

        val nextShift = when {
            _uiState.value.shiftState == ShiftState.CAPS_LOCK -> ShiftState.CAPS_LOCK
            isStartOfSentence(trackedText) -> ShiftState.ONCE
            else -> ShiftState.OFF
        }

        val composing = extractTrailingWord(trackedText)
        _uiState.update {
            it.copy(
                shiftState = nextShift,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                composingWord = composing,
                suggestions = computeSuggestions(it.language, trackedText, composing),
            )
        }
    }

    fun onPreviewDeleteWords(wordCount: Int) {
        if (wordCount <= 0) {
            val anchor = swipeDeleteAnchorEnd
            if (anchor != null) {
                bridge.setSelectionRange(anchor, anchor)
            }
            clearSwipeDeleteState()
            return
        }

        if (swipeDeleteAnchorEnd == null) {
            swipeDeleteAnchorEnd = bridge.getSelectionEnd()
            swipeDeleteSnapshotText = trackedText.ifEmpty { bridge.getTextBeforeCursor(500) }
        }
        val source = swipeDeleteSnapshotText.orEmpty()
        if (source.isEmpty()) {
            swipeDeleteLastCharCount = 0
            return
        }

        val deleteCount = calculateCharsForWordDeletion(source, wordCount)
        swipeDeleteLastCharCount = deleteCount
        val anchor = swipeDeleteAnchorEnd
        if (anchor != null && deleteCount > 0) {
            val start = (anchor - deleteCount).coerceAtLeast(0)
            bridge.setSelectionRange(start, anchor)
        }
    }

    fun onDeleteWords(wordCount: Int) {
        if (wordCount <= 0) {
            onPreviewDeleteWords(0)
            return
        }
        val source = swipeDeleteSnapshotText ?: trackedText.ifEmpty { bridge.getTextBeforeCursor(500) }
        val deleteCount = swipeDeleteLastCharCount.takeIf { it > 0 }
            ?: calculateCharsForWordDeletion(source, wordCount)
        clearSwipeDeleteState()

        if (source.isEmpty() || deleteCount <= 0) return

        val beforeSnapshot = HistorySnapshot(source, telexMeta)
        bridge.replaceBeforeCursor(deleteCount, "")
        trackedText = source.dropLast(deleteCount)
        telexMeta = TelexMeta()
        history.recordChange(beforeSnapshot, HistorySnapshot(trackedText, telexMeta))

        val composing = extractTrailingWord(trackedText)
        _uiState.update {
            it.copy(
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                composingWord = composing,
                suggestions = computeSuggestions(it.language, trackedText, composing),
                shiftState = if (it.shiftState == ShiftState.CAPS_LOCK) {
                    ShiftState.CAPS_LOCK
                } else if (isStartOfSentence(trackedText)) {
                    ShiftState.ONCE
                } else {
                    ShiftState.OFF
                },
            )
        }
    }

    private fun clearSwipeDeleteState() {
        swipeDeleteAnchorEnd = null
        swipeDeleteSnapshotText = null
        swipeDeleteLastCharCount = 0
    }

    fun calculateCharsForWordDeletion(text: String, wordCount: Int): Int {
        var idx = text.length
        var remaining = wordCount
        while (remaining > 0 && idx > 0) {
            while (idx > 0 && text[idx - 1].isWhitespace()) {
                idx--
            }
            if (idx == 0) break
            val isWordChar = text[idx - 1].isLetterOrDigit()
            while (idx > 0 && !text[idx - 1].isWhitespace() &&
                text[idx - 1].isLetterOrDigit() == isWordChar
            ) {
                idx--
            }
            remaining--
        }
        return text.length - idx
    }

    fun onCursorModeStart() {
        val preview = bridge.getCursorPreview(null)
        _uiState.update { it.copy(cursorPreview = preview) }
    }

    fun onMoveCursor(direction: CursorDirection) {
        telexMeta = TelexMeta()
        val preview = bridge.moveCursor(direction) ?: bridge.getCursorPreview(direction)
        val refreshed = bridge.getTextBeforeCursor(500)
        if (refreshed != trackedText) {
            trackedText = refreshed
        }
        val composing = extractTrailingWord(trackedText)
        _uiState.update {
            it.copy(
                composingWord = composing,
                suggestions = computeSuggestions(it.language, trackedText, composing),
                cursorPreview = preview,
            )
        }
    }

    fun onCursorModeEnd() {
        _uiState.update { it.copy(cursorPreview = null) }
    }

    fun onEnter() {
        val beforeSnapshot = HistorySnapshot(trackedText, telexMeta)
        bridge.performEnter()
        trackedText += "\n"
        telexMeta = TelexMeta()
        history.recordChange(beforeSnapshot, HistorySnapshot(trackedText, telexMeta))

        _uiState.update {
            it.copy(
                shiftState = if (it.shiftState == ShiftState.CAPS_LOCK) ShiftState.CAPS_LOCK else ShiftState.ONCE,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                composingWord = "",
                suggestions = computeSuggestions(it.language, trackedText, ""),
            )
        }
    }

    fun onShift() {
        val now = System.currentTimeMillis()
        val current = _uiState.value.shiftState
        val next = when (current) {
            ShiftState.OFF -> ShiftState.ONCE
            ShiftState.ONCE -> if (now - lastShiftTapTimestampMs < 400L) ShiftState.CAPS_LOCK else ShiftState.OFF
            ShiftState.CAPS_LOCK -> ShiftState.OFF
        }
        lastShiftTapTimestampMs = now
        _uiState.update { it.copy(shiftState = next) }
    }

    fun onTogglePage(target: KeyboardPage) {
        _uiState.update { it.copy(page = target, activePanel = KeyboardPanel.KEYS) }
    }

    fun onSetPanel(panel: KeyboardPanel) {
        _uiState.update { it.copy(activePanel = panel) }
    }

    fun onToggleLanguage() {
        val nextLang = when (_uiState.value.language) {
            KeyboardLanguage.VIETNAMESE -> KeyboardLanguage.ENGLISH
            KeyboardLanguage.ENGLISH -> KeyboardLanguage.VIETNAMESE
        }
        telexMeta = TelexMeta()
        val composing = extractTrailingWord(trackedText)
        _uiState.update {
            it.copy(
                language = nextLang,
                page = KeyboardPage.LETTERS,
                suggestions = computeSuggestions(nextLang, trackedText, composing),
            )
        }
    }

    fun onSetListening(listening: Boolean) {
        _uiState.update {
            it.copy(
                isListening = listening,
                audioLevel = if (listening) it.audioLevel else 0f,
                statusBanner = if (listening) null else it.statusBanner,
            )
        }
    }

    fun onSetAudioLevel(level: Float) {
        _uiState.update {
            it.copy(audioLevel = level.coerceIn(0f, 1f))
        }
    }

    fun onStartVoiceSession() {
        voiceLiveLength = 0
        voiceSessionInsertedLength = 0
        voiceSessionBaseText = trackedText
        voiceSessionRawSegments.clear()
        voiceCurrentPartialRaw = ""
        voiceSessionWroteAnyText = false
        voiceSessionBaseSnapshot = HistorySnapshot(trackedText, telexMeta)
        telexMeta = TelexMeta()
        _uiState.update { it.copy(statusBanner = null, composingWord = "") }
    }

    fun onVoicePartialText(rawSegment: String) {
        val cleaned = rawSegment.trim()
        if (cleaned.isEmpty()) return
        val baseText = if (voiceLiveLength in 1..trackedText.length) {
            trackedText.dropLast(voiceLiveLength)
        } else {
            trackedText
        }
        val needsLeadingSpace = baseText.isNotEmpty() && !baseText.last().isWhitespace()
        val rawInsert = if (needsLeadingSpace) " $cleaned" else cleaned
        bridge.replaceBeforeCursor(voiceLiveLength, rawInsert)
        trackedText = baseText + rawInsert
        voiceSessionInsertedLength = (voiceSessionInsertedLength - voiceLiveLength + rawInsert.length).coerceAtLeast(0)
        voiceLiveLength = rawInsert.length
        voiceCurrentPartialRaw = cleaned
        voiceSessionWroteAnyText = true
        telexMeta = TelexMeta()
        _uiState.update {
            it.copy(
                composingWord = "",
                statusBanner = null,
            )
        }
    }

    fun onVoiceSegmentFinal(rawSegment: String) {
        val cleaned = rawSegment.trim()
        if (cleaned.isEmpty()) return
        val baseText = if (voiceLiveLength in 1..trackedText.length) {
            trackedText.dropLast(voiceLiveLength)
        } else {
            trackedText
        }
        val needsLeadingSpace = baseText.isNotEmpty() && !baseText.last().isWhitespace()
        val rawInsert = if (needsLeadingSpace) " $cleaned" else cleaned
        bridge.replaceBeforeCursor(voiceLiveLength, rawInsert)
        trackedText = baseText + rawInsert
        voiceSessionInsertedLength = (voiceSessionInsertedLength - voiceLiveLength + rawInsert.length).coerceAtLeast(0)
        voiceLiveLength = 0
        voiceCurrentPartialRaw = ""
        voiceSessionRawSegments.add(cleaned)
        voiceSessionWroteAnyText = true
        telexMeta = TelexMeta()
        _uiState.update {
            it.copy(
                composingWord = "",
                statusBanner = null,
            )
        }
    }

    fun onFinishVoiceSession() {
        val segments = voiceSessionRawSegments.toMutableList()
        if (voiceCurrentPartialRaw.isNotEmpty()) {
            segments.add(voiceCurrentPartialRaw)
        }

        if (voiceSessionWroteAnyText && segments.isNotEmpty()) {
            val lang = _uiState.value.language
            val baseText = voiceSessionBaseText
            val formattedBuilder = StringBuilder()
            var runningPreceding = baseText
            for (seg in segments) {
                val formattedSeg = VoiceTextFormatter.format(
                    raw = seg,
                    language = lang,
                    precedingText = runningPreceding,
                    finalize = true,
                )
                if (formattedSeg.isNotEmpty()) {
                    formattedBuilder.append(formattedSeg)
                    runningPreceding += formattedSeg
                }
            }
            val finalOutput = formattedBuilder.toString()
            if (finalOutput.isNotEmpty()) {
                val before = voiceSessionBaseSnapshot ?: HistorySnapshot(baseText, telexMeta)
                val deleteCount = voiceSessionInsertedLength.coerceIn(0, trackedText.length)
                bridge.replaceBeforeCursor(deleteCount, finalOutput)
                trackedText = trackedText.dropLast(deleteCount) + finalOutput
                history.recordChange(before, HistorySnapshot(trackedText, TelexMeta()))
            }
        }

        voiceLiveLength = 0
        voiceSessionInsertedLength = 0
        voiceSessionBaseText = ""
        voiceSessionRawSegments.clear()
        voiceCurrentPartialRaw = ""
        voiceSessionBaseSnapshot = null
        voiceSessionWroteAnyText = false
        telexMeta = TelexMeta()
        val composing = extractTrailingWord(trackedText)
        _uiState.update {
            it.copy(
                isListening = false,
                audioLevel = 0f,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                composingWord = composing,
                suggestions = computeSuggestions(it.language, trackedText, composing),
                shiftState = if (it.shiftState == ShiftState.CAPS_LOCK) {
                    ShiftState.CAPS_LOCK
                } else if (isStartOfSentence(trackedText)) {
                    ShiftState.ONCE
                } else {
                    ShiftState.OFF
                },
            )
        }
    }

    fun onInsertFormattedVoiceResult(rawText: String) {
        val cleaned = rawText.trim()
        if (cleaned.isEmpty()) return
        val formatted = VoiceTextFormatter.format(
            raw = cleaned,
            language = _uiState.value.language,
            precedingText = trackedText,
            finalize = true,
        )
        onInsertRawText(formatted, appendSpaceIfWord = false)
    }

    fun onSetStatusBanner(message: String?) {
        _uiState.update { it.copy(statusBanner = message) }
    }

    fun onUndo(): Boolean {
        val current = HistorySnapshot(trackedText, telexMeta)
        val previous = history.undo(current) ?: return false
        bridge.replaceEntireSessionText(trackedText, previous.text)
        trackedText = previous.text
        telexMeta = previous.wordMeta
        val composing = extractTrailingWord(trackedText)
        _uiState.update {
            it.copy(
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                composingWord = composing,
                suggestions = computeSuggestions(it.language, trackedText, composing),
                shiftState = if (it.shiftState == ShiftState.CAPS_LOCK) {
                    ShiftState.CAPS_LOCK
                } else if (isStartOfSentence(trackedText)) {
                    ShiftState.ONCE
                } else {
                    ShiftState.OFF
                },
            )
        }
        return true
    }

    fun onRedo(): Boolean {
        val current = HistorySnapshot(trackedText, telexMeta)
        val next = history.redo(current) ?: return false
        bridge.replaceEntireSessionText(trackedText, next.text)
        trackedText = next.text
        telexMeta = next.wordMeta
        val composing = extractTrailingWord(trackedText)
        _uiState.update {
            it.copy(
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                composingWord = composing,
                suggestions = computeSuggestions(it.language, trackedText, composing),
                shiftState = if (it.shiftState == ShiftState.CAPS_LOCK) {
                    ShiftState.CAPS_LOCK
                } else if (isStartOfSentence(trackedText)) {
                    ShiftState.ONCE
                } else {
                    ShiftState.OFF
                },
            )
        }
        return true
    }

    fun onClearAll(newText: String = "") {
        val before = HistorySnapshot(trackedText, telexMeta)
        val next = HistorySnapshot(newText, TelexMeta())
        if (before.text != next.text) {
            history.recordChange(before, next)
        }
        trackedText = newText
        telexMeta = TelexMeta()
        val composing = extractTrailingWord(newText)
        _uiState.update {
            it.copy(
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                composingWord = composing,
                suggestions = computeSuggestions(it.language, newText, composing),
                shiftState = if (isStartOfSentence(newText)) ShiftState.ONCE else ShiftState.OFF,
            )
        }
    }

    fun refreshSuggestions() {
        val composing = extractTrailingWord(trackedText)
        _uiState.update {
            it.copy(suggestions = computeSuggestions(it.language, trackedText, composing))
        }
    }

    private fun computeSuggestions(
        language: KeyboardLanguage,
        fullText: String,
        composingWord: String,
    ): List<String> {
        if (!settingsProvider().showSuggestions) return emptyList()
        val previousWord = extractPreviousWord(fullText, composingWord)
        return WordSuggestionEngine.getSuggestions(
            language = language,
            composingWord = composingWord,
            previousWord = previousWord,
        )
    }

    private fun extractTrailingWord(text: String): String {
        if (text.isEmpty()) return ""
        var idx = text.length
        while (idx > 0 && text[idx - 1].isLetter()) {
            idx--
        }
        return text.substring(idx)
    }

    private fun extractPreviousWord(text: String, currentWord: String): String {
        val withoutCurrent = if (currentWord.isNotEmpty()) {
            text.dropLast(currentWord.length)
        } else {
            text
        }
        val trimmed = withoutCurrent.trimEnd()
        if (trimmed.isEmpty()) return ""
        var idx = trimmed.length
        while (idx > 0 && trimmed[idx - 1].isLetter()) {
            idx--
        }
        return trimmed.substring(idx)
    }

    private fun isStartOfSentence(text: String): Boolean {
        val trimmed = text.trimEnd(' ', '\t')
        if (trimmed.isEmpty()) return true
        val last = trimmed.last()
        return last == '.' || last == '!' || last == '?' || last == '\n'
    }

    companion object {
        /**
         * Tính toán vị trí con trỏ mới tuyệt đối chỉ nằm trong phạm vi [0, text.length].
         * Không bao giờ thoát ra ngoài vùng văn bản.
         */
        fun compute2DCursorOffset(
            text: String,
            currentPos: Int,
            direction: CursorDirection,
        ): Int {
            if (text.isEmpty()) return 0
            val clamped = currentPos.coerceIn(0, text.length)
            return when (direction) {
                CursorDirection.LEFT -> (clamped - 1).coerceAtLeast(0)
                CursorDirection.RIGHT -> (clamped + 1).coerceAtMost(text.length)
                CursorDirection.UP -> {
                    val lineStart = text.lastIndexOf('\n', startIndex = (clamped - 1).coerceAtLeast(0))
                        .let { if (it < 0 || clamped == 0) 0 else it + 1 }
                    if (lineStart == 0) return clamped // Already on first line -> stay in place
                    val column = clamped - lineStart
                    val prevLineEnd = lineStart - 1
                    val prevLineStart = text.lastIndexOf('\n', startIndex = (prevLineEnd - 1).coerceAtLeast(0))
                        .let { if (it < 0 || prevLineEnd == 0) 0 else it + 1 }
                    val prevLineLen = prevLineEnd - prevLineStart
                    (prevLineStart + column.coerceAtMost(prevLineLen)).coerceIn(0, text.length)
                }
                CursorDirection.DOWN -> {
                    val lineStart = text.lastIndexOf('\n', startIndex = (clamped - 1).coerceAtLeast(0))
                        .let { if (it < 0 || clamped == 0) 0 else it + 1 }
                    val lineEnd = text.indexOf('\n', startIndex = clamped)
                    if (lineEnd < 0) return clamped // Already on last line -> stay in place
                    val column = clamped - lineStart
                    val nextLineStart = lineEnd + 1
                    val nextLineEnd = text.indexOf('\n', startIndex = nextLineStart)
                        .let { if (it < 0) text.length else it }
                    val nextLineLen = nextLineEnd - nextLineStart
                    (nextLineStart + column.coerceAtMost(nextLineLen)).coerceIn(0, text.length)
                }
            }
        }

        fun buildCursorPreview(
            fullText: String,
            cursorPos: Int,
            direction: CursorDirection?,
            windowChars: Int = 12,
        ): CursorPreviewState {
            val pos = cursorPos.coerceIn(0, fullText.length)
            val start = (pos - windowChars).coerceAtLeast(0)
            val end = (pos + windowChars).coerceAtMost(fullText.length)
            val before = fullText.substring(start, pos).replace('\n', '↵')
            val after = fullText.substring(pos, end).replace('\n', '↵')
            return CursorPreviewState(
                textBefore = if (start > 0) "…$before" else before,
                textAfter = if (end < fullText.length) "$after…" else after,
                cursorPos = pos,
                totalLength = fullText.length,
                lastDirection = direction,
            )
        }
    }
}
