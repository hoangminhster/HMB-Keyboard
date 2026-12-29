package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Gboard-inspired clean Material 3 palette
val VKeyBlue = Color(0xFF1A73E8)
val VKeyBlueDark = Color(0xFF8AB4F8)
val VKeyBlueContainerLight = Color(0xFFD3E3FD)
val VKeyBlueContainerDark = Color(0xFF004A77)
val VKeyOnBlueContainerLight = Color(0xFF041E49)
val VKeyOnBlueContainerDark = Color(0xFFC2E7FF)

val VKeyBgLight = Color(0xFFF8F9FA)
val VKeySurfaceLight = Color(0xFFFFFFFF)
val VKeySurfaceVariantLight = Color(0xFFECEFF4)
val VKeyOnSurfaceLight = Color(0xFF1F1F1F)
val VKeyOnSurfaceVariantLight = Color(0xFF5F6368)
val VKeyOutlineLight = Color(0xFFDADCE0)

val VKeyBgDark = Color(0xFF121316)
val VKeySurfaceDark = Color(0xFF1E2024)
val VKeySurfaceVariantDark = Color(0xFF282B31)
val VKeyOnSurfaceDark = Color(0xFFE3E3E3)
val VKeyOnSurfaceVariantDark = Color(0xFF9AA0A6)
val VKeyOutlineDark = Color(0xFF3C4043)

val VKeySuccessLight = Color(0xFF1E8E3E)
val VKeySuccessContainerLight = Color(0xFFE6F4EA)
val VKeySuccessDark = Color(0xFF81C995)
val VKeySuccessContainerDark = Color(0xFF173A24)

// Dedicated keyboard surface tokens with crisper gray backdrop so white/elevated keys pop
data class KeyboardColors(
    val background: Color,
    val toolbarBackground: Color,
    val keyBackground: Color,
    val keyPressed: Color,
    val functionalKeyBackground: Color,
    val functionalKeyPressed: Color,
    val accentKeyBackground: Color,
    val accentKeyContent: Color,
    val keyContent: Color,
    val keySecondaryContent: Color,
    val keyShadow: Color,
    val divider: Color,
    val popupBackground: Color,
    val popupContent: Color,
    val pillBackground: Color,
    val pillContent: Color,
    val voiceActiveBackground: Color,
    val voiceActiveContent: Color,
    val dangerHighlight: Color,
)

val LightKeyboardColors = KeyboardColors(
    background = Color(0xFFDCDFE5),
    toolbarBackground = Color(0xFFDCDFE5),
    keyBackground = Color(0xFFFFFFFF),
    keyPressed = Color(0xFFD3E3FD),
    functionalKeyBackground = Color(0xFFC5CBD6),
    functionalKeyPressed = Color(0xFFAEB6C4),
    accentKeyBackground = Color(0xFF1A73E8),
    accentKeyContent = Color(0xFFFFFFFF),
    keyContent = Color(0xFF1F1F1F),
    keySecondaryContent = Color(0xFF4F545A),
    keyShadow = Color(0x30000000),
    divider = Color(0xFFBDC3CE),
    popupBackground = Color(0xFFFFFFFF),
    popupContent = Color(0xFF1F1F1F),
    pillBackground = Color(0xFFCDD3DD),
    pillContent = Color(0xFF041E49),
    voiceActiveBackground = Color(0xFF1A73E8),
    voiceActiveContent = Color(0xFFFFFFFF),
    dangerHighlight = Color(0xFFD93025),
)

val DarkKeyboardColors = KeyboardColors(
    background = Color(0xFF14161A),
    toolbarBackground = Color(0xFF14161A),
    keyBackground = Color(0xFF3A3E46),
    keyPressed = Color(0xFF525864),
    functionalKeyBackground = Color(0xFF25282E),
    functionalKeyPressed = Color(0xFF3C414A),
    accentKeyBackground = Color(0xFFA8C7FA),
    accentKeyContent = Color(0xFF062E6F),
    keyContent = Color(0xFFE8EAED),
    keySecondaryContent = Color(0xFF9AA0A6),
    keyShadow = Color(0x66000000),
    divider = Color(0xFF2C3037),
    popupBackground = Color(0xFF4B505A),
    popupContent = Color(0xFFFFFFFF),
    pillBackground = Color(0xFF282C34),
    pillContent = Color(0xFFC2E7FF),
    voiceActiveBackground = Color(0xFF8AB4F8),
    voiceActiveContent = Color(0xFF062E6F),
    dangerHighlight = Color(0xFFF28B82),
)
