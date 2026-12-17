package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioMonoStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompressorModule(
  compEnabled: Boolean,
  thresholdDb: Float,
  ratio: Float,
  attackMs: Float,
  releaseMs: Float,
  makeupDb: Float,
  gainReductionDb: Float,
  onToggleComp: () -> Unit,
  onThresholdChange: (Float) -> Unit,
  onRatioChange: (Float) -> Unit,
  onAttackChange: (Float) -> Unit,
  onReleaseChange: (Float) -> Unit,
  onMakeupChange: (Float) -> Unit,
  modifier: Modifier = Modifier
) {
  val palette = LocalStudioPalette.current

  Column(
    modifier = modifier
      .clip(RoundedCornerShape(12.dp))
      .background(palette.rackSurface)
      .border(1.dp, palette.border, RoundedCornerShape(12.dp))
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    // Header + Power Toggle
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column {
        Text(
          text = "DYNAMICS COMPRESSOR",
          style = MaterialTheme.typography.titleSmall,
          color = palette.textPrimary
        )
        Text(
          text = "SOFT-KNEE STEREO BUS • 6 dB KNEE",
          style = MaterialTheme.typography.labelSmall,
          color = palette.textMuted
        )
      }

      Box(
        modifier = Modifier
          .defaultMinSize(minWidth = 72.dp, minHeight = 48.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(if (compEnabled) palette.amberMuted.copy(alpha = 0.35f) else palette.panelSurface)
          .border(
            1.dp,
            if (compEnabled) palette.amberSolo else palette.border,
            RoundedCornerShape(8.dp)
          )
          .clickable(onClick = onToggleComp)
          .testTag("comp_power_button")
          .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
      ) {
        Text(
          text = if (compEnabled) "COMP ON" else "BYPASS",
          style = MaterialTheme.typography.labelMedium,
          color = if (compEnabled) palette.amberSolo else palette.textMuted
        )
      }
    }

    // Transfer Curve + Gain Reduction Meter
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(144.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      CompressorTransferCurve(
        compEnabled = compEnabled,
        thresholdDb = thresholdDb,
        ratio = ratio,
        makeupDb = makeupDb,
        modifier = Modifier
          .weight(1f)
          .fillMaxHeight()
      )

      GainReductionMeter(
        gainReductionDb = if (compEnabled) gainReductionDb else 0f,
        modifier = Modifier
          .width(56.dp)
          .fillMaxHeight()
      )
    }

    // 5 Dynamics Controls
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceEvenly,
      verticalArrangement = Arrangement.spacedBy(10.dp),
      maxItemsInEachRow = 3
    ) {
      RotaryKnob(
        label = "THRESHOLD",
        value = thresholdDb,
        valueRange = -40f..0f,
        defaultValue = -18f,
        valueFormatted = String.format("%.1f dB", thresholdDb),
        onValueChange = onThresholdChange,
        accentColor = palette.amberSolo,
        enabled = compEnabled,
        testTag = "comp_threshold_knob"
      )
      RotaryKnob(
        label = "RATIO",
        value = ratio,
        valueRange = 1f..20f,
        defaultValue = 4f,
        valueFormatted = if (ratio >= 19.8f) "LIMIT" else String.format("%.1f:1", ratio),
        onValueChange = onRatioChange,
        accentColor = palette.amberSolo,
        enabled = compEnabled,
        testTag = "comp_ratio_knob"
      )
      RotaryKnob(
        label = "MAKE-UP",
        value = makeupDb,
        valueRange = 0f..24f,
        defaultValue = 2f,
        valueFormatted = String.format("+%.1f dB", makeupDb),
        onValueChange = onMakeupChange,
        accentColor = palette.cyanActive,
        enabled = compEnabled,
        testTag = "comp_makeup_knob"
      )
      RotaryKnob(
        label = "ATTACK",
        value = attackMs,
        valueRange = 0.5f..100f,
        defaultValue = 10f,
        valueFormatted = String.format("%.1f ms", attackMs),
        onValueChange = onAttackChange,
        accentColor = palette.cyanActive,
        enabled = compEnabled,
        testTag = "comp_attack_knob"
      )
      RotaryKnob(
        label = "RELEASE",
        value = releaseMs,
        valueRange = 20f..1000f,
        defaultValue = 120f,
        valueFormatted = String.format("%.0f ms", releaseMs),
        onValueChange = onReleaseChange,
        accentColor = palette.cyanActive,
        enabled = compEnabled,
        testTag = "comp_release_knob"
      )
    }
  }
}

@Composable
private fun CompressorTransferCurve(
  compEnabled: Boolean,
  thresholdDb: Float,
  ratio: Float,
  makeupDb: Float,
  modifier: Modifier = Modifier
) {
  val palette = LocalStudioPalette.current

  Box(
    modifier = modifier
      .clip(RoundedCornerShape(8.dp))
      .background(palette.recessedWell)
      .border(1.dp, palette.border, RoundedCornerShape(8.dp))
      .padding(6.dp)
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val w = size.width
      val h = size.height
      val minDb = -60f
      val maxDb = 0f
      val span = maxDb - minDb

      // Grid lines every 15 dB
      for (db in listOf(-45f, -30f, -15f)) {
        val norm = (db - minDb) / span
        val x = norm * w
        val y = h - norm * h
        drawLine(
          color = palette.border.copy(alpha = 0.55f),
          start = Offset(x, 0f),
          end = Offset(x, h),
          strokeWidth = 0.75.dp.toPx()
        )
        drawLine(
          color = palette.border.copy(alpha = 0.55f),
          start = Offset(0f, y),
          end = Offset(w, y),
          strokeWidth = 0.75.dp.toPx()
        )
      }

      // 1:1 Unity reference diagonal
      drawLine(
        color = palette.textMuted.copy(alpha = 0.45f),
        start = Offset(0f, h),
        end = Offset(w, 0f),
        strokeWidth = 1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
      )

      // Threshold vertical indicator
      val threshNorm = ((thresholdDb - minDb) / span).coerceIn(0f, 1f)
      val threshX = threshNorm * w
      drawLine(
        color = palette.amberSolo.copy(alpha = 0.45f),
        start = Offset(threshX, 0f),
        end = Offset(threshX, h),
        strokeWidth = 1.dp.toPx()
      )

      // Soft-knee transfer curve
      val kneeWidth = 6f
      val halfKnee = kneeWidth / 2f
      val path = Path()
      val steps = 64
      for (i in 0..steps) {
        val inDb = minDb + (i.toFloat() / steps) * span
        val outDb = if (!compEnabled) {
          inDb
        } else {
          val overshoot = inDb - thresholdDb
          val gr = when {
            ratio <= 1.01f -> 0f
            overshoot <= -halfKnee -> 0f
            overshoot < halfKnee -> {
              val x = overshoot + halfKnee
              ((1f / ratio - 1f) * x * x) / (2f * kneeWidth)
            }
            else -> (1f / ratio - 1f) * overshoot
          }
          (inDb + gr + makeupDb).coerceIn(minDb, maxDb)
        }

        val x = ((inDb - minDb) / span) * w
        val y = h - ((outDb - minDb) / span) * h
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
      }

      drawPath(
        path = path,
        color = if (compEnabled) palette.amberSolo else palette.textMuted,
        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
      )
    }

    Text(
      text = "TRANSFER CURVE",
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
      color = palette.textMuted,
      modifier = Modifier.align(Alignment.TopStart)
    )
    Text(
      text = String.format("TH %.0f dB • %.1f:1", thresholdDb, ratio),
      style = StudioMonoStyle.copy(fontSize = 10.sp),
      color = palette.amberSolo,
      modifier = Modifier.align(Alignment.BottomEnd)
    )
  }
}
