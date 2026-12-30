package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ime.KeyboardLanguage
import com.example.ime.KeyboardPreferences
import com.example.ime.KeyboardSettings
import com.example.ime.ThemeMode
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: KeyboardSettings,
    preferences: KeyboardPreferences,
    onOpenImeSettings: () -> Unit,
    onPickDefaultIme: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Box(modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        // Theme & Layout section
        item {
            Box(modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel(stringResource(R.string.settings_section_theme))
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column {
                            Column(modifier = Modifier.padding(16.dp)) {
                                val themeOptions = listOf(
                                    ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
                                    ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                                    ThemeMode.DARK to stringResource(R.string.settings_theme_dark),
                                )
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    themeOptions.forEachIndexed { index, (mode, label) ->
                                        SegmentedButton(
                                            selected = settings.themeMode == mode,
                                            onClick = { preferences.setThemeMode(mode) },
                                            shape = SegmentedButtonDefaults.itemShape(
                                                index = index,
                                                count = themeOptions.size,
                                            ),
                                            icon = {},
                                            modifier = Modifier.testTag("theme_${mode.name.lowercase()}"),
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelMedium,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                            SettingsDivider()

                            // Keyboard height scale slider
                            KeyboardSizeSliderRow(
                                scale = settings.keyboardSizeScale,
                                onScaleChange = preferences::setKeyboardSizeScale,
                            )
                            SettingsDivider()

                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_key_borders_title),
                                description = stringResource(R.string.settings_key_borders_desc),
                                checked = settings.showKeyBorders,
                                testTag = "switch_key_borders",
                                onCheckedChange = preferences::setShowKeyBorders,
                            )
                            SettingsDivider()

                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_number_row_title),
                                description = stringResource(R.string.settings_number_row_desc),
                                checked = settings.showNumberRow,
                                testTag = "switch_number_row",
                                onCheckedChange = preferences::setShowNumberRow,
                            )
                            SettingsDivider()

                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_lang_left_space_title),
                                description = stringResource(R.string.settings_lang_left_space_desc),
                                checked = settings.showLangKeyLeftOfSpace,
                                testTag = "switch_lang_left_space",
                                onCheckedChange = preferences::setShowLangKeyLeftOfSpace,
                            )
                            SettingsDivider()

                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_apostrophe_right_space_title),
                                description = stringResource(R.string.settings_apostrophe_right_space_desc),
                                checked = settings.showApostropheRightOfSpace,
                                testTag = "switch_apostrophe_right_space",
                                onCheckedChange = preferences::setShowApostropheRightOfSpace,
                            )
                        }
                    }
                }
            }
        }

        // Typing & Telex section
        item {
            Box(modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel(stringResource(R.string.settings_section_typing))
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Language,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.settings_default_lang_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                val langOptions = listOf(
                                    KeyboardLanguage.VIETNAMESE to stringResource(R.string.settings_lang_vi),
                                    KeyboardLanguage.ENGLISH to stringResource(R.string.settings_lang_en),
                                )
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    langOptions.forEachIndexed { index, (lang, label) ->
                                        SegmentedButton(
                                            selected = settings.defaultLanguage == lang,
                                            onClick = { preferences.setDefaultLanguage(lang) },
                                            shape = SegmentedButtonDefaults.itemShape(
                                                index = index,
                                                count = langOptions.size,
                                            ),
                                            modifier = Modifier.testTag("default_lang_${lang.code.lowercase()}"),
                                        ) {
                                            Text(text = label, style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                            SettingsDivider()

                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_suggestions_title),
                                description = stringResource(R.string.settings_suggestions_desc),
                                checked = settings.showSuggestions,
                                testTag = "switch_suggestions",
                                onCheckedChange = preferences::setShowSuggestions,
                            )
                            SettingsDivider()

                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_standalone_w_title),
                                description = stringResource(R.string.settings_standalone_w_desc),
                                checked = settings.standaloneWToU,
                                testTag = "switch_standalone_w",
                                onCheckedChange = preferences::setStandaloneWToU,
                            )
                            SettingsDivider()

                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_haptic_title),
                                description = stringResource(R.string.settings_haptic_desc),
                                checked = settings.hapticFeedback,
                                testTag = "switch_haptic",
                                onCheckedChange = preferences::setHapticFeedback,
                            )
                            SettingsDivider()

                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_key_popup_title),
                                description = stringResource(R.string.settings_key_popup_desc),
                                checked = settings.showKeyPopup,
                                testTag = "switch_key_popup",
                                onCheckedChange = preferences::setShowKeyPopup,
                            )
                            SettingsDivider()

                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_double_space_title),
                                description = stringResource(R.string.settings_double_space_desc),
                                checked = settings.doubleSpacePeriod,
                                testTag = "switch_double_space",
                                onCheckedChange = preferences::setDoubleSpacePeriod,
                            )
                        }
                    }
                }
            }
        }

        // System Shortcuts section
        item {
            Box(modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel(stringResource(R.string.settings_section_shortcuts))
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column {
                            SettingsActionRow(
                                icon = Icons.Rounded.Settings,
                                title = stringResource(R.string.settings_open_ime_list),
                                testTag = "shortcut_ime_list",
                                onClick = onOpenImeSettings,
                            )
                            SettingsDivider()
                            SettingsActionRow(
                                icon = Icons.Rounded.Keyboard,
                                title = stringResource(R.string.settings_switch_ime),
                                testTag = "shortcut_switch_ime",
                                onClick = onPickDefaultIme,
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@Composable
private fun KeyboardSizeSliderRow(
    scale: Float,
    onScaleChange: (Float) -> Unit,
) {
    val sizeLabel = when {
        scale <= 0.88f -> stringResource(R.string.settings_size_xs)
        scale <= 0.96f -> stringResource(R.string.settings_size_s)
        scale <= 1.05f -> stringResource(R.string.settings_size_m)
        scale <= 1.14f -> stringResource(R.string.settings_size_l)
        else -> stringResource(R.string.settings_size_xl)
    }
    val percent = (scale * 100f).roundToInt()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.settings_keyboard_size_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "$sizeLabel (${stringResource(R.string.settings_keyboard_size_percent, percent)})",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = scale,
            onValueChange = { raw ->
                val snapped = (raw * 20f).roundToInt() / 20f
                onScaleChange(snapped.coerceIn(0.85f, 1.20f))
            },
            valueRange = 0.85f..1.20f,
            steps = 6,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("slider_keyboard_size"),
        )
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    testTag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
