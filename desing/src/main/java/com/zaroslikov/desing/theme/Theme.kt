package com.zaroslikov.desing.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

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

private val graphiteScheme = with(FermaColors.Dark) {
    darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = container(alabaster),
        onPrimaryContainer = accent,
        secondary = purple,
        onSecondary = background,
        secondaryContainer = container(violet_3),
        onSecondaryContainer = purple,
        tertiary = warning,
        onTertiary = background,
        tertiaryContainer = container(orang_3),
        onTertiaryContainer = warning,
        error = error,
        onError = background,
        errorContainer = container(red_11),
        onErrorContainer = error,
        background = background,
        onBackground = text,
        surface = background,
        onSurface = text,
        surfaceTint = Color.Transparent,
        surfaceVariant = control,
        onSurfaceVariant = secondaryText,
        outline = inactive,
        outlineVariant = border,
        inverseSurface = control,
        inverseOnSurface = text,
        inversePrimary = accent,
        surfaceDim = background,
        surfaceBright = control,
        surfaceContainerLowest = background,
        surfaceContainerLow = card,
        surfaceContainer = card,
        surfaceContainerHigh = card,
        surfaceContainerHighest = control
    )
}

@Composable
fun FermaCompose2Theme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) FermaColors.Dark else FermaColors.Light
    // У текста и значков вне Surface тоже должен быть читаемый цвет.
    CompositionLocalProvider(
        LocalFermaColors provides colors,
        LocalContentColor provides if (darkTheme) colors.text else Color.Black
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) graphiteScheme else lightScheme2,
            typography = Typography,
            content = content
        )
    }
}
