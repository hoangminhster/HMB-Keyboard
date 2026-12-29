package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import com.example.ime.ThemeMode

private val DarkColorScheme = darkColorScheme(
    primary = VKeyBlueDark,
    onPrimary = VKeyOnBlueContainerLight,
    primaryContainer = VKeyBlueContainerDark,
    onPrimaryContainer = VKeyOnBlueContainerDark,
    secondary = VKeySuccessDark,
    secondaryContainer = VKeySuccessContainerDark,
    onSecondaryContainer = VKeySuccessDark,
    background = VKeyBgDark,
    onBackground = VKeyOnSurfaceDark,
    surface = VKeySurfaceDark,
    onSurface = VKeyOnSurfaceDark,
    surfaceVariant = VKeySurfaceVariantDark,
    onSurfaceVariant = VKeyOnSurfaceVariantDark,
    outline = VKeyOutlineDark,
    outlineVariant = VKeySurfaceVariantDark,
)

private val LightColorScheme = lightColorScheme(
    primary = VKeyBlue,
    onPrimary = VKeySurfaceLight,
    primaryContainer = VKeyBlueContainerLight,
    onPrimaryContainer = VKeyOnBlueContainerLight,
    secondary = VKeySuccessLight,
    secondaryContainer = VKeySuccessContainerLight,
    onSecondaryContainer = VKeySuccessLight,
    background = VKeyBgLight,
    onBackground = VKeyOnSurfaceLight,
    surface = VKeySurfaceLight,
    onSurface = VKeyOnSurfaceLight,
    surfaceVariant = VKeySurfaceVariantLight,
    onSurfaceVariant = VKeyOnSurfaceVariantLight,
    outline = VKeyOutlineLight,
    outlineVariant = VKeySurfaceVariantLight,
)

private val VKeyShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

val LocalKeyboardColors = staticCompositionLocalOf { LightKeyboardColors }

@Composable
fun VKeyTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (isDark) DarkColorScheme else LightColorScheme
    val keyboardColors = if (isDark) DarkKeyboardColors else LightKeyboardColors

    CompositionLocalProvider(LocalKeyboardColors provides keyboardColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VKeyTypography,
            shapes = VKeyShapes,
            content = content,
        )
    }
}

object ThemeModeHolder {
    @Composable
    fun isDark(themeMode: ThemeMode): Boolean {
        return when (themeMode) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
    }
}
