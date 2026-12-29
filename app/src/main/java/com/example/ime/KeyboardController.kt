package com.example.ime

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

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
    fun moveCursor(direction: CursorDirection) {}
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
    val statusBanner: String? = null,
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

    private val _uiState = MutableStateFlow(
        KeyboardUiState(language = settingsProvider().defaultLanguage),
    )
    val uiState: StateFlow<KeyboardUiState> = _uiState.asStateFlow()

    fun syncWithEditorStart(defaultLanguage: KeyboardLanguage) {
        history.clear()
        telexMeta = TelexMeta()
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

    /**
     * Xóa cùng lúc [wordCount] từ cuối (dùng cho thao tác vuốt sang trái trên phím Backspace kiểu Gboard).
     */
    fun onDeleteWords(wordCount: Int) {
        if (wordCount <= 0) return
        val source = trackedText.ifEmpty { bridge.getTextBeforeCursor(500) }
        if (source.isEmpty()) return

        val deleteCount = calculateCharsForWordDeletion(source, wordCount)
        if (deleteCount <= 0) return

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

    fun calculateCharsForWordDeletion(text: String, wordCount: Int): Int {
        var idx = text.length
        var remaining = wordCount
        while (remaining > 0 && idx > 0) {
            // Skip trailing spaces/newlines
            while (idx > 0 && text[idx - 1].isWhitespace()) {
                idx--
            }
            if (idx == 0) break
            // Delete either a contiguous word/number or a punctuation run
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

    fun onMoveCursor(direction: CursorDirection) {
        telexMeta = TelexMeta()
        bridge.moveCursor(direction)
        val refreshed = bridge.getTextBeforeCursor(500)
        if (refreshed != trackedText) {
            trackedText = refreshed
            val composing = extractTrailingWord(refreshed)
            _uiState.update {
                it.copy(
                    composingWord = composing,
                    suggestions = computeSuggestions(it.language, refreshed, composing),
                )
            }
        }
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
                statusBanner = if (listening) null else it.statusBanner,
            )
        }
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
}
