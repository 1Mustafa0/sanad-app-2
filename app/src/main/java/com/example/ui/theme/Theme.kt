package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = SanadSage,
    onPrimary = SanadForestDeep,
    primaryContainer = SanadForest,
    onPrimaryContainer = SanadMint,
    secondary = Color(0xFF7DD3FC),
    onSecondary = SanadForestDeep,
    secondaryContainer = Color(0xFF1E293B),
    onSecondaryContainer = SanadCream,
    tertiary = AmberWarning,
    error = Color(0xFFFCA5A5),
    onError = OnCoralContainer,
    errorContainer = CoralDanger,
    onErrorContainer = CoralContainer,
    background = SurfaceDark,
    onBackground = OnSurfaceDark,
    surface = SurfaceCardDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceContainerDark,
    onSurfaceVariant = OnSurfaceVariantDark,
)

private val LightColorScheme = lightColorScheme(
    primary = SanadForest,
    onPrimary = Color.White,
    primaryContainer = SanadMint,
    onPrimaryContainer = SanadForestDeep,
    secondary = TealSecondary,
    onSecondary = Color.White,
    secondaryContainer = TealContainer,
    onSecondaryContainer = OnTealContainer,
    tertiary = AmberWarning,
    error = CoralDanger,
    onError = Color.White,
    errorContainer = CoralContainer,
    onErrorContainer = OnCoralContainer,
    background = SurfaceLight,
    onBackground = OnSurfaceLight,
    surface = SurfaceCardLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceContainerLight,
    onSurfaceVariant = OnSurfaceVariantLight,
)

@Composable
fun SanadTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = SanadTypography,
        content = content,
    )
}

@Composable
fun FamilyBlockTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) = SanadTheme(darkTheme = darkTheme, content = content)
