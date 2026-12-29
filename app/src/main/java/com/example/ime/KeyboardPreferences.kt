package com.example.ime

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Kho lưu trữ tùy chỉnh bàn phím bằng SharedPreferences đồng bộ tức thời với StateFlow,
 * đảm bảo InputMethodService đọc nhanh không trễ khi bật bàn phím.
 */
class KeyboardPreferences private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<KeyboardSettings> = _settings.asStateFlow()

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        _settings.value = loadSettings()
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    val current: KeyboardSettings
        get() = _settings.value

    private fun loadSettings(): KeyboardSettings {
        val themeName = prefs.getString(KEY_THEME_MODE, ThemeMode.LIGHT.name)
        val langName = prefs.getString(KEY_DEFAULT_LANG, KeyboardLanguage.VIETNAMESE.name)
        return KeyboardSettings(
            themeMode = runCatching { ThemeMode.valueOf(themeName ?: "") }
                .getOrDefault(ThemeMode.LIGHT),
            defaultLanguage = runCatching { KeyboardLanguage.valueOf(langName ?: "") }
                .getOrDefault(KeyboardLanguage.VIETNAMESE),
            showKeyBorders = prefs.getBoolean(KEY_KEY_BORDERS, true),
            showNumberRow = prefs.getBoolean(KEY_NUMBER_ROW, true),
            showSuggestions = prefs.getBoolean(KEY_SHOW_SUGGESTIONS, true),
            showLangKeyLeftOfSpace = prefs.getBoolean(KEY_LANG_LEFT_SPACE, false),
            showApostropheRightOfSpace = prefs.getBoolean(KEY_APOSTROPHE_RIGHT_SPACE, false),
            keyboardSizeScale = prefs.getFloat(KEY_KEYBOARD_SIZE_SCALE, 1.0f).coerceIn(0.82f, 1.25f),
            standaloneWToU = prefs.getBoolean(KEY_STANDALONE_W, true),
            hapticFeedback = prefs.getBoolean(KEY_HAPTIC, true),
            showKeyPopup = prefs.getBoolean(KEY_POPUP, true),
            doubleSpacePeriod = prefs.getBoolean(KEY_DOUBLE_SPACE, true),
        )
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _settings.value = loadSettings()
    }

    fun setDefaultLanguage(language: KeyboardLanguage) {
        prefs.edit().putString(KEY_DEFAULT_LANG, language.name).apply()
        _settings.value = loadSettings()
    }

    fun setShowKeyBorders(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEY_BORDERS, enabled).apply()
        _settings.value = loadSettings()
    }

    fun setShowNumberRow(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NUMBER_ROW, enabled).apply()
        _settings.value = loadSettings()
    }

    fun setShowSuggestions(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_SUGGESTIONS, enabled).apply()
        _settings.value = loadSettings()
    }

    fun setShowLangKeyLeftOfSpace(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LANG_LEFT_SPACE, enabled).apply()
        _settings.value = loadSettings()
    }

    fun setShowApostropheRightOfSpace(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_APOSTROPHE_RIGHT_SPACE, enabled).apply()
        _settings.value = loadSettings()
    }

    fun setKeyboardSizeScale(scale: Float) {
        prefs.edit().putFloat(KEY_KEYBOARD_SIZE_SCALE, scale.coerceIn(0.82f, 1.25f)).apply()
        _settings.value = loadSettings()
    }

    fun setStandaloneWToU(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_STANDALONE_W, enabled).apply()
        _settings.value = loadSettings()
    }

    fun setHapticFeedback(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HAPTIC, enabled).apply()
        _settings.value = loadSettings()
    }

    fun setShowKeyPopup(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_POPUP, enabled).apply()
        _settings.value = loadSettings()
    }

    fun setDoubleSpacePeriod(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DOUBLE_SPACE, enabled).apply()
        _settings.value = loadSettings()
    }

    companion object {
        private const val PREFS_NAME = "vkey_keyboard_prefs_v2"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_DEFAULT_LANG = "default_language"
        private const val KEY_KEY_BORDERS = "show_key_borders"
        private const val KEY_NUMBER_ROW = "show_number_row"
        private const val KEY_SHOW_SUGGESTIONS = "show_suggestions"
        private const val KEY_LANG_LEFT_SPACE = "show_lang_left_space"
        private const val KEY_APOSTROPHE_RIGHT_SPACE = "show_apostrophe_right_space"
        private const val KEY_KEYBOARD_SIZE_SCALE = "keyboard_size_scale"
        private const val KEY_STANDALONE_W = "standalone_w_to_u"
        private const val KEY_HAPTIC = "haptic_feedback"
        private const val KEY_POPUP = "show_key_popup"
        private const val KEY_DOUBLE_SPACE = "double_space_period"

        @Volatile
        private var instance: KeyboardPreferences? = null

        fun getInstance(context: Context): KeyboardPreferences {
            return instance ?: synchronized(this) {
                instance ?: KeyboardPreferences(context).also { instance = it }
            }
        }
    }
}
