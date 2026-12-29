package com.glassous.betterhrbust.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

private val HrbustBlue = Color(0xFF8FB8FF)
private val HrbustOnBlue = Color(0xFF0A244D)
private val HrbustBlueContainer = Color(0xFF1A3A6B)
private val HrbustOnBlueContainer = Color(0xFFD9E6FF)
private val HrbustTeal = Color(0xFF7AD9C7)
private val HrbustSurface = Color(0xFF14181F)
private val HrbustSurfaceHigh = Color(0xFF1E242E)
private val HrbustOnSurface = Color(0xFFF2F5FA)
private val HrbustOnSurfaceVariant = Color(0xFFA9B4C6)
private val HrbustError = Color(0xFFFFB4AB)

private val WearColorScheme = ColorScheme(
    primary = HrbustBlue,
    onPrimary = HrbustOnBlue,
    primaryContainer = HrbustBlueContainer,
    onPrimaryContainer = HrbustOnBlueContainer,
    secondary = HrbustTeal,
    onSecondary = Color(0xFF003730),
    secondaryContainer = Color(0xFF0D4E45),
    onSecondaryContainer = Color(0xFFBDF5EA),
    background = Color.Black,
    onBackground = HrbustOnSurface,
    surfaceContainerLow = HrbustSurface,
    surfaceContainer = HrbustSurfaceHigh,
    surfaceContainerHigh = Color(0xFF28303D),
    onSurface = HrbustOnSurface,
    onSurfaceVariant = HrbustOnSurfaceVariant,
    error = HrbustError,
    onError = Color(0xFF690005)
)

@Composable
fun BetterHrbustWearTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WearColorScheme,
        content = content
    )
}
