package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import com.example.dsp.MeterTelemetry
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioMonoStyle
import kotlin.math.max

private fun dbToMeterFraction(db: Float): Float {
  return ((db - DspConstants.MIN_DB_METER) /
    (DspConstants.MAX_DB_METER - DspConstants.MIN_DB_METER)).coerceIn(0f, 1f)
}

private fun formatMeterDb(db: Float): String {
  return if (db <= DspConstants.MIN_DB_METER + 0.5f) "-∞" else String.format("%+.1f", db)
}

/**
 * Full studio Stereo Peak Level Meter with segmented LEDs, Peak Hold cap,
 * Input pre-DSP bar, and latching CLIP LED (tap to clear).
 */
@Composable
fun StereoPeakMeterBridge(
  telemetry: MeterTelemetry,
  onResetClip: () -> Unit,
  modifier: Modifier = Modifier,
  compact: Boolean = false
) {
  val palette = LocalStudioPalette.current
  val maxOutDb = max(telemetry.outputPeakDbL, telemetry.outputPeakDbR)
  val isClipping = telemetry.clipL || telemetry.clipR

  Column(
    modifier = modifier
      .clip(RoundedCornerShape(10.dp))
      .background(palette.rackSurface)
      .border(1.dp, palette.border, RoundedCornerShape(10.dp))
      .clickable(onClick = onResetClip)
      .testTag("peak_meter_bridge")
      .semantics {
        contentDescription = "Peak Level Meter L ${formatMeterDb(telemetry.outputPeakDbL)} dB, R ${formatMeterDb(telemetry.outputPeakDbR)} dB"
      }
      .padding(horizontal = if (compact) 6.dp else 10.dp, vertical = 8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    // Latching CLIP LED indicator
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(22.dp)
        .clip(RoundedCornerShape(4.dp))
        .background(if (isClipping) palette.clipRed else palette.recessedWell)
        .border(
          1.dp,
          if (isClipping) palette.clipRed else palette.border,
          RoundedCornerShape(4.dp)
        ),
      contentAlignment = Alignment.Center
    ) {
      Text(
        text = if (isClipping) "CLIP" else "PEAK",
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
        color = if (isClipping) Color.White else palette.textMuted
      )
    }

    // Main Meter Canvas (Input L/R + Output L/R + Scale Ticks)
    Row(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      if (!compact) {
        // dB scale column
        Column(
          modifier = Modifier
            .fillMaxHeight()
            .width(26.dp),
          verticalArrangement = Arrangement.SpaceBetween,
          horizontalAlignment = Alignment.End
        ) {
          listOf("+6", "0", "-6", "-12", "-24", "-40", "-60").forEach { tick ->
            Text(
              text = tick,
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
              color = if (tick == "0" || tick == "+6") palette.meterOrange else palette.textMuted
            )
          }
        }
      }

      // Segmented Stereo Peak Meter Bars
      Canvas(
        modifier = Modifier
          .weight(1f)
          .fillMaxHeight()
      ) {
        val segCount = if (compact) 28 else 36
        val segGap = 2.dp.toPx()
        val segHeight = (size.height - segGap * (segCount - 1)) / segCount

        val barGap = if (compact) 3.dp.toPx() else 5.dp.toPx()
        val barWidth = (size.width - barGap) / 2f

        val peakFracL = dbToMeterFraction(telemetry.outputPeakDbL)
        val peakFracR = dbToMeterFraction(telemetry.outputPeakDbR)
        val holdFracL = dbToMeterFraction(telemetry.peakHoldDbL)
        val holdFracR = dbToMeterFraction(telemetry.peakHoldDbR)
        val inFracL = dbToMeterFraction(telemetry.inputPeakDbL)
        val inFracR = dbToMeterFraction(telemetry.inputPeakDbR)

        fun segmentColor(frac: Float): Color = when {
          frac >= dbToMeterFraction(0f) -> palette.clipRed
          frac >= dbToMeterFraction(-6f) -> palette.meterOrange
          frac >= dbToMeterFraction(-12f) -> palette.meterYellow
          else -> palette.meterGreen
        }

        // Draw segmented LEDs for L & R
        for (i in 0 until segCount) {
          val segFrac = (i + 1).toFloat() / segCount.toFloat()
          val y = size.height - (i + 1) * segHeight - i * segGap
          val litColor = segmentColor(segFrac)
          val dimColor = litColor.copy(alpha = 0.14f)

          val activeL = peakFracL >= segFrac
          val activeR = peakFracR >= segFrac

          drawRoundRect(
            color = if (activeL) litColor else dimColor,
            topLeft = Offset(0f, y),
            size = Size(barWidth, segHeight),
            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
          )
          drawRoundRect(
            color = if (activeR) litColor else dimColor,
            topLeft = Offset(barWidth + barGap, y),
            size = Size(barWidth, segHeight),
            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
          )
        }

        // Peak Hold floating caps
        if (holdFracL > 0.02f) {
          val holdY = (size.height * (1f - holdFracL)).coerceIn(0f, size.height - 2.dp.toPx())
          drawRect(
            color = segmentColor(holdFracL),
            topLeft = Offset(0f, holdY),
            size = Size(barWidth, 2.5.dp.toPx())
          )
        }
        if (holdFracR > 0.02f) {
          val holdY = (size.height * (1f - holdFracR)).coerceIn(0f, size.height - 2.dp.toPx())
          drawRect(
            color = segmentColor(holdFracR),
            topLeft = Offset(barWidth + barGap, holdY),
            size = Size(barWidth, 2.5.dp.toPx())
          )
        }

        // Subtle cyan input pre-DSP markers on outer edges
        if (!compact) {
          val inYL = (size.height * (1f - inFracL)).coerceIn(0f, size.height - 2.dp.toPx())
          val inYR = (size.height * (1f - inFracR)).coerceIn(0f, size.height - 2.dp.toPx())
          drawCircle(color = palette.cyanActive, radius = 2.dp.toPx(), center = Offset(2.dp.toPx(), inYL))
          drawCircle(
            color = palette.cyanActive,
            radius = 2.dp.toPx(),
            center = Offset(size.width - 2.dp.toPx(), inYR)
          )
        }
      }
    }

    // Channel L / R labels
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceEvenly
    ) {
      Text(text = "L", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
      Text(text = "R", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
    }

    // Digital Peak Readout pill
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .background(palette.recessedWell, RoundedCornerShape(4.dp))
        .border(0.75.dp, palette.border, RoundedCornerShape(4.dp))
        .padding(vertical = 3.dp),
      contentAlignment = Alignment.Center
    ) {
      Text(
        text = formatMeterDb(maxOutDb),
        style = StudioMonoStyle.copy(fontSize = if (compact) 10.sp else 11.sp),
        color = if (isClipping) palette.clipRed else palette.textPrimary,
        maxLines = 1
      )
    }
  }
}

/**
 * Top-down Amber Gain Reduction meter for the Dynamics Compressor.
 */
@Composable
fun GainReductionMeter(
  gainReductionDb: Float,
  modifier: Modifier = Modifier
) {
  val palette = LocalStudioPalette.current
  val maxGr = 24f
  val grFrac = (gainReductionDb / maxGr).coerceIn(0f, 1f)

  Column(
    modifier = modifier
      .clip(RoundedCornerShape(8.dp))
      .background(palette.recessedWell)
      .border(1.dp, palette.border, RoundedCornerShape(8.dp))
      .padding(8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    Text(
      text = "GR",
      style = MaterialTheme.typography.labelSmall,
      color = palette.amberSolo
    )

    Canvas(
      modifier = Modifier
        .weight(1f)
        .width(20.dp)
    ) {
      val segCount = 18
      val gap = 2.dp.toPx()
      val segH = (size.height - gap * (segCount - 1)) / segCount

      // Top-down LEDs (gain reduction pulls downward from 0 dB top)
      for (i in 0 until segCount) {
        val segFrac = (i + 1).toFloat() / segCount.toFloat()
        val y = i * (segH + gap)
        val active = grFrac >= segFrac
        drawRoundRect(
          color = if (active) palette.amberSolo else palette.amberMuted.copy(alpha = 0.2f),
          topLeft = Offset(0f, y),
          size = Size(size.width, segH),
          cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
        )
      }
    }

    Text(
      text = if (gainReductionDb < 0.1f) "0.0" else String.format("-%.1f", gainReductionDb),
      style = StudioMonoStyle.copy(fontSize = 10.sp),
      color = if (gainReductionDb > 0.2f) palette.amberSolo else palette.textMuted,
      maxLines = 1
    )
  }
}
