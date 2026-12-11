package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme =
  lightColorScheme(
    primary = IndigoAccentLight,
    onPrimary = Color.White,
    primaryContainer = IndigoSoftLight,
    onPrimaryContainer = IndigoAccentLight,
    secondary = IndigoInteractiveLight,
    onSecondary = Color.White,
    background = CanvasLight,
    onBackground = InkPrimaryLight,
    surface = SurfaceLight,
    onSurface = InkPrimaryLight,
    surfaceVariant = SurfaceSubtleLight,
    onSurfaceVariant = InkSecondaryLight,
    outline = BorderHairlineLight,
    error = SemanticDeductionLight,
    onError = Color.White,
  )

private val DarkColorScheme =
  darkColorScheme(
    primary = IndigoAccentDark,
    onPrimary = CanvasDark,
    primaryContainer = IndigoSoftDark,
    onPrimaryContainer = InkPrimaryDark,
    secondary = IndigoAccentDark,
    onSecondary = CanvasDark,
    background = CanvasDark,
    onBackground = InkPrimaryDark,
    surface = SurfaceDark,
    onSurface = InkPrimaryDark,
    surfaceVariant = SurfaceSubtleDark,
    onSurfaceVariant = InkSecondaryDark,
    outline = BorderHairlineDark,
    error = SemanticDeductionDark,
    onError = CanvasDark,
  )

@Composable
fun StitchLedgerTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  MaterialTheme(
    colorScheme = colorScheme,
    typography = StitchTypography,
    content = content,
  )
}
