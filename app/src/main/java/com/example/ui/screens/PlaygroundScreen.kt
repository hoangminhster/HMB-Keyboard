package com.example.ui.screens

import android.Manifest
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ime.CursorDirection
import com.example.ime.CursorPreviewState
import com.example.ime.KeyboardController
import com.example.ime.KeyboardSettings
import com.example.ime.TextOutputBridge
import com.example.ime.VKeyKeyboardView
import com.example.ime.VoiceCaptureActivity
import com.example.ime.VoiceInputHelper
import com.example.ime.VoiceResultBus
import com.example.util.ImeActivationStatus
import com.example.util.ImeStatusHelper
import kotlinx.coroutines.awaitCancellation

@OptIn(ExperimentalComposeUiApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PlaygroundScreen(
    settings: KeyboardSettings,
    status: ImeActivationStatus,
    onOpenSettingsTab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var fieldValue by remember { mutableStateOf(TextFieldValue("")) }
    var showPreviewKeyboard by remember { mutableStateOf(true) }
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var preferredCursorX by remember { mutableStateOf<Float?>(null) }
    val fieldInteractionSource = remember { MutableInteractionSource() }

    val settingsState = remember { mutableStateOf(settings) }
    settingsState.value = settings

    val bridge = remember {
        object : TextOutputBridge {
            override fun getTextBeforeCursor(maxChars: Int): String {
                val cursor = fieldValue.selection.end.coerceIn(0, fieldValue.text.length)
                val start = (cursor - maxChars).coerceAtLeast(0)
                return fieldValue.text.substring(start, cursor)
            }

            override fun replaceBeforeCursor(deleteCount: Int, newText: String) {
                preferredCursorX = null
                val text = fieldValue.text
                val cursor = fieldValue.selection.max.coerceIn(0, text.length)
                val deleteStart = (cursor - deleteCount).coerceAtLeast(0)
                val updated = text.substring(0, deleteStart) + newText + text.substring(cursor)
                val nextCursor = deleteStart + newText.length
                fieldValue = TextFieldValue(
                    text = updated,
                    selection = TextRange(nextCursor),
                )
            }

            override fun commitText(text: String) {
                preferredCursorX = null
                val full = fieldValue.text
                val start = fieldValue.selection.min.coerceIn(0, full.length)
                val end = fieldValue.selection.max.coerceIn(0, full.length)
                val updated = full.substring(0, start) + text + full.substring(end)
                val nextCursor = start + text.length
                fieldValue = TextFieldValue(
                    text = updated,
                    selection = TextRange(nextCursor),
                )
            }

            override fun deleteBackward() {
                preferredCursorX = null
                val full = fieldValue.text
                val start = fieldValue.selection.min.coerceIn(0, full.length)
                val end = fieldValue.selection.max.coerceIn(0, full.length)
                if (start != end) {
                    val updated = full.substring(0, start) + full.substring(end)
                    fieldValue = TextFieldValue(updated, TextRange(start))
                } else if (start > 0) {
                    val updated = full.substring(0, start - 1) + full.substring(end)
                    fieldValue = TextFieldValue(updated, TextRange(start - 1))
                }
            }

            override fun performEnter() {
                commitText("\n")
            }

            override fun replaceEntireSessionText(previousText: String, targetText: String) {
                preferredCursorX = null
                val full = fieldValue.text
                val cursor = fieldValue.selection.end.coerceIn(0, full.length)
                val start = (cursor - previousText.length).coerceAtLeast(0)
                val updated = full.substring(0, start) + targetText + full.substring(cursor)
                val nextCursor = start + targetText.length
                fieldValue = TextFieldValue(updated, TextRange(nextCursor))
            }

            override fun getCursorPreview(direction: CursorDirection?): CursorPreviewState {
                val text = fieldValue.text
                val current = fieldValue.selection.end.coerceIn(0, text.length)
                return KeyboardController.buildCursorPreview(text, current, direction)
            }

            override fun moveCursor(direction: CursorDirection): CursorPreviewState {
                val text = fieldValue.text
                val current = fieldValue.selection.end.coerceIn(0, text.length)
                val layout = textLayoutResult

                val next = when (direction) {
                    CursorDirection.LEFT -> {
                        preferredCursorX = null
                        (current - 1).coerceAtLeast(0)
                    }
                    CursorDirection.RIGHT -> {
                        preferredCursorX = null
                        (current + 1).coerceAtMost(text.length)
                    }
                    CursorDirection.UP -> {
                        if (layout != null && text.isNotEmpty()) {
                            val line = layout.getLineForOffset(current)
                            if (line > 0) {
                                val targetX = preferredCursorX ?: layout.getCursorRect(current).left.also {
                                    preferredCursorX = it
                                }
                                val targetLine = line - 1
                                val targetY = (layout.getLineTop(targetLine) + layout.getLineBottom(targetLine)) / 2f
                                layout.getOffsetForPosition(Offset(targetX, targetY)).coerceIn(0, text.length)
                            } else {
                                current
                            }
                        } else {
                            KeyboardController.compute2DCursorOffset(text, current, direction)
                        }
                    }
                    CursorDirection.DOWN -> {
                        if (layout != null && text.isNotEmpty()) {
                            val line = layout.getLineForOffset(current)
                            if (line < layout.lineCount - 1) {
                                val targetX = preferredCursorX ?: layout.getCursorRect(current).left.also {
                                    preferredCursorX = it
                                }
                                val targetLine = line + 1
                                val targetY = (layout.getLineTop(targetLine) + layout.getLineBottom(targetLine)) / 2f
                                layout.getOffsetForPosition(Offset(targetX, targetY)).coerceIn(0, text.length)
                            } else {
                                current
                            }
                        } else {
                            KeyboardController.compute2DCursorOffset(text, current, direction)
                        }
                    }
                }
                fieldValue = fieldValue.copy(selection = TextRange(next))
                return KeyboardController.buildCursorPreview(text, next, direction)
            }

            override fun getSelectionEnd(): Int {
                return fieldValue.selection.max.coerceIn(0, fieldValue.text.length)
            }

            override fun setSelectionRange(start: Int, end: Int) {
                preferredCursorX = null
                val len = fieldValue.text.length
                fieldValue = fieldValue.copy(
                    selection = TextRange(start.coerceIn(0, len), end.coerceIn(0, len)),
                )
            }
        }
    }

    val previewController = remember {
        KeyboardController(
            bridge = bridge,
            settingsProvider = { settingsState.value },
        )
    }

    val micDeniedMsg = stringResource(R.string.msg_mic_permission_needed)
    val voiceUnavailableMsg = stringResource(R.string.msg_voice_unavailable)
    val voiceErrorMsg = stringResource(R.string.msg_voice_error)
    val voiceNetworkMsg = stringResource(R.string.msg_voice_network_error)
    val voiceAudioMsg = stringResource(R.string.msg_voice_audio_error)
    val voiceLangFallbackMsg = stringResource(R.string.msg_voice_lang_missing)

    var awaitingVoiceFallback by remember { mutableStateOf(false) }

    LaunchedEffect(awaitingVoiceFallback) {
        if (!awaitingVoiceFallback) return@LaunchedEffect
        VoiceResultBus.results.collect { spoken ->
            if (awaitingVoiceFallback) {
                awaitingVoiceFallback = false
                previewController.onInsertFormattedVoiceResult(spoken)
            }
        }
    }
    LaunchedEffect(awaitingVoiceFallback) {
        if (!awaitingVoiceFallback) return@LaunchedEffect
        VoiceResultBus.errors.collect { err ->
            if (awaitingVoiceFallback) {
                awaitingVoiceFallback = false
                previewController.onSetStatusBanner(err)
            }
        }
    }

    val voiceHelper = remember {
        VoiceInputHelper(
            context = context,
            onStateChanged = previewController::onSetListening,
            onAudioLevel = previewController::onSetAudioLevel,
            onSessionStarted = previewController::onStartVoiceSession,
            onPartialText = previewController::onVoicePartialText,
            onResultText = previewController::onVoiceSegmentFinal,
            onSessionEnded = previewController::onFinishVoiceSession,
            onErrorMessage = { error ->
                val message = when (error) {
                    VoiceInputHelper.VoiceError.PERMISSION_DENIED -> micDeniedMsg
                    VoiceInputHelper.VoiceError.UNAVAILABLE -> voiceUnavailableMsg
                    VoiceInputHelper.VoiceError.NETWORK -> voiceNetworkMsg
                    VoiceInputHelper.VoiceError.AUDIO -> voiceAudioMsg
                    VoiceInputHelper.VoiceError.NO_MATCH -> voiceErrorMsg
                    VoiceInputHelper.VoiceError.LANGUAGE_FALLBACK -> voiceLangFallbackMsg
                }
                previewController.onSetStatusBanner(message)
            },
            onFallbackToSystemDialog = { localeTag ->
                awaitingVoiceFallback = true
                val intent = Intent(context, VoiceCaptureActivity::class.java).apply {
                    putExtra(VoiceCaptureActivity.EXTRA_LANGUAGE_TAG, localeTag)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(intent) }.onFailure {
                    awaitingVoiceFallback = false
                    previewController.onSetStatusBanner(voiceUnavailableMsg)
                }
            },
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            voiceHelper.startListening(previewController.uiState.value.language)
        } else {
            previewController.onSetStatusBanner(micDeniedMsg)
        }
    }

    DisposableEffect(Unit) {
        onDispose { voiceHelper.release() }
    }

    LaunchedEffect(settings.defaultLanguage, settings.showSuggestions) {
        previewController.syncWithEditorStart(settings.defaultLanguage)
        previewController.refreshSuggestions()
    }

    val previewUiState by previewController.uiState.collectAsState()

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.playground_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.playground_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (status.isReady) {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (status.isReady) Icons.Rounded.CheckCircle else Icons.Outlined.Info,
                            contentDescription = null,
                            tint = if (status.isReady) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (status.isReady) {
                                stringResource(R.string.playground_active_ime_banner)
                            } else {
                                stringResource(R.string.playground_not_active_banner)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (status.isReady) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                        )
                    }
                }

                // BasicTextField wrapped in OutlinedTextFieldDefaults.DecorationBox gives us real TextLayoutResult
                // for pixel-accurate visual wrapped-row UP/DOWN cursor movement identical to iOS!
                val isCursorDragging = previewUiState.cursorPreview != null
                val fieldColors = if (isCursorDragging) {
                    OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.primary,
                        focusedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                        unfocusedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                    )
                } else {
                    OutlinedTextFieldDefaults.colors()
                }

                InterceptPlatformTextInput(
                    interceptor = { _, _ -> awaitCancellation() },
                ) {
                    BasicTextField(
                        value = fieldValue,
                        onValueChange = { updated ->
                            preferredCursorX = null
                            fieldValue = updated
                            val cursor = updated.selection.end.coerceIn(0, updated.text.length)
                            previewController.syncTrackedTextFromExternal(updated.text.substring(0, cursor))
                        },
                        onTextLayout = { layout ->
                            textLayoutResult = layout
                        },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        minLines = 3,
                        maxLines = 5,
                        interactionSource = fieldInteractionSource,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 96.dp)
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused && !showPreviewKeyboard) {
                                    showPreviewKeyboard = true
                                }
                            }
                            .testTag("playground_text_field"),
                        decorationBox = { innerTextField ->
                            OutlinedTextFieldDefaults.DecorationBox(
                                value = fieldValue.text,
                                innerTextField = innerTextField,
                                enabled = true,
                                singleLine = false,
                                visualTransformation = VisualTransformation.None,
                                interactionSource = fieldInteractionSource,
                                label = {
                                    Text(
                                        if (isCursorDragging) {
                                            stringResource(R.string.label_cursor_mode)
                                        } else {
                                            stringResource(R.string.playground_input_label)
                                        },
                                    )
                                },
                                placeholder = { Text(stringResource(R.string.playground_input_placeholder)) },
                                trailingIcon = {
                                    if (fieldValue.text.isNotEmpty()) {
                                        IconButton(
                                            onClick = {
                                                preferredCursorX = null
                                                fieldValue = TextFieldValue("")
                                                previewController.onClearAll("")
                                            },
                                            modifier = Modifier.testTag("playground_clear_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Clear,
                                                contentDescription = stringResource(R.string.playground_clear),
                                            )
                                        }
                                    }
                                },
                                colors = fieldColors,
                                container = {
                                    OutlinedTextFieldDefaults.Container(
                                        enabled = true,
                                        isError = false,
                                        interactionSource = fieldInteractionSource,
                                        colors = fieldColors,
                                        shape = RoundedCornerShape(16.dp),
                                    )
                                },
                            )
                        },
                    )
                }

                // Redesigned gesture tips card
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.playground_tips_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            TextButton(
                                onClick = { showPreviewKeyboard = !showPreviewKeyboard },
                                modifier = Modifier.testTag("toggle_preview_keyboard_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Keyboard,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (showPreviewKeyboard) {
                                        stringResource(R.string.playground_preview_toggle_hide)
                                    } else {
                                        stringResource(R.string.playground_preview_toggle_show)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        GestureTipRow(
                            icon = Icons.Rounded.OpenWith,
                            title = stringResource(R.string.playground_tip_cursor_title),
                            description = stringResource(R.string.playground_tip_cursor_desc),
                        )
                        GestureTipRow(
                            icon = Icons.AutoMirrored.Rounded.Backspace,
                            title = stringResource(R.string.playground_tip_backspace_title),
                            description = stringResource(R.string.playground_tip_backspace_desc),
                        )
                        GestureTipRow(
                            icon = Icons.Rounded.SwapHoriz,
                            title = stringResource(R.string.playground_tip_space_title),
                            description = stringResource(R.string.playground_tip_space_desc),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = showPreviewKeyboard) {
            Card(
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)),
            ) {
                VKeyKeyboardView(
                    uiState = previewUiState,
                    settings = settings,
                    applyNavigationBarInsets = false,
                    onChar = previewController::onKeyChar,
                    onInsertRawText = { previewController.onInsertRawText(it) },
                    onBackspace = previewController::onBackspace,
                    onPreviewDeleteWords = previewController::onPreviewDeleteWords,
                    onDeleteWords = previewController::onDeleteWords,
                    onCursorModeStart = {
                        preferredCursorX = null
                        previewController.onCursorModeStart()
                    },
                    onMoveCursor = previewController::onMoveCursor,
                    onCursorModeEnd = {
                        preferredCursorX = null
                        previewController.onCursorModeEnd()
                    },
                    onSpace = previewController::onSpace,
                    onEnter = previewController::onEnter,
                    onShift = previewController::onShift,
                    onPageChange = previewController::onTogglePage,
                    onPanelChange = previewController::onSetPanel,
                    onToggleLanguage = previewController::onToggleLanguage,
                    onUndo = { previewController.onUndo() },
                    onRedo = { previewController.onRedo() },
                    onSuggestionClick = previewController::onAcceptSuggestion,
                    onVoiceClick = {
                        if (voiceHelper.hasAudioPermission()) {
                            voiceHelper.toggleListening(previewController.uiState.value.language)
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onStopVoice = { voiceHelper.stopListening() },
                    onOpenSettings = onOpenSettingsTab,
                    onSwitchKeyboard = { ImeStatusHelper.showInputMethodPicker(context) },
                )
            }
        }
    }
}

@Composable
private fun GestureTipRow(
    icon: ImageVector,
    title: String,
    description: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(16.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
