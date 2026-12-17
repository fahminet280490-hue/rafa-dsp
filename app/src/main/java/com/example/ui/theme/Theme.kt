package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class StudioPalette(
  val rackSurface: Color = StudioRack,
  val panelSurface: Color = StudioPanel,
  val recessedWell: Color = StudioWell,
  val border: Color = StudioBorder,
  val borderBright: Color = StudioBorderBright,
  val cyanActive: Color = CyanElectric,
  val cyanMuted: Color = CyanDim,
  val amberSolo: Color = AmberStudio,
  val amberMuted: Color = AmberDim,
  val meterGreen: Color = MeterEmerald,
  val meterYellow: Color = MeterYellow,
  val meterOrange: Color = MeterOrange,
  val clipRed: Color = ClipCrimson,
  val muteRed: Color = MuteCrimson,
  val textPrimary: Color = TextPrimary,
  val textSecondary: Color = TextSecondary,
  val textMuted: Color = TextMuted
)

val LocalStudioPalette = staticCompositionLocalOf { StudioPalette() }

private val ObsidianStudioColorScheme = darkColorScheme(
  primary = CyanElectric,
  onPrimary = StudioObsidian,
  primaryContainer = CyanDim,
  onPrimaryContainer = TextPrimary,
  secondary = AmberStudio,
  onSecondary = StudioObsidian,
  secondaryContainer = AmberDim,
  onSecondaryContainer = TextPrimary,
  tertiary = MeterEmerald,
  onTertiary = StudioObsidian,
  background = StudioObsidian,
  onBackground = TextPrimary,
  surface = StudioRack,
  onSurface = TextPrimary,
  surfaceVariant = StudioPanel,
  onSurfaceVariant = TextSecondary,
  outline = StudioBorder,
  outlineVariant = StudioBorderBright,
  error = ClipCrimson,
  onError = TextPrimary
)

@Composable
fun PulseDspTheme(
  content: @Composable () -> Unit
) {
  CompositionLocalProvider(LocalStudioPalette provides StudioPalette()) {
    MaterialTheme(
      colorScheme = ObsidianStudioColorScheme,
      typography = StudioTypography,
      content = content
    )
  }
}
