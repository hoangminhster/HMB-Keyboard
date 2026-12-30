package com.example.ime

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.SentimentSatisfied
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R
import com.example.ui.theme.LocalKeyboardColors
import kotlin.math.abs
import kotlin.math.sin

/**
 * Hàng duy nhất phía trên hàng phím số (48.dp):
 * - Mép trái: nút mở rộng nhanh các nút [Cài đặt, Undo, Redo, Clipboard, Emoji, Chọn bàn phím] ngay TRONG hàng này
 * - Giữa: các từ gợi ý tiếng Việt / tiếng Anh (khi đang thu gọn) hoặc trạng thái lắng nghe giọng nói
 * - Mép phải: nút Micro chuyển giọng nói thành văn bản giống Gboard
 */
@Composable
fun KeyboardTopBar(
    uiState: KeyboardUiState,
    showSuggestions: Boolean,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onOpenSettings: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onOpenClipboard: () -> Unit,
    onOpenEmoji: () -> Unit,
    onSwitchKeyboard: () -> Unit = {},
    onSuggestionClick: (String) -> Unit,
    onVoiceClick: () -> Unit,
) {
    val kbColors = LocalKeyboardColors.current
    val isSubPanelOpen = uiState.activePanel != KeyboardPanel.KEYS
    val expandDesc = stringResource(
        when {
            isSubPanelOpen -> R.string.cd_back_to_keyboard
            isExpanded -> R.string.cd_collapse_tools
            else -> R.string.cd_expand_tools
        },
    )
    val micDesc = stringResource(
        if (uiState.isListening) R.string.cd_voice_stop else R.string.cd_voice_input,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(kbColors.toolbarBackground)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left menu toggle button (becomes Back button when Clipboard/Emoji panel is open)
        IconButton(
            onClick = onToggleExpanded,
            modifier = Modifier.testTag("ime_expand_tools_button"),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(if (isExpanded && !isSubPanelOpen) kbColors.accentKeyBackground else kbColors.pillBackground),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = when {
                        isSubPanelOpen -> Icons.AutoMirrored.Rounded.ArrowBack
                        isExpanded -> Icons.Rounded.Close
                        else -> Icons.Rounded.GridView
                    },
                    contentDescription = expandDesc,
                    tint = if (isExpanded && !isSubPanelOpen) kbColors.accentKeyContent else kbColors.keyContent,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        // Center area: either inline expanded tools OR suggestions / listening banner
        AnimatedContent(
            targetState = when {
                isExpanded -> 0
                uiState.isListening -> 1
                uiState.statusBanner != null -> 2
                else -> 3
            },
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            modifier = Modifier.weight(1f),
            label = "topbar_center_content",
        ) { mode ->
            when (mode) {
                0 -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompactToolbarIconButton(
                        icon = Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.cd_open_settings),
                        tint = kbColors.keyContent,
                        enabled = true,
                        testTag = "ime_settings_button",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenSettings,
                    )

                    CompactToolbarIconButton(
                        icon = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = stringResource(R.string.cd_undo),
                        tint = if (uiState.canUndo) kbColors.keyContent else kbColors.keySecondaryContent.copy(alpha = 0.35f),
                        enabled = uiState.canUndo,
                        testTag = "ime_undo_button",
                        modifier = Modifier.weight(1f),
                        onClick = onUndo,
                    )

                    CompactToolbarIconButton(
                        icon = Icons.AutoMirrored.Rounded.Redo,
                        contentDescription = stringResource(R.string.cd_redo),
                        tint = if (uiState.canRedo) kbColors.keyContent else kbColors.keySecondaryContent.copy(alpha = 0.35f),
                        enabled = uiState.canRedo,
                        testTag = "ime_redo_button",
                        modifier = Modifier.weight(1f),
                        onClick = onRedo,
                    )

                    CompactToolbarIconButton(
                        icon = Icons.Outlined.ContentPaste,
                        contentDescription = stringResource(R.string.cd_clipboard),
                        tint = if (uiState.activePanel == KeyboardPanel.CLIPBOARD) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            kbColors.keyContent
                        },
                        enabled = true,
                        testTag = "ime_clipboard_button",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenClipboard,
                    )

                    CompactToolbarIconButton(
                        icon = Icons.Outlined.SentimentSatisfied,
                        contentDescription = stringResource(R.string.cd_emoji),
                        tint = if (uiState.activePanel == KeyboardPanel.EMOJI) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            kbColors.keyContent
                        },
                        enabled = true,
                        testTag = "ime_emoji_button",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenEmoji,
                    )

                    CompactToolbarIconButton(
                        icon = Icons.Rounded.Keyboard,
                        contentDescription = stringResource(R.string.cd_switch_keyboard),
                        tint = kbColors.keyContent,
                        enabled = true,
                        testTag = "ime_switch_keyboard_button",
                        modifier = Modifier.weight(1f),
                        onClick = onSwitchKeyboard,
                    )
                }

                1 -> VoiceWaveformBar(
                    audioLevel = uiState.audioLevel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                )

                2 -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = uiState.statusBanner.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = kbColors.keySecondaryContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                else -> {
                    val suggestions = if (showSuggestions) uiState.suggestions else emptyList()
                    if (suggestions.isNotEmpty()) {
                        val suggestionDescPrefix = stringResource(R.string.cd_suggestion_prefix)
                        Row(
                            modifier = Modifier.fillMaxWidth().height(40.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            suggestions.take(3).forEachIndexed { index, word ->
                                if (index > 0) {
                                    VerticalDivider(
                                        modifier = Modifier.height(18.dp),
                                        thickness = 0.75.dp,
                                        color = kbColors.divider,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = ripple(bounded = true),
                                            role = Role.Button,
                                            onClick = { onSuggestionClick(word) },
                                        )
                                        .semantics { contentDescription = "$suggestionDescPrefix $word" }
                                        .testTag("suggestion_item_$index"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = word,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (index == 0) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (index == 0) kbColors.keyContent else kbColors.keySecondaryContent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 4.dp),
                                    )
                                }
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (uiState.language == KeyboardLanguage.VIETNAMESE) {
                                    stringResource(R.string.label_lang_vi)
                                } else {
                                    stringResource(R.string.label_lang_en)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = kbColors.keySecondaryContent,
                            )
                        }
                    }
                }
            }
        }

        // Right Gboard-style voice microphone button
        IconButton(
            onClick = onVoiceClick,
            modifier = Modifier.testTag("ime_voice_button"),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        if (uiState.isListening) kbColors.voiceActiveBackground else kbColors.toolbarBackground,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (uiState.isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                    contentDescription = micDesc,
                    tint = if (uiState.isListening) kbColors.voiceActiveContent else kbColors.keyContent,
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}

@Composable
private fun CompactToolbarIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: androidx.compose.ui.graphics.Color,
    enabled: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 20.dp),
                role = Role.Button,
                onClick = onClick,
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun VoiceWaveformBar(
    audioLevel: Float,
    modifier: Modifier = Modifier,
) {
    val kbColors = LocalKeyboardColors.current
    val smoothedLevel by animateFloatAsState(
        targetValue = audioLevel.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 80),
        label = "voice_rms_level",
    )
    val infiniteTransition = rememberInfiniteTransition(label = "voice_wave_transition")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "voice_wave_phase",
    )

    val barCount = 15
    Row(
        modifier = modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp)
            .testTag("voice_waveform_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        // Pulsing live dot
        val dotAlpha = 0.45f + 0.55f * abs(sin(phase))
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(kbColors.dangerHighlight.copy(alpha = dotAlpha)),
        )
        Spacer(modifier = Modifier.width(8.dp))

        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (i in 0 until barCount) {
                val centerWeight = 1f - (abs(i - (barCount - 1) / 2f) / ((barCount - 1) / 2f)) * 0.55f
                val waveRipple = (0.35f + 0.65f * abs(sin(phase + i * 0.58f)))
                val idleHeight = 0.14f + 0.10f * waveRipple * centerWeight
                val reactiveHeight = idleHeight + smoothedLevel * 0.80f * waveRipple * centerWeight
                val barHeightDp = (reactiveHeight.coerceIn(0.14f, 1f) * 22f).dp

                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(barHeightDp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}
