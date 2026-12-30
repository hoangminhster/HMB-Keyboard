package com.example.ime

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.view.Window
import android.view.inputmethod.CursorAnchorInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.MainActivity
import com.example.R
import com.example.ui.theme.DarkKeyboardColors
import com.example.ui.theme.LightKeyboardColors
import com.example.ui.theme.ThemeModeHolder
import com.example.ui.theme.VKeyTheme
import com.example.util.ImeStatusHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Dịch vụ bàn phím hệ thống Android (InputMethodService) hiển thị HMB Keyboard:
 * - Đẩy bàn phím lên đúng chiều cao thanh điều hướng hệ thống (không bị chồng lấn bởi thanh mờ / nút ⌄)
 * - Di chuyển con trỏ tuyệt đối chỉ trong phạm vi văn bản qua setSelection()
 * - Hỗ trợ nhận diện giọng nói tiếng Việt qua SpeechRecognizer ưu tiên Google + fallback VoiceCaptureActivity
 */
class VKeyInputMethodService :
    InputMethodService(),
    LifecycleOwner,
    SavedStateRegistryOwner,
    ViewModelStoreOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store

    private lateinit var preferences: KeyboardPreferences
    private lateinit var controller: KeyboardController
    private lateinit var voiceHelper: VoiceInputHelper

    private val bottomSystemInsetPx = MutableStateFlow(0)
    private var currentImeAction: Int = EditorInfo.IME_ACTION_NONE
    private var isInternalEdit: Boolean = false
    private var lastCursorAnchorInfo: CursorAnchorInfo? = null
    private var inCursorTrackpadMode: Boolean = false

    private val inputBridge = object : TextOutputBridge {
        override fun getTextBeforeCursor(maxChars: Int): String {
            return currentInputConnection?.getTextBeforeCursor(maxChars, 0)?.toString().orEmpty()
        }

        override fun replaceBeforeCursor(deleteCount: Int, newText: String) {
            val ic = currentInputConnection ?: return
            isInternalEdit = true
            ic.beginBatchEdit()
            try {
                val selected = ic.getSelectedText(0)
                if (newText.isEmpty() && !selected.isNullOrEmpty() && selected.length == deleteCount) {
                    ic.commitText("", 1)
                } else {
                    if (deleteCount > 0) {
                        ic.deleteSurroundingText(deleteCount, 0)
                    }
                    if (newText.isNotEmpty()) {
                        ic.commitText(newText, 1)
                    }
                }
            } finally {
                ic.endBatchEdit()
                isInternalEdit = false
            }
        }

        override fun commitText(text: String) {
            val ic = currentInputConnection ?: return
            isInternalEdit = true
            try {
                ic.commitText(text, 1)
            } finally {
                isInternalEdit = false
            }
        }

        override fun deleteBackward() {
            val ic = currentInputConnection ?: return
            isInternalEdit = true
            try {
                val selected = ic.getSelectedText(0)
                if (!selected.isNullOrEmpty()) {
                    ic.commitText("", 1)
                } else {
                    ic.deleteSurroundingText(1, 0)
                }
            } finally {
                isInternalEdit = false
            }
        }

        override fun performEnter() {
            val ic = currentInputConnection ?: return
            isInternalEdit = true
            try {
                val action = currentImeAction
                if (action != EditorInfo.IME_ACTION_NONE &&
                    action != EditorInfo.IME_ACTION_UNSPECIFIED
                ) {
                    ic.performEditorAction(action)
                } else {
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
                }
            } finally {
                isInternalEdit = false
            }
        }

        override fun replaceEntireSessionText(previousText: String, targetText: String) {
            val ic = currentInputConnection ?: return
            isInternalEdit = true
            ic.beginBatchEdit()
            try {
                val commonPrefix = commonPrefixLength(previousText, targetText)
                val deleteCount = previousText.length - commonPrefix
                val insertText = targetText.substring(commonPrefix)
                if (deleteCount > 0) {
                    ic.deleteSurroundingText(deleteCount, 0)
                }
                if (insertText.isNotEmpty()) {
                    ic.commitText(insertText, 1)
                }
            } finally {
                ic.endBatchEdit()
                isInternalEdit = false
            }
        }

        override fun getCursorPreview(direction: CursorDirection?): CursorPreviewState? {
            val ic = currentInputConnection ?: return null
            val extracted = ic.getExtractedText(ExtractedTextRequest().apply { flags = 0 }, 0)
            if (extracted?.text != null) {
                val fullText = extracted.text.toString()
                val pos = extracted.selectionEnd.coerceIn(0, fullText.length)
                return KeyboardController.buildCursorPreview(fullText, pos, direction)
            }
            val before = ic.getTextBeforeCursor(200, 0)?.toString().orEmpty()
            val after = ic.getTextAfterCursor(200, 0)?.toString().orEmpty()
            return KeyboardController.buildCursorPreview(before + after, before.length, direction)
        }

        override fun moveCursor(direction: CursorDirection): CursorPreviewState? {
            val ic = currentInputConnection ?: return null
            val extracted = ic.getExtractedText(ExtractedTextRequest().apply { flags = 0 }, 0)
            val fullText = extracted?.text?.toString()
            val before = fullText?.let { it.substring(0, extracted.selectionEnd.coerceIn(0, it.length)) }
                ?: ic.getTextBeforeCursor(250, 0)?.toString().orEmpty()
            val after = fullText?.let { it.substring(extracted.selectionEnd.coerceIn(0, it.length)) }
                ?: ic.getTextAfterCursor(250, 0)?.toString().orEmpty()
            val combined = fullText ?: (before + after)
            val currentPos = if (fullText != null) {
                extracted.selectionEnd.coerceIn(0, fullText.length)
            } else {
                before.length
            }

            if (combined.isEmpty()) {
                return KeyboardController.buildCursorPreview("", 0, direction)
            }

            return when (direction) {
                CursorDirection.LEFT -> {
                    if (currentPos > 0) {
                        val nextPos = currentPos - 1
                        isInternalEdit = true
                        try {
                            if (fullText != null) {
                                ic.setSelection(nextPos, nextPos)
                            } else {
                                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT))
                                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT))
                            }
                        } finally {
                            isInternalEdit = false
                        }
                        KeyboardController.buildCursorPreview(combined, nextPos, direction)
                    } else {
                        KeyboardController.buildCursorPreview(combined, 0, direction)
                    }
                }
                CursorDirection.RIGHT -> {
                    if (currentPos < combined.length) {
                        val nextPos = currentPos + 1
                        isInternalEdit = true
                        try {
                            if (fullText != null) {
                                ic.setSelection(nextPos, nextPos)
                            } else {
                                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
                                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT))
                            }
                        } finally {
                            isInternalEdit = false
                        }
                        KeyboardController.buildCursorPreview(combined, nextPos, direction)
                    } else {
                        KeyboardController.buildCursorPreview(combined, combined.length, direction)
                    }
                }
                CursorDirection.UP -> {
                    if (canMoveVertically(CursorDirection.UP, combined, currentPos, before, after)) {
                        isInternalEdit = true
                        try {
                            // Uses the host app's native visual Layout so wrapped rows move 1 line at a time like iOS
                            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP))
                            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_UP))
                        } finally {
                            isInternalEdit = false
                        }
                    }
                    val updatedPos = ic.getExtractedText(ExtractedTextRequest().apply { flags = 0 }, 0)
                        ?.selectionEnd?.coerceIn(0, combined.length) ?: currentPos
                    KeyboardController.buildCursorPreview(combined, updatedPos, direction)
                }
                CursorDirection.DOWN -> {
                    if (canMoveVertically(CursorDirection.DOWN, combined, currentPos, before, after)) {
                        isInternalEdit = true
                        try {
                            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN))
                            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_DOWN))
                        } finally {
                            isInternalEdit = false
                        }
                    }
                    val updatedPos = ic.getExtractedText(ExtractedTextRequest().apply { flags = 0 }, 0)
                        ?.selectionEnd?.coerceIn(0, combined.length) ?: currentPos
                    KeyboardController.buildCursorPreview(combined, updatedPos, direction)
                }
            }
        }

        override fun getSelectionEnd(): Int? {
            val ic = currentInputConnection ?: return null
            val extracted = ic.getExtractedText(ExtractedTextRequest().apply { flags = 0 }, 0)
            if (extracted?.text != null) {
                return extracted.selectionEnd.coerceIn(0, extracted.text.length)
            }
            return ic.getTextBeforeCursor(500, 0)?.length
        }

        override fun setSelectionRange(start: Int, end: Int) {
            val ic = currentInputConnection ?: return
            isInternalEdit = true
            try {
                ic.setSelection(start.coerceAtLeast(0), end.coerceAtLeast(0))
            } finally {
                isInternalEdit = false
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        preferences = KeyboardPreferences.getInstance(this)
        controller = KeyboardController(
            bridge = inputBridge,
            settingsProvider = { preferences.current },
        )
        voiceHelper = VoiceInputHelper(
            context = this,
            onStateChanged = controller::onSetListening,
            onAudioLevel = controller::onSetAudioLevel,
            onSessionStarted = controller::onStartVoiceSession,
            onPartialText = controller::onVoicePartialText,
            onResultText = controller::onVoiceSegmentFinal,
            onSessionEnded = controller::onFinishVoiceSession,
            onErrorMessage = { error ->
                when (error) {
                    VoiceInputHelper.VoiceError.PERMISSION_DENIED -> {
                        controller.onSetStatusBanner(getString(R.string.msg_mic_permission_needed))
                        openMicPermissionRequest()
                    }
                    VoiceInputHelper.VoiceError.UNAVAILABLE -> {
                        controller.onSetStatusBanner(getString(R.string.msg_voice_unavailable))
                    }
                    VoiceInputHelper.VoiceError.NETWORK -> {
                        controller.onSetStatusBanner(getString(R.string.msg_voice_network_error))
                    }
                    VoiceInputHelper.VoiceError.AUDIO -> {
                        controller.onSetStatusBanner(getString(R.string.msg_voice_audio_error))
                    }
                    VoiceInputHelper.VoiceError.NO_MATCH -> {
                        controller.onSetStatusBanner(getString(R.string.msg_voice_error))
                    }
                    VoiceInputHelper.VoiceError.LANGUAGE_FALLBACK -> {
                        controller.onSetStatusBanner(getString(R.string.msg_voice_lang_missing))
                    }
                }
            },
            onFallbackToSystemDialog = { localeTag ->
                launchVoiceFallbackActivity(localeTag)
            },
        )

        serviceScope.launch {
            VoiceResultBus.results.collect { spoken ->
                controller.onInsertFormattedVoiceResult(spoken)
            }
        }
        serviceScope.launch {
            VoiceResultBus.errors.collect { err ->
                controller.onSetStatusBanner(err)
            }
        }
    }

    override fun onConfigureWindow(win: Window, isFullscreen: Boolean, isCandidatesOnly: Boolean) {
        super.onConfigureWindow(win, isFullscreen, isCandidatesOnly)
        configureImeWindow(win)
    }

    override fun onCreateInputView(): View {
        val decorView = window?.window?.decorView
        window?.window?.let { configureImeWindow(it) }

        decorView?.let { dv ->
            dv.setViewTreeLifecycleOwner(this)
            dv.setViewTreeSavedStateRegistryOwner(this)
            dv.setViewTreeViewModelStoreOwner(this)
            attachInsetsListener(dv)
        }

        return ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@VKeyInputMethodService)
            setViewTreeSavedStateRegistryOwner(this@VKeyInputMethodService)
            setViewTreeViewModelStoreOwner(this@VKeyInputMethodService)
            attachInsetsListener(this)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(lifecycle))
            setContent {
                val settings by preferences.settings.collectAsState()
                val uiState by controller.uiState.collectAsState()
                val insetPx by bottomSystemInsetPx.collectAsState()
                val density = LocalDensity.current
                val bottomInsetDp = with(density) { insetPx.toDp() }

                val isDark = ThemeModeHolder.isDark(settings.themeMode)
                window?.window?.let { win ->
                    val bgArgb = if (isDark) {
                        DarkKeyboardColors.background.toArgb()
                    } else {
                        LightKeyboardColors.background.toArgb()
                    }
                    @Suppress("DEPRECATION")
                    win.navigationBarColor = bgArgb
                    WindowCompat.getInsetsController(win, win.decorView).isAppearanceLightNavigationBars = !isDark
                }

                VKeyTheme(themeMode = settings.themeMode) {
                    VKeyKeyboardView(
                        uiState = uiState,
                        settings = settings,
                        imeAction = currentImeAction,
                        systemBottomInset = bottomInsetDp,
                        onChar = controller::onKeyChar,
                        onInsertRawText = { controller.onInsertRawText(it) },
                        onBackspace = controller::onBackspace,
                        onPreviewDeleteWords = controller::onPreviewDeleteWords,
                        onDeleteWords = controller::onDeleteWords,
                        onCursorModeStart = {
                            inCursorTrackpadMode = true
                            currentInputConnection?.requestCursorUpdates(
                                InputConnection.CURSOR_UPDATE_IMMEDIATE or InputConnection.CURSOR_UPDATE_MONITOR,
                            )
                            controller.onCursorModeStart()
                        },
                        onMoveCursor = controller::onMoveCursor,
                        onCursorModeEnd = {
                            inCursorTrackpadMode = false
                            currentInputConnection?.requestCursorUpdates(0)
                            controller.onCursorModeEnd()
                        },
                        onSpace = controller::onSpace,
                        onEnter = controller::onEnter,
                        onShift = controller::onShift,
                        onPageChange = controller::onTogglePage,
                        onPanelChange = controller::onSetPanel,
                        onToggleLanguage = controller::onToggleLanguage,
                        onUndo = { controller.onUndo() },
                        onRedo = { controller.onRedo() },
                        onSuggestionClick = controller::onAcceptSuggestion,
                        onVoiceClick = { voiceHelper.toggleListening(controller.uiState.value.language) },
                        onStopVoice = { voiceHelper.stopListening() },
                        onOpenSettings = ::openSettingsScreen,
                        onSwitchKeyboard = { ImeStatusHelper.showInputMethodPicker(this@VKeyInputMethodService) },
                    )
                }
            }
        }
    }

    private fun configureImeWindow(win: Window) {
        WindowCompat.setDecorFitsSystemWindows(win, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            win.isNavigationBarContrastEnforced = false
        }
    }

    private fun attachInsetsListener(view: View) {
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val navBottom = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars()).bottom
            val sysBottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            val tapBottom = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.tappableElement()).bottom
            val computed = maxOf(navBottom, sysBottom, tapBottom)
            updateBottomInset(computed)
            insets
        }
        view.requestApplyInsets()
    }

    private fun refreshFallbackBottomInset() {
        val decor = window?.window?.decorView
        val rootInsets = decor?.let { ViewCompat.getRootWindowInsets(it) }
        val reported = if (rootInsets != null) {
            maxOf(
                rootInsets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars()).bottom,
                rootInsets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom,
                rootInsets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.tappableElement()).bottom,
            )
        } else {
            0
        }
        updateBottomInset(reported)
    }

    private fun updateBottomInset(reportedPx: Int) {
        val resolvedPx = if (reportedPx > 0) {
            reportedPx
        } else if (Build.VERSION.SDK_INT >= 35) {
            // Android 15+ / Samsung One UI edge-to-edge IME chevron strip fallback
            val resId = resources.getIdentifier("navigation_bar_height", "dimen", "android")
            if (resId > 0) resources.getDimensionPixelSize(resId) else (48 * resources.displayMetrics.density).toInt()
        } else {
            0
        }
        if (resolvedPx != bottomSystemInsetPx.value) {
            bottomSystemInsetPx.value = resolvedPx
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        window?.window?.let { configureImeWindow(it) }
        refreshFallbackBottomInset()
        currentImeAction = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        if (currentImeAction == EditorInfo.IME_ACTION_NONE && info != null) {
            val noEnterAction = (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
            if (noEnterAction) {
                currentImeAction = EditorInfo.IME_ACTION_NONE
            }
        }
        controller.syncWithEditorStart(preferences.current.defaultLanguage)
    }

    override fun onUpdateCursorAnchorInfo(cursorAnchorInfo: CursorAnchorInfo?) {
        super.onUpdateCursorAnchorInfo(cursorAnchorInfo)
        lastCursorAnchorInfo = cursorAnchorInfo
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (!isInternalEdit && !controller.isSwipeDeleting && !inCursorTrackpadMode) {
            val before = currentInputConnection?.getTextBeforeCursor(500, 0)?.toString().orEmpty()
            controller.syncTrackedTextFromExternal(before)
        }
    }

    private fun canMoveVertically(
        direction: CursorDirection,
        fullText: String,
        currentPos: Int,
        before: String,
        after: String,
    ): Boolean {
        if (direction == CursorDirection.UP && before.contains('\n')) return true
        if (direction == CursorDirection.DOWN && after.contains('\n')) return true

        val info = lastCursorAnchorInfo ?: return false
        val markerTop = info.insertionMarkerTop
        val markerBottom = info.insertionMarkerBottom
        val lineHeight = (markerBottom - markerTop).coerceAtLeast(1f)
        if (!markerTop.isFinite() || !markerBottom.isFinite()) return false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val lines = info.visibleLineBounds
            if (lines.isNotEmpty()) {
                val firstTop = lines.minOf { it.top }
                val lastBottom = lines.maxOf { it.bottom }
                return if (direction == CursorDirection.UP) {
                    markerTop - firstTop >= lineHeight * 0.4f
                } else {
                    lastBottom - markerBottom >= lineHeight * 0.4f
                }
            }
        }

        if (direction == CursorDirection.UP) {
            val firstBounds = info.getCharacterBounds(0)
            if (firstBounds != null) {
                return markerTop - firstBounds.top >= lineHeight * 0.4f
            }
        } else {
            val lastIdx = (fullText.length - 1).coerceAtLeast(0)
            val lastBounds = info.getCharacterBounds(lastIdx)
            if (lastBounds != null && currentPos < fullText.length) {
                return lastBounds.bottom - markerBottom >= lineHeight * 0.4f
            }
        }
        return false
    }

    override fun onWindowShown() {
        super.onWindowShown()
        window?.window?.let { configureImeWindow(it) }
        refreshFallbackBottomInset()
        if (lifecycleRegistry.currentState < Lifecycle.State.STARTED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        }
        if (lifecycleRegistry.currentState < Lifecycle.State.RESUMED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
    }

    override fun onWindowHidden() {
        voiceHelper.stopListening()
        controller.onCursorModeEnd()
        super.onWindowHidden()
        if (lifecycleRegistry.currentState >= Lifecycle.State.RESUMED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        if (lifecycleRegistry.currentState >= Lifecycle.State.STARTED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
    }

    override fun onDestroy() {
        voiceHelper.release()
        serviceScope.cancel()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
        super.onDestroy()
    }

    private fun openSettingsScreen() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_SETTINGS)
        }
        startActivity(intent)
    }

    private fun openMicPermissionRequest() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_REQUEST_MIC, true)
        }
        startActivity(intent)
    }

    private fun launchVoiceFallbackActivity(localeTag: String) {
        val intent = Intent(this, VoiceCaptureActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            putExtra(VoiceCaptureActivity.EXTRA_LANGUAGE_TAG, localeTag)
        }
        runCatching { startActivity(intent) }
    }

    private fun commonPrefixLength(a: String, b: String): Int {
        val minLen = minOf(a.length, b.length)
        var i = 0
        while (i < minLen && a[i] == b[i]) {
            i++
        }
        return i
    }
}
