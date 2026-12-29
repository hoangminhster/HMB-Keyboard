package com.example

import com.example.ime.KeyboardController
import com.example.ime.KeyboardLanguage
import com.example.ime.KeyboardSettings
import com.example.ime.ShiftState
import com.example.ime.TelexEngine
import com.example.ime.TextOutputBridge
import com.example.ime.ThemeMode
import com.example.ime.WordSuggestionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelexEngineTest {

    @Test
    fun standaloneW_convertsToUhorn_andDoubleWReverts() {
        assertEquals("ư", TelexEngine.applySequence("w"))
        assertEquals("Ư", TelexEngine.applySequence("W"))
        assertEquals("w", TelexEngine.applySequence("ww"))
        assertEquals("W", TelexEngine.applySequence("WW"))
        assertEquals("W", TelexEngine.applySequence("Ww"))
        assertEquals("ww", TelexEngine.applySequence("www"))

        // After consonant with no vowel yet
        assertEquals("tư", TelexEngine.applySequence("tw"))
        assertEquals("tw", TelexEngine.applySequence("tww"))
        assertEquals("thư", TelexEngine.applySequence("thw"))

        // Disabled standalone W option
        assertEquals("w", TelexEngine.applySequence("w", standaloneWToU = false))
        assertEquals("ư", TelexEngine.applySequence("uw", standaloneWToU = false))
    }

    @Test
    fun vowelModifiers_workAndRevert() {
        assertEquals("ă", TelexEngine.applySequence("aw"))
        assertEquals("aw", TelexEngine.applySequence("aww"))
        assertEquals("ơ", TelexEngine.applySequence("ow"))
        assertEquals("ow", TelexEngine.applySequence("oww"))
        assertEquals("ư", TelexEngine.applySequence("uw"))
        assertEquals("uw", TelexEngine.applySequence("uww"))

        assertEquals("â", TelexEngine.applySequence("aa"))
        assertEquals("aa", TelexEngine.applySequence("aaa"))
        assertEquals("ê", TelexEngine.applySequence("ee"))
        assertEquals("ee", TelexEngine.applySequence("eee"))
        assertEquals("ô", TelexEngine.applySequence("oo"))
        assertEquals("oo", TelexEngine.applySequence("ooo"))
        assertEquals("đ", TelexEngine.applySequence("dd"))
        assertEquals("dd", TelexEngine.applySequence("ddd"))
    }

    @Test
    fun tonesAndRemoval_workCorrectly() {
        assertEquals("á", TelexEngine.applySequence("as"))
        assertEquals("à", TelexEngine.applySequence("af"))
        assertEquals("ả", TelexEngine.applySequence("ar"))
        assertEquals("ã", TelexEngine.applySequence("ax"))
        assertEquals("ạ", TelexEngine.applySequence("aj"))
        assertEquals("a", TelexEngine.applySequence("asz"))
        assertEquals("as", TelexEngine.applySequence("ass"))
        assertEquals("à", TelexEngine.applySequence("asf"))
    }

    @Test
    fun fullVietnameseWords_andCasePreservation() {
        assertEquals("Tiếng", TelexEngine.applySequence("Tieengs"))
        assertEquals("Việt", TelexEngine.applySequence("Vieejt"))
        assertEquals("Được", TelexEngine.applySequence("Dduoowcj".replace("oo", "o")))
        assertEquals("được", TelexEngine.applySequence("dduowcj"))
        assertEquals("trường", TelexEngine.applySequence("truongwf"))
        assertEquals("TIẾNG", TelexEngine.applySequence("TIEENGS"))
        assertEquals("VIỆT", TelexEngine.applySequence("VIEEJ" + "T"))
        assertEquals("Đẹp", TelexEngine.applySequence("Ddejp"))
        assertEquals("Ăn", TelexEngine.applySequence("Awn"))
        assertEquals("người", TelexEngine.applySequence("nguowif"))
        assertEquals("người", TelexEngine.applySequence("nguwoif"))
        assertEquals("người", TelexEngine.applySequence("nguwowif"))
        assertEquals("được", TelexEngine.applySequence("dduwocj"))
        assertEquals("được", TelexEngine.applySequence("dduwowcj"))
        assertEquals("giá", TelexEngine.applySequence("gias"))
        assertEquals("quá", TelexEngine.applySequence("quas"))
        assertEquals("toán", TelexEngine.applySequence("toans"))
        assertEquals("của", TelexEngine.applySequence("cuar"))
    }

    @Test
    fun controller_undoRedo_andLanguageSwitch() {
        var buffer = ""
        val bridge = object : TextOutputBridge {
            override fun getTextBeforeCursor(maxChars: Int): String = buffer
            override fun replaceBeforeCursor(deleteCount: Int, newText: String) {
                buffer = buffer.dropLast(deleteCount) + newText
            }
            override fun commitText(text: String) { buffer += text }
            override fun deleteBackward() { if (buffer.isNotEmpty()) buffer = buffer.dropLast(1) }
            override fun performEnter() { buffer += "\n" }
            override fun replaceEntireSessionText(previousText: String, targetText: String) {
                buffer = targetText
            }
        }

        val controller = KeyboardController(
            bridge = bridge,
            settingsProvider = { KeyboardSettings(defaultLanguage = KeyboardLanguage.VIETNAMESE) },
        )
        controller.syncWithEditorStart(KeyboardLanguage.VIETNAMESE)
        // Lowercase mode for deterministic assertion
        assertEquals(ShiftState.ONCE, controller.uiState.value.shiftState)
        controller.onShift() // -> OFF
        assertEquals(ShiftState.OFF, controller.uiState.value.shiftState)

        controller.onKeyChar("w")
        assertEquals("ư", buffer)
        assertTrue(controller.uiState.value.canUndo)

        controller.onKeyChar("w")
        assertEquals("w", buffer)

        assertTrue(controller.onUndo())
        assertEquals("ư", buffer)
        assertTrue(controller.uiState.value.canRedo)

        assertTrue(controller.onUndo())
        assertEquals("", buffer)
        assertFalse(controller.uiState.value.canUndo)

        assertTrue(controller.onRedo())
        assertEquals("ư", buffer)

        assertTrue(controller.onRedo())
        assertEquals("w", buffer)

        // Switch to English -> no Telex transformation
        controller.onSpace()
        controller.onToggleLanguage()
        controller.onKeyChar("w")
        controller.onKeyChar("o")
        controller.onKeyChar("r")
        controller.onKeyChar("d")
        assertEquals("w word", buffer)
    }

    @Test
    fun defaults_areLightThemeAndNumberRowAndSuggestionsEnabled() {
        val defaults = KeyboardSettings()
        assertEquals(ThemeMode.LIGHT, defaults.themeMode)
        assertTrue(defaults.showNumberRow)
        assertTrue(defaults.showSuggestions)
    }

    @Test
    fun wordSuggestions_supportVietnameseAndEnglishAndNextWord() {
        // Vietnamese diacritic-insensitive prefix match
        val viPrefix = WordSuggestionEngine.getSuggestions(
            language = KeyboardLanguage.VIETNAMESE,
            composingWord = "vie",
            previousWord = "",
        )
        assertTrue("Expected Vietnamese suggestions for 'vie': $viPrefix", viPrefix.isNotEmpty())
        assertTrue(viPrefix.any { it.startsWith("Việ") || it.startsWith("việ") || it.startsWith("viế") })

        // Vietnamese next-word prediction
        val viNext = WordSuggestionEngine.getSuggestions(
            language = KeyboardLanguage.VIETNAMESE,
            composingWord = "",
            previousWord = "xin",
        )
        assertTrue(viNext.contains("chào"))

        // English prefix match with capitalization preservation
        val enPrefix = WordSuggestionEngine.getSuggestions(
            language = KeyboardLanguage.ENGLISH,
            composingWord = "Hel",
            previousWord = "",
        )
        assertTrue(enPrefix.contains("Hello"))

        // English next-word prediction
        val enNext = WordSuggestionEngine.getSuggestions(
            language = KeyboardLanguage.ENGLISH,
            composingWord = "",
            previousWord = "thank",
        )
        assertTrue(enNext.contains("you"))
    }

    @Test
    fun controller_acceptSuggestion_replacesWordAndSupportsUndo() {
        var buffer = ""
        val bridge = object : TextOutputBridge {
            override fun getTextBeforeCursor(maxChars: Int): String = buffer
            override fun replaceBeforeCursor(deleteCount: Int, newText: String) {
                buffer = buffer.dropLast(deleteCount) + newText
            }
            override fun commitText(text: String) { buffer += text }
            override fun deleteBackward() { if (buffer.isNotEmpty()) buffer = buffer.dropLast(1) }
            override fun performEnter() { buffer += "\n" }
            override fun replaceEntireSessionText(previousText: String, targetText: String) {
                buffer = targetText
            }
        }

        val controller = KeyboardController(
            bridge = bridge,
            settingsProvider = { KeyboardSettings(defaultLanguage = KeyboardLanguage.ENGLISH) },
        )
        controller.syncWithEditorStart(KeyboardLanguage.ENGLISH)
        controller.onShift() // OFF
        controller.onKeyChar("h")
        controller.onKeyChar("e")
        controller.onKeyChar("l")
        assertTrue(controller.uiState.value.suggestions.contains("hello"))

        controller.onAcceptSuggestion("hello")
        assertEquals("hello ", buffer)

        assertTrue(controller.onUndo())
        assertEquals("hel", buffer)
    }

    @Test
    fun controller_swipeDeleteWords_andUndo() {
        var buffer = "Xin chào Việt Nam "
        val bridge = object : TextOutputBridge {
            override fun getTextBeforeCursor(maxChars: Int): String = buffer
            override fun replaceBeforeCursor(deleteCount: Int, newText: String) {
                buffer = buffer.dropLast(deleteCount) + newText
            }
            override fun commitText(text: String) { buffer += text }
            override fun deleteBackward() { if (buffer.isNotEmpty()) buffer = buffer.dropLast(1) }
            override fun performEnter() { buffer += "\n" }
            override fun replaceEntireSessionText(previousText: String, targetText: String) {
                buffer = targetText
            }
        }

        val controller = KeyboardController(
            bridge = bridge,
            settingsProvider = { KeyboardSettings() },
        )
        controller.syncWithEditorStart(KeyboardLanguage.VIETNAMESE)

        controller.onDeleteWords(2)
        assertEquals("Xin chào ", buffer)

        assertTrue(controller.onUndo())
        assertEquals("Xin chào Việt Nam ", buffer)
    }

    @Test
    fun layoutDefaults_spaceOptionsAndSizeScale() {
        val defaults = KeyboardSettings()
        assertEquals(1.0f, defaults.keyboardSizeScale, 0.001f)
        assertFalse(defaults.showLangKeyLeftOfSpace)
        assertFalse(defaults.showApostropheRightOfSpace)
    }
}
