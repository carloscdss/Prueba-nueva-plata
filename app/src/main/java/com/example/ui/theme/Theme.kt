package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme =
  darkColorScheme(
    primary = ProcessCyan,
    onPrimary = SlateBgDark,
    primaryContainer = ProcessCyanDim,
    onPrimaryContainer = TextPrimaryDark,
    secondary = PipingAmber,
    onSecondary = SlateBgDark,
    secondaryContainer = PipingAmberDim,
    onSecondaryContainer = TextPrimaryDark,
    tertiary = PumpEmerald,
    onTertiary = SlateBgDark,
    tertiaryContainer = PumpEmeraldDim,
    onTertiaryContainer = TextPrimaryDark,
    error = AlarmRed,
    onError = Color.White,
    errorContainer = AlarmRedDim,
    onErrorContainer = TextPrimaryDark,
    background = SlateBgDark,
    onBackground = TextPrimaryDark,
    surface = SlateSurfaceDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = SlateCardDark,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerHigh = SlateElevatedDark,
    outline = SlateBorderDark,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = ProcessBlueLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = PipingAmberLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFEF3C7),
    onSecondaryContainer = Color(0xFF78350F),
    tertiary = PumpGreenLight,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF064E3B),
    error = AlarmRed,
    onError = Color.White,
    background = FieldBgLight,
    onBackground = TextPrimaryLight,
    surface = FieldSurfaceLight,
    onSurface = TextPrimaryLight,
    surfaceVariant = FieldCardLight,
    onSurfaceVariant = TextSecondaryLight,
    outline = FieldBorderLight,
  )

val AppShapes =
  Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
  )

@Composable
fun DtiTwinTheme(
  darkTheme: Boolean = true,
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    shapes = AppShapes,
    content = content,
  )
}
