package com.zaroslikov.desing.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val lightScheme2 = lightColorScheme(
    primary = primaryLight2,
    onPrimary = onPrimaryLight,
    primaryContainer = primaryContainerLight2,
    onPrimaryContainer = onPrimaryContainerLight,
    secondary = secondaryLight,
    onSecondary = onSecondaryLight,
    secondaryContainer = secondaryContainerLight,
    onSecondaryContainer = onSecondaryContainerLight,
    tertiary = tertiaryLight,
    onTertiary = onTertiaryLight,
    tertiaryContainer = tertiaryContainerLight2,
    onTertiaryContainer = onTertiaryContainerLight,
    error = errorLight,
    onError = onErrorLight,
    errorContainer = errorContainerLight,
    onErrorContainer = onErrorContainerLight,
    background = backgroundLight2,
    onBackground = onBackgroundLight,
    surface = surfaceLight2,
    onSurface = onSurfaceLight,
    surfaceVariant = surfaceVariantLight2,
    onSurfaceVariant = onSurfaceVariantLight,
    outline = outlineLight,
    outlineVariant = outlineVariantLight2,
    scrim = scrimLight,
    inverseSurface = inverseSurfaceLight,
    inverseOnSurface = inverseOnSurfaceLight2,
    inversePrimary = inversePrimaryLight,
    surfaceDim = surfaceDimLight,
    surfaceBright = surfaceBrightLight2,
    surfaceContainerLowest = surfaceContainerLowestLight2,
    surfaceContainerLow = surfaceContainerLowLight2,
    surfaceContainer = surfaceContainerLight2,
    surfaceContainerHigh = surfaceContainerHighLight2,
    surfaceContainerHighest = surfaceContainerHighestLight2,
)

@Composable
fun FermaCompose2Theme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightScheme2,
        typography = Typography,
        content = content
    )
}
