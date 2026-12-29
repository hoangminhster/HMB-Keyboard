package com.example.ime

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.SentimentSatisfied
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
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
import com.example.R
import com.example.ui.theme.LocalKeyboardColors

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
    val expandDesc = stringResource(
        if (isExpanded) R.string.cd_collapse_tools else R.string.cd_expand_tools,
    )
    val micDesc = stringResource(
        if (uiState.isListening) R.string.cd_voice_stop else R.string.cd_voice_input,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(kbColors.toolbarBackground)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left menu toggle button
        IconButton(
            onClick = onToggleExpanded,
            modifier = Modifier.testTag("ime_expand_tools_button"),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(if (isExpanded) kbColors.accentKeyBackground else kbColors.pillBackground),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.Close else Icons.Rounded.GridView,
                    contentDescription = expandDesc,
                    tint = if (isExpanded) kbColors.accentKeyContent else kbColors.keyContent,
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
                0 -> BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .widthIn(min = maxWidth),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("ime_settings_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = stringResource(R.string.cd_open_settings),
                                tint = kbColors.keyContent,
                                modifier = Modifier.size(21.dp),
                            )
                        }

                        IconButton(
                            onClick = onUndo,
                            enabled = uiState.canUndo,
                            modifier = Modifier.testTag("ime_undo_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Undo,
                                contentDescription = stringResource(R.string.cd_undo),
                                tint = if (uiState.canUndo) kbColors.keyContent else kbColors.keySecondaryContent.copy(alpha = 0.35f),
                                modifier = Modifier.size(21.dp),
                            )
                        }

                        IconButton(
                            onClick = onRedo,
                            enabled = uiState.canRedo,
                            modifier = Modifier.testTag("ime_redo_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Redo,
                                contentDescription = stringResource(R.string.cd_redo),
                                tint = if (uiState.canRedo) kbColors.keyContent else kbColors.keySecondaryContent.copy(alpha = 0.35f),
                                modifier = Modifier.size(21.dp),
                            )
                        }

                        IconButton(
                            onClick = onOpenClipboard,
                            modifier = Modifier.testTag("ime_clipboard_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentPaste,
                                contentDescription = stringResource(R.string.cd_clipboard),
                                tint = if (uiState.activePanel == KeyboardPanel.CLIPBOARD) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    kbColors.keyContent
                                },
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        IconButton(
                            onClick = onOpenEmoji,
                            modifier = Modifier.testTag("ime_emoji_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SentimentSatisfied,
                                contentDescription = stringResource(R.string.cd_emoji),
                                tint = if (uiState.activePanel == KeyboardPanel.EMOJI) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    kbColors.keyContent
                                },
                                modifier = Modifier.size(21.dp),
                            )
                        }

                        IconButton(
                            onClick = onSwitchKeyboard,
                            modifier = Modifier.testTag("ime_switch_keyboard_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Keyboard,
                                contentDescription = stringResource(R.string.cd_switch_keyboard),
                                tint = kbColors.keyContent,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }
                }

                1 -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.label_listening),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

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
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = micDesc,
                    tint = if (uiState.isListening) kbColors.voiceActiveContent else kbColors.keyContent,
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}
