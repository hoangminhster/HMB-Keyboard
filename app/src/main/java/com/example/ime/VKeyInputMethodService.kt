package com.example.ime

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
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
import com.example.ui.theme.VKeyTheme

/**
 * Dịch vụ bàn phím hệ thống Android (InputMethodService) hiển thị giao diện Jetpack Compose HMB Keyboard.
 */
class VKeyInputMethodService :
    InputMethodService(),
    LifecycleOwner,
    SavedStateRegistryOwner,
    ViewModelStoreOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store

    private lateinit var preferences: KeyboardPreferences
    private lateinit var controller: KeyboardController
    private lateinit var voiceHelper: VoiceInputHelper

    private var currentImeAction: Int = EditorInfo.IME_ACTION_NONE
    private var isInternalEdit: Boolean = false

    private val inputBridge = object : TextOutputBridge {
        override fun getTextBeforeCursor(maxChars: Int): String {
            return currentInputConnection?.getTextBeforeCursor(maxChars, 0)?.toString().orEmpty()
        }

        override fun replaceBeforeCursor(deleteCount: Int, newText: String) {
            val ic = currentInputConnection ?: return
            isInternalEdit = true
            ic.beginBatchEdit()
            try {
                if (deleteCount > 0) {
                    ic.deleteSurroundingText(deleteCount, 0)
                }
                if (newText.isNotEmpty()) {
                    ic.commitText(newText, 1)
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

        override fun moveCursor(direction: CursorDirection) {
            val ic = currentInputConnection ?: return
            val keyCode = when (direction) {
                CursorDirection.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
                CursorDirection.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
                CursorDirection.UP -> KeyEvent.KEYCODE_DPAD_UP
                CursorDirection.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
            }
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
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
            onResultText = { spoken -> controller.onInsertRawText(spoken, appendSpaceIfWord = true) },
            onErrorMessage = { error ->
                when (error) {
                    VoiceInputHelper.VoiceError.PERMISSION_DENIED -> {
                        controller.onSetStatusBanner(getString(R.string.msg_mic_permission_needed))
                        openMicPermissionRequest()
                    }
                    VoiceInputHelper.VoiceError.UNAVAILABLE -> {
                        controller.onSetStatusBanner(getString(R.string.msg_voice_unavailable))
                    }
                    VoiceInputHelper.VoiceError.RECOGNITION_FAILED -> {
                        controller.onSetStatusBanner(getString(R.string.msg_voice_error))
                    }
                }
            },
        )
    }

    override fun onCreateInputView(): View {
        window?.window?.decorView?.let { decorView ->
            decorView.setViewTreeLifecycleOwner(this)
            decorView.setViewTreeSavedStateRegistryOwner(this)
            decorView.setViewTreeViewModelStoreOwner(this)
        }

        return ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@VKeyInputMethodService)
            setViewTreeSavedStateRegistryOwner(this@VKeyInputMethodService)
            setViewTreeViewModelStoreOwner(this@VKeyInputMethodService)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(lifecycle))
            setContent {
                val settings by preferences.settings.collectAsState()
                val uiState by controller.uiState.collectAsState()
                VKeyTheme(themeMode = settings.themeMode) {
                    VKeyKeyboardView(
                        uiState = uiState,
                        settings = settings,
                        imeAction = currentImeAction,
                        applyNavigationBarInsets = true,
                        onChar = controller::onKeyChar,
                        onInsertRawText = { controller.onInsertRawText(it) },
                        onBackspace = controller::onBackspace,
                        onDeleteWords = controller::onDeleteWords,
                        onMoveCursor = controller::onMoveCursor,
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
                        onOpenSettings = ::openSettingsScreen,
                    )
                }
            }
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        currentImeAction = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        if (currentImeAction == EditorInfo.IME_ACTION_NONE && info != null) {
            val noEnterAction = (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
            if (noEnterAction) {
                currentImeAction = EditorInfo.IME_ACTION_NONE
            }
        }
        controller.syncWithEditorStart(preferences.current.defaultLanguage)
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
        if (!isInternalEdit) {
            val before = currentInputConnection?.getTextBeforeCursor(500, 0)?.toString().orEmpty()
            controller.syncTrackedTextFromExternal(before)
        }
    }

    override fun onWindowShown() {
        super.onWindowShown()
        if (lifecycleRegistry.currentState < Lifecycle.State.STARTED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        }
        if (lifecycleRegistry.currentState < Lifecycle.State.RESUMED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
    }

    override fun onWindowHidden() {
        voiceHelper.stopListening()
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

    private fun commonPrefixLength(a: String, b: String): Int {
        val minLen = minOf(a.length, b.length)
        var i = 0
        while (i < minLen && a[i] == b[i]) {
            i++
        }
        return i
    }
}
