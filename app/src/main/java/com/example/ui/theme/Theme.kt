package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Immutable
data class StudioAudioColors(
  val leftChannel: Color,
  val rightChannel: Color,
  val lowLatency: Color,
  val warning: Color,
)

val LocalStudioAudioColors =
  staticCompositionLocalOf {
    StudioAudioColors(
      leftChannel = ChannelLeftLight,
      rightChannel = ChannelRightLight,
      lowLatency = LowLatencyGreenLight,
      warning = WarningAmberLight,
    )
  }

private val StudioShapes =
  Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
  )

private val DarkColorScheme =
  darkColorScheme(
    primary = StudioDarkPrimary,
    onPrimary = StudioDarkOnPrimary,
    primaryContainer = StudioDarkPrimaryContainer,
    onPrimaryContainer = StudioDarkOnPrimaryContainer,
    secondary = StudioDarkSecondary,
    onSecondary = StudioDarkOnSecondary,
    secondaryContainer = StudioDarkSecondaryContainer,
    onSecondaryContainer = StudioDarkOnSecondaryContainer,
    tertiary = StudioDarkTertiary,
    onTertiary = StudioDarkOnTertiary,
    tertiaryContainer = StudioDarkTertiaryContainer,
    onTertiaryContainer = StudioDarkOnTertiaryContainer,
    background = StudioDarkBackground,
    onBackground = StudioDarkOnSurface,
    surface = StudioDarkSurface,
    onSurface = StudioDarkOnSurface,
    surfaceVariant = StudioDarkSurfaceLow,
    onSurfaceVariant = StudioDarkOnSurfaceVariant,
    surfaceContainerLowest = StudioDarkBackground,
    surfaceContainerLow = StudioDarkSurfaceLow,
    surfaceContainer = StudioDarkSurface,
    surfaceContainerHigh = StudioDarkSurfaceHigh,
    outline = StudioDarkOutline,
    outlineVariant = StudioDarkOutlineVariant,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = StudioLightPrimary,
    onPrimary = StudioLightOnPrimary,
    primaryContainer = StudioLightPrimaryContainer,
    onPrimaryContainer = StudioLightOnPrimaryContainer,
    secondary = StudioLightSecondary,
    onSecondary = StudioLightOnSecondary,
    secondaryContainer = StudioLightSecondaryContainer,
    onSecondaryContainer = StudioLightOnSecondaryContainer,
    tertiary = StudioLightTertiary,
    onTertiary = StudioLightOnTertiary,
    tertiaryContainer = StudioLightTertiaryContainer,
    onTertiaryContainer = StudioLightOnTertiaryContainer,
    background = StudioLightBackground,
    onBackground = StudioLightOnSurface,
    surface = StudioLightSurface,
    onSurface = StudioLightOnSurface,
    surfaceVariant = StudioLightSurfaceLow,
    onSurfaceVariant = StudioLightOnSurfaceVariant,
    surfaceContainerLowest = StudioLightSurface,
    surfaceContainerLow = StudioLightSurfaceLow,
    surfaceContainer = StudioLightSurface,
    surfaceContainerHigh = StudioLightSurfaceHigh,
    outline = StudioLightOutline,
    outlineVariant = StudioLightOutlineVariant,
  )

@Composable
fun FlipAudioTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme =
    when {
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }
      darkTheme -> DarkColorScheme
      else -> LightColorScheme
    }

  val studioColors =
    if (darkTheme) {
      StudioAudioColors(
        leftChannel = ChannelLeftDark,
        rightChannel = ChannelRightDark,
        lowLatency = LowLatencyGreenDark,
        warning = WarningAmberDark,
      )
    } else {
      StudioAudioColors(
        leftChannel = ChannelLeftLight,
        rightChannel = ChannelRightLight,
        lowLatency = LowLatencyGreenLight,
        warning = WarningAmberLight,
      )
    }

  CompositionLocalProvider(LocalStudioAudioColors provides studioColors) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = Typography,
      shapes = StudioShapes,
      content = content,
    )
  }
}
