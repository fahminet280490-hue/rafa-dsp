package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dsp.DspConstants
import com.example.dsp.DspParams
import com.example.dsp.MeterTelemetry
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioMonoStyle
import kotlin.math.abs
import kotlin.math.roundToInt

private fun formatPan(pan: Float): String {
  val pct = (pan * 100f).roundToInt()
  return when {
    abs(pct) <= 1 -> "C"
    pct < 0 -> "L${abs(pct)}"
    else -> "R$pct"
  }
}

@Composable
fun ChannelStripModule(
  params: DspParams,
  telemetry: MeterTelemetry,
  onInputGainChange: (Float) -> Unit,
  onPanChange: (Float) -> Unit,
  onFaderChange: (Float) -> Unit,
  onToggleMute: () -> Unit,
  onToggleSolo: () -> Unit,
  onToggleEq: () -> Unit,
  onToggleComp: () -> Unit,
  onResetClip: () -> Unit,
  modifier: Modifier = Modifier
) {
  val palette = LocalStudioPalette.current

  Column(
    modifier = modifier
      .clip(RoundedCornerShape(12.dp))
      .background(palette.rackSurface)
      .border(1.dp, palette.border, RoundedCornerShape(12.dp))
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    // Top Row: Input Gain Knob + Input Pre-DSP Meter + Pan Knob
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(10.dp))
        .background(palette.panelSurface)
        .border(1.dp, palette.border, RoundedCornerShape(10.dp))
        .padding(horizontal = 10.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      RotaryKnob(
        label = "INPUT GAIN",
        value = params.inputGainDb,
        valueRange = DspConstants.INPUT_GAIN_MIN_DB..DspConstants.INPUT_GAIN_MAX_DB,
        defaultValue = 0f,
        valueFormatted = String.format("%+.1f dB", params.inputGainDb),
        onValueChange = onInputGainChange,
        knobSize = 60.dp,
        bipolar = true,
        accentColor = palette.cyanActive,
        testTag = "input_gain_knob"
      )

      // Center Pre-DSP Input Signal Bar & Quick Insert Status
      Column(
        modifier = Modifier
          .weight(1f)
          .padding(horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Text(
          text = "PRE-DSP IN",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
          color = palette.textMuted
        )

        InputSignalHorizontalBar(
          peakDbL = telemetry.inputPeakDbL,
          peakDbR = telemetry.inputPeakDbR,
          modifier = Modifier
            .fillMaxWidth()
            .height(16.dp)
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          InsertStatusChip(
            label = "EQ",
            active = params.eqEnabled && !params.masterBypass,
            activeColor = palette.cyanActive,
            onClick = onToggleEq,
            testTag = "strip_eq_chip",
            modifier = Modifier.weight(1f)
          )
          InsertStatusChip(
            label = if (params.compEnabled && telemetry.gainReductionDb > 0.2f) {
              String.format("-%.0f", telemetry.gainReductionDb)
            } else {
              "CMP"
            },
            active = params.compEnabled && !params.masterBypass,
            activeColor = palette.amberSolo,
            onClick = onToggleComp,
            testTag = "strip_comp_chip",
            modifier = Modifier.weight(1f)
          )
        }
      }

      RotaryKnob(
        label = "PAN",
        value = params.pan,
        valueRange = -1f..1f,
        defaultValue = 0f,
        valueFormatted = formatPan(params.pan),
        onValueChange = onPanChange,
        knobSize = 60.dp,
        bipolar = true,
        accentColor = palette.amberSolo,
        testTag = "pan_knob"
      )
    }

    // Bottom Section: Volume Fader + Mute/Solo Controls + Full Stereo Peak Meter
    Row(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      // Left Column: Mute/Solo Buttons + Volume Fader
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        // Mute & Solo Hardware Latching Buttons
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          ConsoleMuteSoloButton(
            label = "MUTE",
            shortTag = "M",
            active = params.isMuted,
            activeBg = palette.muteRed,
            activeBorder = palette.clipRed,
            onClick = onToggleMute,
            testTag = "mute_button",
            modifier = Modifier.weight(1f)
          )
          ConsoleMuteSoloButton(
            label = "SOLO",
            shortTag = "S",
            active = params.isSoloed,
            activeBg = palette.amberSolo,
            activeBorder = palette.amberSolo,
            activeTextColor = Color.Black,
            onClick = onToggleSolo,
            testTag = "solo_button",
            modifier = Modifier.weight(1f)
          )
        }

        ConsoleVolumeFader(
          faderDb = params.faderDb,
          onFaderChange = onFaderChange,
          isMuted = params.isMuted && !params.isSoloed,
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
        )
      }

      // Right Column: Full Stereo Peak Level Meter Bridge
      StereoPeakMeterBridge(
        telemetry = telemetry,
        onResetClip = onResetClip,
        compact = false,
        modifier = Modifier
          .width(108.dp)
          .fillMaxHeight()
      )
    }
  }
}

@Composable
private fun InputSignalHorizontalBar(
  peakDbL: Float,
  peakDbR: Float,
  modifier: Modifier = Modifier
) {
  val palette = LocalStudioPalette.current
  val fracL = ((peakDbL - DspConstants.MIN_DB_METER) /
    (DspConstants.MAX_DB_METER - DspConstants.MIN_DB_METER)).coerceIn(0f, 1f)
  val fracR = ((peakDbR - DspConstants.MIN_DB_METER) /
    (DspConstants.MAX_DB_METER - DspConstants.MIN_DB_METER)).coerceIn(0f, 1f)

  Canvas(
    modifier = modifier
      .clip(RoundedCornerShape(4.dp))
      .background(palette.recessedWell)
      .border(0.75.dp, palette.border, RoundedCornerShape(4.dp))
      .padding(2.dp)
  ) {
    val barH = (size.height - 2.dp.toPx()) / 2f
    drawRoundRect(
      color = if (peakDbL > -3f) palette.amberSolo else palette.cyanActive,
      topLeft = Offset.Zero,
      size = Size(size.width * fracL, barH),
      cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
    )
    drawRoundRect(
      color = if (peakDbR > -3f) palette.amberSolo else palette.cyanActive,
      topLeft = Offset(0f, barH + 2.dp.toPx()),
      size = Size(size.width * fracR, barH),
      cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
    )
  }
}

@Composable
private fun InsertStatusChip(
  label: String,
  active: Boolean,
  activeColor: Color,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier
) {
  val palette = LocalStudioPalette.current
  Box(
    modifier = modifier
      .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
      .clip(RoundedCornerShape(6.dp))
      .background(if (active) activeColor.copy(alpha = 0.16f) else palette.recessedWell)
      .border(1.dp, if (active) activeColor else palette.border, RoundedCornerShape(6.dp))
      .clickable(onClick = onClick)
      .testTag(testTag)
      .padding(horizontal = 6.dp),
    contentAlignment = Alignment.Center
  ) {
    Text(
      text = label,
      style = StudioMonoStyle.copy(fontSize = 11.sp),
      color = if (active) activeColor else palette.textMuted,
      maxLines = 1
    )
  }
}

@Composable
fun ConsoleMuteSoloButton(
  label: String,
  shortTag: String,
  active: Boolean,
  activeBg: Color,
  activeBorder: Color,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
  activeTextColor: Color = Color.White
) {
  val palette = LocalStudioPalette.current
  Row(
    modifier = modifier
      .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
      .clip(RoundedCornerShape(8.dp))
      .background(if (active) activeBg else palette.panelSurface)
      .border(
        width = 1.2.dp,
        color = if (active) activeBorder else palette.borderBright,
        shape = RoundedCornerShape(8.dp)
      )
      .clickable(onClick = onClick)
      .testTag(testTag)
      .semantics {
        contentDescription = "$label ${if (active) "aktif" else "nonaktif"}"
      }
      .padding(horizontal = 8.dp),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(
      text = if (label.length <= 2) shortTag else label,
      style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
      color = if (active) activeTextColor else palette.textSecondary,
      maxLines = 1
    )
  }
}
