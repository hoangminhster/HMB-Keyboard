package com.example.ime

enum class KeyboardLanguage(val code: String) {
    VIETNAMESE("VI"),
    ENGLISH("EN"),
}

enum class KeyboardPage {
    LETTERS,
    SYMBOLS_1,
    SYMBOLS_2,
}

enum class KeyboardPanel {
    KEYS,
    CLIPBOARD,
    EMOJI,
}

enum class ShiftState {
    OFF,
    ONCE,
    CAPS_LOCK,
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class CursorDirection {
    LEFT,
    RIGHT,
    UP,
    DOWN,
}

data class KeyboardSettings(
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val defaultLanguage: KeyboardLanguage = KeyboardLanguage.VIETNAMESE,
    val showKeyBorders: Boolean = true,
    val showNumberRow: Boolean = true,
    val showSuggestions: Boolean = true,
    val showLangKeyLeftOfSpace: Boolean = false,
    val showApostropheRightOfSpace: Boolean = false,
    val keyboardSizeScale: Float = 1.0f,
    val standaloneWToU: Boolean = true,
    val hapticFeedback: Boolean = true,
    val showKeyPopup: Boolean = true,
    val doubleSpacePeriod: Boolean = true,
)
