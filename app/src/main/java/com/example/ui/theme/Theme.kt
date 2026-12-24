package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val NormalCyberColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = Color(0xFF002029),
    primaryContainer = ElectricCyanContainer,
    onPrimaryContainer = Color(0xFFB4F4FF),
    secondary = AmberCaution,
    onSecondary = Color(0xFF281B00),
    secondaryContainer = AmberContainer,
    onSecondaryContainer = Color(0xFFFFE09B),
    tertiary = NominalGreen,
    onTertiary = Color(0xFF002611),
    tertiaryContainer = NominalGreenContainer,
    onTertiaryContainer = Color(0xFFA8FFD0),
    error = CriticalRed,
    onError = Color.White,
    errorContainer = CriticalRedContainer,
    onErrorContainer = Color(0xFFFFD9DF),
    background = CyberBackground,
    onBackground = TextPrimary,
    surface = CyberSurface,
    onSurface = TextPrimary,
    surfaceVariant = CyberSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = CyberOutline,
    outlineVariant = CyberSurfaceVariant
)

private val RedAlertColorScheme = darkColorScheme(
    primary = CriticalRed,
    onPrimary = Color.White,
    primaryContainer = CriticalRedContainer,
    onPrimaryContainer = Color(0xFFFFD9DF),
    secondary = AmberCaution,
    onSecondary = Color(0xFF281B00),
    secondaryContainer = AmberContainer,
    onSecondaryContainer = Color(0xFFFFE09B),
    tertiary = NominalGreen,
    onTertiary = Color(0xFF002611),
    tertiaryContainer = NominalGreenContainer,
    onTertiaryContainer = Color(0xFFA8FFD0),
    error = CriticalRed,
    onError = Color.White,
    errorContainer = CriticalRedContainer,
    onErrorContainer = Color(0xFFFFD9DF),
    background = CriticalRedDeep,
    onBackground = TextPrimary,
    surface = CriticalRedSurface,
    onSurface = TextPrimary,
    surfaceVariant = CriticalRedSurfaceElevated,
    onSurfaceVariant = Color(0xFFE7B8C1),
    outline = CriticalRedOutline,
    outlineVariant = CriticalRedSurfaceElevated
)

@Composable
fun CyberDiagTheme(
    isRedAlert: Boolean = false,
    content: @Composable () -> Unit
) {
    val target = if (isRedAlert) RedAlertColorScheme else NormalCyberColorScheme
    val animSpec = tween<Color>(durationMillis = 350)

    val animatedScheme = target.copy(
        primary = animateColorAsState(target.primary, animSpec, label = "primary").value,
        primaryContainer = animateColorAsState(target.primaryContainer, animSpec, label = "primaryContainer").value,
        background = animateColorAsState(target.background, animSpec, label = "background").value,
        surface = animateColorAsState(target.surface, animSpec, label = "surface").value,
        surfaceVariant = animateColorAsState(target.surfaceVariant, animSpec, label = "surfaceVariant").value,
        outline = animateColorAsState(target.outline, animSpec, label = "outline").value
    )

    MaterialTheme(
        colorScheme = animatedScheme,
        typography = CyberTypography,
        content = content
    )
}
