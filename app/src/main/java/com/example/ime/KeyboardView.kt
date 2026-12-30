package com.example.ime

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.inputmethod.EditorInfo
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.ui.theme.LocalKeyboardColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private data class ActiveKeyPopup(
    val label: String,
    val keyRectInRoot: Rect,
)

/**
 * Giao diện bàn phím HMB Keyboard (Material 3, nền xám nổi bật từng phím):
 * - Đúng 1 hàng duy nhất trên hàng phím số (mở rộng công cụ inline + gợi ý từ + nút Micro)
 * - Không hiển thị chữ ư gợi ý trên phím W (vẫn giữ nguyên quy tắc Telex w → ư)
 * - Vuốt trái phím Backspace để xóa nhiều từ giống Gboard
 * - Ấn giữ lâu trên bàn phím để kích hoạt trackpad di chuyển con trỏ tự do 2D (trái/phải/lên/xuống)
 * - Vuốt ngang phím Space để đổi ngôn ngữ VI/EN
 * - Hỗ trợ chỉnh kích thước bàn phím và thêm nút ngôn ngữ / dấu nháy đơn quanh Space
 */
@Composable
fun VKeyKeyboardView(
    uiState: KeyboardUiState,
    settings: KeyboardSettings,
    imeAction: Int = EditorInfo.IME_ACTION_NONE,
    applyNavigationBarInsets: Boolean = true,
    systemBottomInset: Dp = 0.dp,
    onChar: (String) -> Unit,
    onInsertRawText: (String) -> Unit = onChar,
    onBackspace: () -> Unit,
    onPreviewDeleteWords: (Int) -> Unit = {},
    onDeleteWords: (Int) -> Unit = { repeat(it) { onBackspace() } },
    onCursorModeStart: () -> Unit = {},
    onMoveCursor: (CursorDirection) -> Unit = {},
    onCursorModeEnd: () -> Unit = {},
    onSpace: () -> Unit,
    onEnter: () -> Unit,
    onShift: () -> Unit,
    onPageChange: (KeyboardPage) -> Unit,
    onPanelChange: (KeyboardPanel) -> Unit = {},
    onToggleLanguage: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSuggestionClick: (String) -> Unit = {},
    onVoiceClick: () -> Unit = {},
    onStopVoice: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onSwitchKeyboard: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val kbColors = LocalKeyboardColors.current
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    var rootBounds by remember { mutableStateOf(Rect.Zero) }
    var keysBoxBounds by remember { mutableStateOf(Rect.Zero) }
    var spaceBarBounds by remember { mutableStateOf(Rect.Zero) }
    val letterKeyBounds = remember { mutableStateMapOf<String, Rect>() }
    var activePopup by remember { mutableStateOf<ActiveKeyPopup?>(null) }
    var toolsExpanded by remember { mutableStateOf(false) }

    // 2D Cursor trackpad state
    var cursorModeActive by remember { mutableStateOf(false) }
    // Backspace swipe-delete badge state
    var swipeDeleteWords by remember { mutableIntStateOf(0) }
    val currentPage by rememberUpdatedState(uiState.page)

    val triggerHaptic = rememberUpdatedState {
        if (settings.hapticFeedback) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }
    val triggerStrongHaptic = rememberUpdatedState {
        if (settings.hapticFeedback) {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }
    val triggerCursorTick = rememberUpdatedState {
        if (settings.hapticFeedback) {
            val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                HapticFeedbackConstants.TEXT_HANDLE_MOVE
            } else {
                HapticFeedbackConstants.KEYBOARD_TAP
            }
            view.performHapticFeedback(constant)
        }
    }

    val currentOnCursorModeStart by rememberUpdatedState(onCursorModeStart)
    val currentOnMoveCursor by rememberUpdatedState(onMoveCursor)
    val currentOnCursorModeEnd by rememberUpdatedState(onCursorModeEnd)
    val currentOnPreviewDeleteWords by rememberUpdatedState(onPreviewDeleteWords)
    val currentIsListening by rememberUpdatedState(uiState.isListening)
    val currentOnStopVoice by rememberUpdatedState(onStopVoice)

    val stopVoiceIfActive: () -> Unit = {
        if (currentIsListening) {
            currentOnStopVoice()
        }
    }

    val scale = settings.keyboardSizeScale.coerceIn(0.82f, 1.25f)
    val numberRowHeight = (38f * scale).dp
    val keyHeight = ((if (settings.showNumberRow) 44f else 48f) * scale).dp
    val bottomRowHeight = (48f * scale).dp
    val rowGap = (7f * scale).dp
    val estimatedGridHeight = (
        (if (settings.showNumberRow) numberRowHeight + 6.dp else 0.dp) +
            keyHeight * 3 +
            bottomRowHeight +
            rowGap * 3 + 12.dp
        )

    // iOS-like responsive trackpad tuning: short thumb movement, smooth acceleration
    val cursorStepXPx = with(density) { 6.5.dp.toPx() }
    val cursorStepYPx = with(density) { 15.dp.toPx() }
    val moveSlopPx = with(density) { 10.dp.toPx() }

    val containerModifier = modifier
        .fillMaxWidth()
        .background(kbColors.background)
        .onGloballyPositioned { coords ->
            rootBounds = coords.boundsInRoot()
        }

    Box(modifier = containerModifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
        ) {
            // Single compact row above number row
            KeyboardTopBar(
                uiState = uiState,
                showSuggestions = settings.showSuggestions,
                isExpanded = toolsExpanded,
                onToggleExpanded = {
                    triggerHaptic.value()
                    if (uiState.activePanel != KeyboardPanel.KEYS) {
                        onPanelChange(KeyboardPanel.KEYS)
                        toolsExpanded = false
                    } else {
                        toolsExpanded = !toolsExpanded
                    }
                },
                onOpenSettings = {
                    triggerHaptic.value()
                    toolsExpanded = false
                    onOpenSettings()
                },
                onUndo = {
                    triggerHaptic.value()
                    stopVoiceIfActive()
                    onUndo()
                },
                onRedo = {
                    triggerHaptic.value()
                    stopVoiceIfActive()
                    onRedo()
                },
                onOpenClipboard = {
                    triggerHaptic.value()
                    val next = if (uiState.activePanel == KeyboardPanel.CLIPBOARD) {
                        KeyboardPanel.KEYS
                    } else {
                        KeyboardPanel.CLIPBOARD
                    }
                    onPanelChange(next)
                    if (next != KeyboardPanel.KEYS) toolsExpanded = false
                },
                onOpenEmoji = {
                    triggerHaptic.value()
                    val next = if (uiState.activePanel == KeyboardPanel.EMOJI) {
                        KeyboardPanel.KEYS
                    } else {
                        KeyboardPanel.EMOJI
                    }
                    onPanelChange(next)
                    if (next != KeyboardPanel.KEYS) toolsExpanded = false
                },
                onSwitchKeyboard = {
                    triggerHaptic.value()
                    toolsExpanded = false
                    onSwitchKeyboard()
                },
                onSuggestionClick = { word ->
                    triggerHaptic.value()
                    stopVoiceIfActive()
                    onSuggestionClick(word)
                },
                onVoiceClick = {
                    triggerHaptic.value()
                    toolsExpanded = false
                    onVoiceClick()
                },
            )

            HorizontalDivider(thickness = 0.5.dp, color = kbColors.divider)

            when (uiState.activePanel) {
                KeyboardPanel.CLIPBOARD -> ClipboardPanel(
                    panelHeight = estimatedGridHeight,
                    onPasteText = { text ->
                        triggerHaptic.value()
                        stopVoiceIfActive()
                        onInsertRawText(text)
                        onPanelChange(KeyboardPanel.KEYS)
                    },
                    onBackToKeys = {
                        triggerHaptic.value()
                        onPanelChange(KeyboardPanel.KEYS)
                    },
                )

                KeyboardPanel.EMOJI -> EmojiPanel(
                    panelHeight = estimatedGridHeight,
                    onEmojiSelected = { emoji ->
                        triggerHaptic.value()
                        stopVoiceIfActive()
                        onInsertRawText(emoji)
                    },
                    onBackspace = {
                        triggerHaptic.value()
                        stopVoiceIfActive()
                        onBackspace()
                    },
                    onBackToKeys = {
                        triggerHaptic.value()
                        onPanelChange(KeyboardPanel.KEYS)
                    },
                )

                KeyboardPanel.KEYS -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            keysBoxBounds = coords.boundsInRoot()
                        }
                        .pointerInput(cursorStepXPx, cursorStepYPx) {
                            // Monitors pointer in Initial pass; ONLY letter keys (on LETTERS page) and Space Bar enter 2D cursor mode
                            awaitEachGesture {
                                val down = awaitFirstDown(
                                    requireUnconsumed = false,
                                    pass = PointerEventPass.Initial,
                                )
                                val downInRoot = keysBoxBounds.topLeft + down.position
                                val isOnSpace = !spaceBarBounds.isEmpty && spaceBarBounds.contains(downInRoot)
                                val isOnLetter = currentPage == KeyboardPage.LETTERS &&
                                    letterKeyBounds.values.any { !it.isEmpty && it.contains(downInRoot) }
                                if (!isOnSpace && !isOnLetter) {
                                    return@awaitEachGesture
                                }

                                var movedBeforeHold = false
                                var active2D = false
                                var released = false
                                var lastX = down.position.x
                                var lastY = down.position.y
                                var lastTimeMs = down.uptimeMillis
                                var lastHapticMs = 0L
                                var accX = 0f
                                var accY = 0f

                                val holdJob = scope.launch {
                                    delay(280L)
                                    // Don't hijack active drag or backspace swipe-delete
                                    if (!released && !movedBeforeHold && swipeDeleteWords == 0) {
                                        active2D = true
                                        cursorModeActive = true
                                        activePopup = null
                                        currentOnCursorModeStart()
                                        triggerStrongHaptic.value()
                                    }
                                }

                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        released = true
                                        break
                                    }
                                    val dx = change.position.x - lastX
                                    val dy = change.position.y - lastY
                                    val dt = (change.uptimeMillis - lastTimeMs).coerceAtLeast(1L)
                                    lastX = change.position.x
                                    lastY = change.position.y
                                    lastTimeMs = change.uptimeMillis

                                    if (!active2D) {
                                        val distX = abs(change.position.x - down.position.x)
                                        val distY = abs(change.position.y - down.position.y)
                                        if (distX > moveSlopPx || distY > moveSlopPx) {
                                            movedBeforeHold = true
                                            holdJob.cancel()
                                        }
                                    } else {
                                        change.consume()
                                        // Smooth iOS-like velocity gain so short glides cover more text
                                        val speedDpPerMs = abs(dx) / density.density / dt.toFloat()
                                        val accelX = (1f + (speedDpPerMs * 1.4f)).coerceIn(1f, 2.2f)

                                        // Damp unintended cross-axis jitter during straight drags
                                        val dampedDx = if (abs(dy) > abs(dx) * 1.8f) dx * 0.25f else dx * accelX
                                        val dampedDy = if (abs(dx) > abs(dy) * 2.2f) dy * 0.2f else dy

                                        accX += dampedDx
                                        accY += dampedDy

                                        while (accX >= cursorStepXPx) {
                                            accX -= cursorStepXPx
                                            currentOnMoveCursor(CursorDirection.RIGHT)
                                            if (change.uptimeMillis - lastHapticMs >= 42L) {
                                                triggerCursorTick.value()
                                                lastHapticMs = change.uptimeMillis
                                            }
                                        }
                                        while (accX <= -cursorStepXPx) {
                                            accX += cursorStepXPx
                                            currentOnMoveCursor(CursorDirection.LEFT)
                                            if (change.uptimeMillis - lastHapticMs >= 42L) {
                                                triggerCursorTick.value()
                                                lastHapticMs = change.uptimeMillis
                                            }
                                        }
                                        while (accY >= cursorStepYPx) {
                                            accY -= cursorStepYPx
                                            currentOnMoveCursor(CursorDirection.DOWN)
                                            triggerCursorTick.value()
                                            lastHapticMs = change.uptimeMillis
                                        }
                                        while (accY <= -cursorStepYPx) {
                                            accY += cursorStepYPx
                                            currentOnMoveCursor(CursorDirection.UP)
                                            triggerCursorTick.value()
                                            lastHapticMs = change.uptimeMillis
                                        }
                                    }
                                }

                                holdJob.cancel()
                                if (active2D) {
                                    cursorModeActive = false
                                    currentOnCursorModeEnd()
                                }
                            }
                        },
                ) {
                    val gridAlpha by animateFloatAsState(
                        targetValue = if (cursorModeActive) 0.18f else 1f,
                        animationSpec = tween(durationMillis = 120),
                        label = "cursor_grid_alpha",
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(gridAlpha)
                            .padding(top = 6.dp),
                    ) {
                        if (settings.showNumberRow && uiState.page == KeyboardPage.LETTERS) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 3.dp),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                KeyboardLayouts.numberRow.forEach { key ->
                                    CharacterKey(
                                        displayLabel = key.label,
                                        hint = null,
                                        showBorder = settings.showKeyBorders,
                                        height = numberRowHeight,
                                        fontSizeSp = 17f * scale.coerceAtMost(1.1f),
                                        suppressClick = cursorModeActive,
                                        modifier = Modifier.weight(1f),
                                        onPressChanged = { pressed, rect ->
                                            if (cursorModeActive) {
                                                activePopup = null
                                            } else {
                                                activePopup = if (pressed && settings.showKeyPopup) {
                                                    ActiveKeyPopup(key.label, rect)
                                                } else if (!pressed && activePopup?.label == key.label) {
                                                    null
                                                } else {
                                                    activePopup
                                                }
                                            }
                                        },
                                        onClick = {
                                            triggerHaptic.value()
                                            stopVoiceIfActive()
                                            onChar(key.output)
                                        },
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                        }

                        when (uiState.page) {
                            KeyboardPage.LETTERS -> LettersGrid(
                                uiState = uiState,
                                settings = settings,
                                keyHeight = keyHeight,
                                rowGap = rowGap,
                                scale = scale,
                                suppressActions = cursorModeActive,
                                onPopupChanged = {
                                    activePopup = if (cursorModeActive) null else it
                                },
                                onLetterBoundsChanged = { keyId, rect ->
                                    letterKeyBounds[keyId] = rect
                                },
                                onChar = {
                                    triggerHaptic.value()
                                    stopVoiceIfActive()
                                    onChar(it)
                                },
                                onShift = {
                                    triggerHaptic.value()
                                    onShift()
                                },
                                onBackspace = {
                                    triggerHaptic.value()
                                    stopVoiceIfActive()
                                    onBackspace()
                                },
                                onSwipeDeleteCountChanged = { count ->
                                    if (count != swipeDeleteWords) {
                                        if (count > 0) stopVoiceIfActive()
                                        swipeDeleteWords = count
                                        currentOnPreviewDeleteWords(count)
                                        if (count > 0) triggerHaptic.value()
                                    }
                                },
                                onCommitSwipeDelete = { count ->
                                    swipeDeleteWords = 0
                                    if (count > 0) {
                                        triggerHaptic.value()
                                        stopVoiceIfActive()
                                        onDeleteWords(count)
                                    } else {
                                        currentOnPreviewDeleteWords(0)
                                    }
                                },
                            )

                            KeyboardPage.SYMBOLS_1 -> SymbolsGrid(
                                row1 = KeyboardLayouts.symbols1Row1,
                                row2 = KeyboardLayouts.symbols1Row2,
                                row3 = KeyboardLayouts.symbols1Row3,
                                pageToggleLabel = "=\\<",
                                settings = settings,
                                keyHeight = keyHeight,
                                rowGap = rowGap,
                                scale = scale,
                                suppressActions = cursorModeActive,
                                onPopupChanged = {
                                    activePopup = if (cursorModeActive) null else it
                                },
                                onChar = {
                                    triggerHaptic.value()
                                    stopVoiceIfActive()
                                    onChar(it)
                                },
                                onToggleSubSymbols = {
                                    triggerHaptic.value()
                                    onPageChange(KeyboardPage.SYMBOLS_2)
                                },
                                onBackspace = {
                                    triggerHaptic.value()
                                    stopVoiceIfActive()
                                    onBackspace()
                                },
                                onSwipeDeleteCountChanged = { count ->
                                    if (count != swipeDeleteWords) {
                                        if (count > 0) stopVoiceIfActive()
                                        swipeDeleteWords = count
                                        currentOnPreviewDeleteWords(count)
                                        if (count > 0) triggerHaptic.value()
                                    }
                                },
                                onCommitSwipeDelete = { count ->
                                    swipeDeleteWords = 0
                                    if (count > 0) {
                                        triggerHaptic.value()
                                        stopVoiceIfActive()
                                        onDeleteWords(count)
                                    } else {
                                        currentOnPreviewDeleteWords(0)
                                    }
                                },
                            )

                            KeyboardPage.SYMBOLS_2 -> SymbolsGrid(
                                row1 = KeyboardLayouts.symbols2Row1,
                                row2 = KeyboardLayouts.symbols2Row2,
                                row3 = KeyboardLayouts.symbols2Row3,
                                pageToggleLabel = "?123",
                                settings = settings,
                                keyHeight = keyHeight,
                                rowGap = rowGap,
                                scale = scale,
                                suppressActions = cursorModeActive,
                                onPopupChanged = {
                                    activePopup = if (cursorModeActive) null else it
                                },
                                onChar = {
                                    triggerHaptic.value()
                                    stopVoiceIfActive()
                                    onChar(it)
                                },
                                onToggleSubSymbols = {
                                    triggerHaptic.value()
                                    onPageChange(KeyboardPage.SYMBOLS_1)
                                },
                                onBackspace = {
                                    triggerHaptic.value()
                                    stopVoiceIfActive()
                                    onBackspace()
                                },
                                onSwipeDeleteCountChanged = { count ->
                                    if (count != swipeDeleteWords) {
                                        if (count > 0) stopVoiceIfActive()
                                        swipeDeleteWords = count
                                        currentOnPreviewDeleteWords(count)
                                        if (count > 0) triggerHaptic.value()
                                    }
                                },
                                onCommitSwipeDelete = { count ->
                                    swipeDeleteWords = 0
                                    if (count > 0) {
                                        triggerHaptic.value()
                                        stopVoiceIfActive()
                                        onDeleteWords(count)
                                    } else {
                                        currentOnPreviewDeleteWords(0)
                                    }
                                },
                            )
                        }

                        Spacer(modifier = Modifier.height(rowGap))

                        BottomActionRow(
                            uiState = uiState,
                            settings = settings,
                            imeAction = imeAction,
                            height = bottomRowHeight,
                            suppressActions = cursorModeActive,
                            onToggleSymbols = {
                                triggerHaptic.value()
                                val nextPage = if (uiState.page == KeyboardPage.LETTERS) {
                                    KeyboardPage.SYMBOLS_1
                                } else {
                                    KeyboardPage.LETTERS
                                }
                                onPageChange(nextPage)
                            },
                            onComma = {
                                triggerHaptic.value()
                                stopVoiceIfActive()
                                onChar(",")
                            },
                            onApostrophe = {
                                triggerHaptic.value()
                                stopVoiceIfActive()
                                onChar("'")
                            },
                            onPeriod = {
                                triggerHaptic.value()
                                stopVoiceIfActive()
                                onChar(".")
                            },
                            onSwipeLanguage = {
                                triggerHaptic.value()
                                onToggleLanguage()
                            },
                            onSpace = {
                                triggerHaptic.value()
                                stopVoiceIfActive()
                                onSpace()
                            },
                            onEnter = {
                                triggerHaptic.value()
                                stopVoiceIfActive()
                                onEnter()
                            },
                            onSpaceBoundsChanged = { rect ->
                                spaceBarBounds = rect
                            },
                        )
                    }
                }
            }

            // Explicit bottom spacer above Android's translucent IME navigation bar (chevron + globe)
            if (systemBottomInset > 0.dp) {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(systemBottomInset + 4.dp)
                        .background(kbColors.background),
                )
            } else if (applyNavigationBarInsets) {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .background(kbColors.background),
                )
            }
        }

        // Safe in-window floating key preview popup
        if (settings.showKeyPopup && !cursorModeActive && activePopup != null && rootBounds != Rect.Zero) {
            val popup = activePopup!!
            val popupWidthDp = 50.dp
            val popupHeightDp = 56.dp
            val popupWidthPx = with(density) { popupWidthDp.toPx() }
            val popupHeightPx = with(density) { popupHeightDp.toPx() }
            val gapPx = with(density) { 8.dp.toPx() }

            val relCenterX = popup.keyRectInRoot.center.x - rootBounds.left
            val relTopY = popup.keyRectInRoot.top - rootBounds.top
            val maxOffsetX = (rootBounds.width - popupWidthPx).coerceAtLeast(0f)
            val offsetX = (relCenterX - popupWidthPx / 2f).coerceIn(0f, maxOffsetX)
            val offsetY = (relTopY - popupHeightPx - gapPx).coerceAtLeast(0f)

            Box(
                modifier = Modifier
                    .zIndex(10f)
                    .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                    .size(width = popupWidthDp, height = popupHeightDp)
                    .shadow(elevation = 6.dp, shape = RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .background(kbColors.popupBackground)
                    .border(
                        width = 0.75.dp,
                        color = kbColors.divider,
                        shape = RoundedCornerShape(14.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = popup.label,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Medium,
                    color = kbColors.popupContent,
                )
            }
        }
    }
}

@Composable
private fun LettersGrid(
    uiState: KeyboardUiState,
    settings: KeyboardSettings,
    keyHeight: Dp,
    rowGap: Dp,
    scale: Float,
    suppressActions: Boolean,
    onPopupChanged: (ActiveKeyPopup?) -> Unit,
    onLetterBoundsChanged: (String, Rect) -> Unit = { _, _ -> },
    onChar: (String) -> Unit,
    onShift: () -> Unit,
    onBackspace: () -> Unit,
    onSwipeDeleteCountChanged: (Int) -> Unit,
    onCommitSwipeDelete: (Int) -> Unit,
) {
    val isUpper = uiState.shiftState != ShiftState.OFF

    // Row 1: Q W E R T Y U I O P (no ư hint on W key as requested)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        KeyboardLayouts.lettersRow1.forEach { key ->
            val label = if (isUpper) key.label.uppercase() else key.label
            val hint = if (!settings.showNumberRow) key.hint else null
            CharacterKey(
                displayLabel = label,
                hint = hint,
                showBorder = settings.showKeyBorders,
                height = keyHeight,
                fontSizeSp = 21f * scale.coerceAtMost(1.1f),
                suppressClick = suppressActions,
                modifier = Modifier.weight(1f),
                onBoundsChanged = { rect -> onLetterBoundsChanged(key.output, rect) },
                onPressChanged = { pressed, rect ->
                    onPopupChanged(if (pressed) ActiveKeyPopup(label, rect) else null)
                },
                onClick = { onChar(key.output) },
            )
        }
    }

    Spacer(modifier = Modifier.height(rowGap))

    // Row 2: A S D F G H J K L
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        KeyboardLayouts.lettersRow2.forEach { key ->
            val label = if (isUpper) key.label.uppercase() else key.label
            CharacterKey(
                displayLabel = label,
                hint = null,
                showBorder = settings.showKeyBorders,
                height = keyHeight,
                fontSizeSp = 21f * scale.coerceAtMost(1.1f),
                suppressClick = suppressActions,
                modifier = Modifier.weight(1f),
                onBoundsChanged = { rect -> onLetterBoundsChanged(key.output, rect) },
                onPressChanged = { pressed, rect ->
                    onPopupChanged(if (pressed) ActiveKeyPopup(label, rect) else null)
                },
                onClick = { onChar(key.output) },
            )
        }
    }

    Spacer(modifier = Modifier.height(rowGap))

    // Row 3: Shift + Z X C V B N M + Backspace
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShiftKey(
            shiftState = uiState.shiftState,
            height = keyHeight,
            suppressClick = suppressActions,
            modifier = Modifier.weight(1.48f),
            onClick = onShift,
        )

        KeyboardLayouts.lettersRow3.forEach { key ->
            val label = if (isUpper) key.label.uppercase() else key.label
            CharacterKey(
                displayLabel = label,
                hint = null,
                showBorder = settings.showKeyBorders,
                height = keyHeight,
                fontSizeSp = 21f * scale.coerceAtMost(1.1f),
                suppressClick = suppressActions,
                modifier = Modifier.weight(1f),
                onBoundsChanged = { rect -> onLetterBoundsChanged(key.output, rect) },
                onPressChanged = { pressed, rect ->
                    onPopupChanged(if (pressed) ActiveKeyPopup(label, rect) else null)
                },
                onClick = { onChar(key.output) },
            )
        }

        SwipeBackspaceKey(
            height = keyHeight,
            suppressActions = suppressActions,
            modifier = Modifier.weight(1.48f),
            onDeleteSingle = onBackspace,
            onSwipeDeleteCountChanged = onSwipeDeleteCountChanged,
            onCommitSwipeDelete = onCommitSwipeDelete,
        )
    }
}

@Composable
private fun SymbolsGrid(
    row1: List<KeySpec>,
    row2: List<KeySpec>,
    row3: List<KeySpec>,
    pageToggleLabel: String,
    settings: KeyboardSettings,
    keyHeight: Dp,
    rowGap: Dp,
    scale: Float,
    suppressActions: Boolean,
    onPopupChanged: (ActiveKeyPopup?) -> Unit,
    onChar: (String) -> Unit,
    onToggleSubSymbols: () -> Unit,
    onBackspace: () -> Unit,
    onSwipeDeleteCountChanged: (Int) -> Unit,
    onCommitSwipeDelete: (Int) -> Unit,
) {
    val kbColors = LocalKeyboardColors.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        row1.forEach { key ->
            CharacterKey(
                displayLabel = key.label,
                hint = null,
                showBorder = settings.showKeyBorders,
                height = keyHeight,
                fontSizeSp = 20f * scale.coerceAtMost(1.1f),
                suppressClick = suppressActions,
                modifier = Modifier.weight(1f),
                onPressChanged = { pressed, rect ->
                    onPopupChanged(if (pressed) ActiveKeyPopup(key.label, rect) else null)
                },
                onClick = { onChar(key.output) },
            )
        }
    }

    Spacer(modifier = Modifier.height(rowGap))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        row2.forEach { key ->
            CharacterKey(
                displayLabel = key.label,
                hint = null,
                showBorder = settings.showKeyBorders,
                height = keyHeight,
                fontSizeSp = 20f * scale.coerceAtMost(1.1f),
                suppressClick = suppressActions,
                modifier = Modifier.weight(1f),
                onPressChanged = { pressed, rect ->
                    onPopupChanged(if (pressed) ActiveKeyPopup(key.label, rect) else null)
                },
                onClick = { onChar(key.output) },
            )
        }
    }

    Spacer(modifier = Modifier.height(rowGap))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FunctionalTextKey(
            label = pageToggleLabel,
            background = kbColors.functionalKeyBackground,
            contentColor = kbColors.keyContent,
            height = keyHeight,
            suppressClick = suppressActions,
            modifier = Modifier.weight(1.48f),
            onClick = onToggleSubSymbols,
        )

        row3.forEach { key ->
            CharacterKey(
                displayLabel = key.label,
                hint = null,
                showBorder = settings.showKeyBorders,
                height = keyHeight,
                fontSizeSp = 20f * scale.coerceAtMost(1.1f),
                suppressClick = suppressActions,
                modifier = Modifier.weight(1f),
                onPressChanged = { pressed, rect ->
                    onPopupChanged(if (pressed) ActiveKeyPopup(key.label, rect) else null)
                },
                onClick = { onChar(key.output) },
            )
        }

        SwipeBackspaceKey(
            height = keyHeight,
            suppressActions = suppressActions,
            modifier = Modifier.weight(1.48f),
            onDeleteSingle = onBackspace,
            onSwipeDeleteCountChanged = onSwipeDeleteCountChanged,
            onCommitSwipeDelete = onCommitSwipeDelete,
        )
    }
}

@Composable
private fun BottomActionRow(
    uiState: KeyboardUiState,
    settings: KeyboardSettings,
    imeAction: Int,
    height: Dp,
    suppressActions: Boolean,
    onToggleSymbols: () -> Unit,
    onComma: () -> Unit,
    onApostrophe: () -> Unit,
    onPeriod: () -> Unit,
    onSwipeLanguage: () -> Unit,
    onSpace: () -> Unit,
    onEnter: () -> Unit,
    onSpaceBoundsChanged: (Rect) -> Unit = {},
) {
    val kbColors = LocalKeyboardColors.current
    val isSymbols = uiState.page != KeyboardPage.LETTERS
    val toggleLabel = if (isSymbols) "ABC" else "?123"
    val spaceLabel = if (uiState.language == KeyboardLanguage.VIETNAMESE) {
        stringResource(R.string.label_space_vi)
    } else {
        stringResource(R.string.label_space_en)
    }
    val nextSpaceLabel = if (uiState.language == KeyboardLanguage.VIETNAMESE) {
        stringResource(R.string.label_space_en)
    } else {
        stringResource(R.string.label_space_vi)
    }

    val enterIcon: ImageVector = when (imeAction) {
        EditorInfo.IME_ACTION_SEARCH -> Icons.Rounded.Search
        EditorInfo.IME_ACTION_SEND -> Icons.AutoMirrored.Rounded.Send
        EditorInfo.IME_ACTION_DONE -> Icons.Rounded.Done
        EditorInfo.IME_ACTION_NEXT, EditorInfo.IME_ACTION_GO -> Icons.AutoMirrored.Rounded.ArrowForward
        else -> Icons.AutoMirrored.Rounded.KeyboardReturn
    }

    val leftExtra = if (settings.showLangKeyLeftOfSpace) 0.95f else 0f
    val rightExtra = if (settings.showApostropheRightOfSpace) 0.95f else 0f
    val spaceWeight = (5.0f - leftExtra - rightExtra).coerceAtLeast(2.6f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FunctionalTextKey(
            label = toggleLabel,
            background = kbColors.functionalKeyBackground,
            contentColor = kbColors.keyContent,
            height = height,
            suppressClick = suppressActions,
            modifier = Modifier
                .weight(1.45f)
                .testTag("ime_symbols_key"),
            onClick = onToggleSymbols,
        )

        CharacterKey(
            displayLabel = ",",
            hint = null,
            showBorder = settings.showKeyBorders,
            height = height,
            fontSizeSp = 21f,
            suppressClick = suppressActions,
            modifier = Modifier.weight(0.9f),
            onPressChanged = { _, _ -> },
            onClick = onComma,
        )

        if (settings.showLangKeyLeftOfSpace) {
            Box(
                modifier = Modifier
                    .weight(0.95f)
                    .height(height)
                    .clip(RoundedCornerShape(8.dp))
                    .background(kbColors.functionalKeyBackground)
                    .clickable(
                        enabled = !suppressActions,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClick = onSwipeLanguage,
                    )
                    .testTag("ime_lang_left_space_key"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Language,
                    contentDescription = stringResource(R.string.cd_switch_language),
                    tint = kbColors.keyContent,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        SwipeableSpaceKey(
            label = spaceLabel,
            nextLabel = nextSpaceLabel,
            showBorder = settings.showKeyBorders,
            height = height,
            suppressActions = suppressActions,
            modifier = Modifier.weight(spaceWeight),
            onBoundsChanged = onSpaceBoundsChanged,
            onSpace = onSpace,
            onSwipeLanguage = onSwipeLanguage,
        )

        if (settings.showApostropheRightOfSpace) {
            CharacterKey(
                displayLabel = "'",
                hint = null,
                showBorder = settings.showKeyBorders,
                height = height,
                fontSizeSp = 22f,
                suppressClick = suppressActions,
                modifier = Modifier
                    .weight(0.95f)
                    .testTag("ime_apostrophe_right_space_key"),
                onPressChanged = { _, _ -> },
                onClick = onApostrophe,
            )
        }

        CharacterKey(
            displayLabel = ".",
            hint = null,
            showBorder = settings.showKeyBorders,
            height = height,
            fontSizeSp = 21f,
            suppressClick = suppressActions,
            modifier = Modifier.weight(0.9f),
            onPressChanged = { _, _ -> },
            onClick = onPeriod,
        )

        Box(
            modifier = Modifier
                .weight(1.45f)
                .height(height)
                .clip(RoundedCornerShape(24.dp))
                .background(kbColors.accentKeyBackground)
                .clickable(
                    enabled = !suppressActions,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = true, color = Color.White.copy(alpha = 0.3f)),
                    role = Role.Button,
                    onClick = onEnter,
                )
                .testTag("ime_enter_key"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = enterIcon,
                contentDescription = stringResource(R.string.cd_enter),
                tint = kbColors.accentKeyContent,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun SwipeableSpaceKey(
    label: String,
    nextLabel: String,
    showBorder: Boolean,
    height: Dp,
    suppressActions: Boolean,
    modifier: Modifier = Modifier,
    onBoundsChanged: (Rect) -> Unit = {},
    onSpace: () -> Unit,
    onSwipeLanguage: () -> Unit,
) {
    val kbColors = LocalKeyboardColors.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val swipeThresholdPx = with(density) { 24.dp.toPx() }
    val consumeSlopPx = with(density) { 6.dp.toPx() }
    val maxOffsetPx = with(density) { 28.dp.toPx() }
    val spaceDesc = stringResource(R.string.cd_space)

    var isPressed by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var rawDragPx by remember { mutableFloatStateOf(0f) }
    var switchedFlash by remember { mutableStateOf(false) }
    var switchedInCurrentGesture by remember { mutableStateOf(false) }

    val targetOffsetPx = if (isDragging) {
        (rawDragPx * 0.5f).coerceIn(-maxOffsetPx, maxOffsetPx)
    } else {
        0f
    }
    val animatedOffsetPx by animateFloatAsState(
        targetValue = targetOffsetPx,
        animationSpec = tween(durationMillis = if (isDragging) 0 else 140),
        label = "space_drag_offset",
    )

    val currentOnSpace by rememberUpdatedState(onSpace)
    val currentOnSwipe by rememberUpdatedState(onSwipeLanguage)
    val currentSuppress by rememberUpdatedState(suppressActions)

    val dragProgress = (abs(rawDragPx) / swipeThresholdPx).coerceIn(0f, 1f)
    val showNextPreview = isDragging && dragProgress > 0.35f && !switchedInCurrentGesture

    val bgColor by animateColorAsState(
        targetValue = when {
            switchedFlash -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
            isPressed -> kbColors.keyPressed
            showBorder -> kbColors.keyBackground
            else -> kbColors.keyBackground.copy(alpha = 0.65f)
        },
        animationSpec = tween(durationMillis = if (switchedFlash) 90 else 160),
        label = "space_bg",
    )

    val leftChevronAlpha = when {
        isDragging && rawDragPx < -consumeSlopPx -> (0.35f + dragProgress * 0.65f).coerceAtMost(1f)
        else -> 0.32f
    }
    val rightChevronAlpha = when {
        isDragging && rawDragPx > consumeSlopPx -> (0.35f + dragProgress * 0.65f).coerceAtMost(1f)
        else -> 0.32f
    }

    Box(
        modifier = modifier
            .height(height)
            .onGloballyPositioned { coords ->
                onBoundsChanged(coords.boundsInRoot())
            }
            .let {
                if (showBorder) {
                    it.shadow(
                        elevation = if (isPressed) 0.dp else 1.5.dp,
                        shape = RoundedCornerShape(10.dp),
                        ambientColor = kbColors.keyShadow,
                        spotColor = kbColors.keyShadow,
                    )
                } else {
                    it
                }
            }
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .semantics { contentDescription = spaceDesc }
            .pointerInput(swipeThresholdPx, consumeSlopPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    isDragging = false
                    switchedInCurrentGesture = false
                    var totalDragX = 0f
                    var switched = false
                    var lastX = down.position.x

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if (currentSuppress) {
                            switched = true
                            switchedInCurrentGesture = true
                            isDragging = false
                            rawDragPx = 0f
                            continue
                        }
                        val dx = change.position.x - lastX
                        lastX = change.position.x
                        totalDragX += dx

                        if (!switched) {
                            rawDragPx = totalDragX
                            if (abs(totalDragX) > consumeSlopPx) {
                                isDragging = true
                                change.consume()
                            }
                            if (abs(totalDragX) >= swipeThresholdPx) {
                                switched = true
                                switchedInCurrentGesture = true
                                isDragging = false
                                rawDragPx = 0f
                                change.consume()
                                currentOnSwipe()
                                switchedFlash = true
                                scope.launch {
                                    delay(220L)
                                    switchedFlash = false
                                }
                            }
                        } else {
                            change.consume()
                        }
                    }

                    isPressed = false
                    isDragging = false
                    rawDragPx = 0f
                    switchedInCurrentGesture = false
                    if (!switched && !currentSuppress) {
                        currentOnSpace()
                    }
                }
            }
            .testTag("ime_space_key"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.ChevronLeft,
            contentDescription = null,
            tint = if (isDragging && rawDragPx < -consumeSlopPx) {
                MaterialTheme.colorScheme.primary
            } else {
                kbColors.keySecondaryContent
            },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 6.dp)
                .size(14.dp)
                .alpha(leftChevronAlpha),
        )

        Text(
            text = if (showNextPreview) nextLabel else label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (switchedFlash || showNextPreview) FontWeight.SemiBold else FontWeight.Normal,
            color = if (switchedFlash || showNextPreview) {
                MaterialTheme.colorScheme.primary
            } else {
                kbColors.keySecondaryContent
            },
            maxLines = 1,
            modifier = Modifier.offset { IntOffset(animatedOffsetPx.roundToInt(), 0) },
        )

        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = if (isDragging && rawDragPx > consumeSlopPx) {
                MaterialTheme.colorScheme.primary
            } else {
                kbColors.keySecondaryContent
            },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 6.dp)
                .size(14.dp)
                .alpha(rightChevronAlpha),
        )
    }
}

/**
 * Phím Backspace kiểu Gboard:
 * - Chạm nhanh: xóa 1 ký tự
 * - Ấn giữ không kéo: tự động xóa lặp lại
 * - Kéo vuốt sang trái: tô chọn trực tiếp các từ sẽ xóa ngay trong ô nhập, thả tay để xóa một lượt (có thể Undo)
 */
@Composable
private fun SwipeBackspaceKey(
    height: Dp,
    suppressActions: Boolean,
    modifier: Modifier = Modifier,
    onDeleteSingle: () -> Unit,
    onSwipeDeleteCountChanged: (Int) -> Unit,
    onCommitSwipeDelete: (Int) -> Unit,
) {
    val kbColors = LocalKeyboardColors.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val swipeStartPx = with(density) { 16.dp.toPx() }
    val wordStepPx = with(density) { 22.dp.toPx() }

    var isPressed by remember { mutableStateOf(false) }
    var isSwipeDeleting by remember { mutableStateOf(false) }

    val currentOnSingle by rememberUpdatedState(onDeleteSingle)
    val currentOnCountChanged by rememberUpdatedState(onSwipeDeleteCountChanged)
    val currentOnCommit by rememberUpdatedState(onCommitSwipeDelete)
    val currentSuppress by rememberUpdatedState(suppressActions)

    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(8.dp))
            .background(
                when {
                    isSwipeDeleting -> kbColors.dangerHighlight.copy(alpha = 0.25f)
                    isPressed -> kbColors.functionalKeyPressed
                    else -> kbColors.functionalKeyBackground
                },
            )
            .pointerInput(swipeStartPx, wordStepPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    var draggingLeft = false
                    var wordCount = 0
                    var cancelledByRelease = false

                    val repeatJob = scope.launch {
                        delay(380L)
                        while (!draggingLeft && !cancelledByRelease && !currentSuppress) {
                            currentOnSingle()
                            delay(55L)
                        }
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            cancelledByRelease = true
                            break
                        }
                        if (currentSuppress) {
                            repeatJob.cancel()
                            continue
                        }
                        val deltaLeft = down.position.x - change.position.x
                        if (!draggingLeft && deltaLeft >= swipeStartPx) {
                            draggingLeft = true
                            isSwipeDeleting = true
                            repeatJob.cancel()
                        }
                        if (draggingLeft) {
                            change.consume()
                            val nextCount = if (deltaLeft < swipeStartPx * 0.4f) {
                                0
                            } else {
                                (((deltaLeft - swipeStartPx) / wordStepPx).toInt() + 1).coerceAtLeast(1)
                            }
                            if (nextCount != wordCount) {
                                wordCount = nextCount
                                currentOnCountChanged(wordCount)
                            }
                        }
                    }

                    repeatJob.cancel()
                    isPressed = false
                    isSwipeDeleting = false

                    if (draggingLeft) {
                        currentOnCommit(wordCount)
                    } else if (!currentSuppress) {
                        currentOnSingle()
                    }
                }
            }
            .testTag("ime_backspace_key"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.Backspace,
            contentDescription = stringResource(R.string.cd_backspace),
            tint = if (isSwipeDeleting) kbColors.dangerHighlight else kbColors.keyContent,
            modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
private fun CharacterKey(
    displayLabel: String,
    hint: String?,
    showBorder: Boolean,
    height: Dp,
    suppressClick: Boolean,
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 21f,
    onBoundsChanged: (Rect) -> Unit = {},
    onPressChanged: (Boolean, Rect) -> Unit,
    onClick: () -> Unit,
) {
    val kbColors = LocalKeyboardColors.current
    var isPressed by remember { mutableStateOf(false) }
    var keyRect by remember { mutableStateOf(Rect.Zero) }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnPressChanged by rememberUpdatedState(onPressChanged)
    val currentSuppress by rememberUpdatedState(suppressClick)

    val bgColor by animateColorAsState(
        targetValue = when {
            isPressed && !suppressClick -> kbColors.keyPressed
            showBorder -> kbColors.keyBackground
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = 70),
        label = "key_bg",
    )

    Box(
        modifier = modifier
            .height(height)
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInRoot()
                keyRect = bounds
                onBoundsChanged(bounds)
            }
            .let {
                if (showBorder) {
                    it.shadow(
                        elevation = if (isPressed) 0.dp else 1.6.dp,
                        shape = RoundedCornerShape(8.dp),
                        ambientColor = kbColors.keyShadow,
                        spotColor = kbColors.keyShadow,
                    )
                } else {
                    it
                }
            }
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    currentOnPressChanged(true, keyRect)
                    val up = waitForUpOrCancellation()
                    isPressed = false
                    currentOnPressChanged(false, keyRect)
                    if (up != null && !currentSuppress) {
                        currentOnClick()
                    }
                }
            }
            .testTag("key_${displayLabel.lowercase()}"),
        contentAlignment = Alignment.Center,
    ) {
        if (hint != null) {
            Text(
                text = hint,
                fontSize = 10.sp,
                lineHeight = 10.sp,
                color = kbColors.keySecondaryContent,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 3.dp, end = 4.dp),
            )
        }
        Text(
            text = displayLabel,
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.Normal,
            color = kbColors.keyContent,
        )
    }
}

@Composable
private fun ShiftKey(
    shiftState: ShiftState,
    height: Dp,
    suppressClick: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val kbColors = LocalKeyboardColors.current
    val bgColor = when (shiftState) {
        ShiftState.OFF -> kbColors.functionalKeyBackground
        ShiftState.ONCE -> MaterialTheme.colorScheme.primaryContainer
        ShiftState.CAPS_LOCK -> kbColors.accentKeyBackground
    }
    val tint = when (shiftState) {
        ShiftState.OFF -> kbColors.keyContent
        ShiftState.ONCE -> MaterialTheme.colorScheme.onPrimaryContainer
        ShiftState.CAPS_LOCK -> kbColors.accentKeyContent
    }

    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .clickable(
                enabled = !suppressClick,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true),
                role = Role.Button,
                onClick = onClick,
            )
            .testTag("ime_shift_key"),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.ArrowUpward,
                contentDescription = stringResource(R.string.cd_shift),
                tint = tint,
                modifier = Modifier.size(21.dp),
            )
            if (shiftState == ShiftState.CAPS_LOCK) {
                Spacer(modifier = Modifier.height(1.dp))
                Box(
                    modifier = Modifier
                        .width(12.dp)
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(tint),
                )
            }
        }
    }
}

@Composable
private fun FunctionalTextKey(
    label: String,
    background: Color,
    contentColor: Color,
    height: Dp,
    suppressClick: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .clickable(
                enabled = !suppressClick,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true),
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = contentColor,
        )
    }
}
