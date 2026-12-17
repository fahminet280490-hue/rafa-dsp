package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dsp.DspConstants
import com.example.dsp.EqPreset
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioMonoStyle
import kotlin.math.ln
import kotlin.math.pow

@Composable
fun FifteenBandEqModule(
  eqEnabled: Boolean,
  bandGainsDb: List<Float>,
  activePresetName: String,
  evaluateEqCurve: (Double) -> Double,
  onToggleEq: () -> Unit,
  onBandChange: (Int, Float) -> Unit,
  onSelectPreset: (EqPreset) -> Unit,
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
    // Module Header + Power + Flat Reset
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column {
        Text(
          text = "15-BAND GRAPHIC EQ",
          style = MaterialTheme.typography.titleSmall,
          color = palette.textPrimary
        )
        Text(
          text = "ISO 2/3-OCTAVE • 25 Hz – 16 kHz",
          style = MaterialTheme.typography.labelSmall,
          color = palette.textMuted
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Flat button
        Box(
          modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(palette.panelSurface)
            .border(1.dp, palette.border, RoundedCornerShape(8.dp))
            .clickable { onSelectPreset(EqPreset.FLAT) }
            .testTag("eq_flat_button")
            .padding(horizontal = 12.dp),
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = "FLAT",
            style = MaterialTheme.typography.labelMedium,
            color = palette.textSecondary
          )
        }

        // EQ Active Toggle
        Box(
          modifier = Modifier
            .defaultMinSize(minWidth = 64.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (eqEnabled) palette.cyanMuted.copy(alpha = 0.35f) else palette.panelSurface)
            .border(
              1.dp,
              if (eqEnabled) palette.cyanActive else palette.border,
              RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onToggleEq)
            .testTag("eq_power_button")
            .padding(horizontal = 12.dp),
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = if (eqEnabled) "EQ ON" else "BYPASS",
            style = MaterialTheme.typography.labelMedium,
            color = if (eqEnabled) palette.cyanActive else palette.textMuted
          )
        }
      }
    }

    // Preset chips row (48dp touch height)
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      EqPreset.entries.forEach { preset ->
        val selected = activePresetName == preset.label
        Box(
          modifier = Modifier
            .defaultMinSize(minWidth = 56.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(
              if (selected) palette.cyanActive.copy(alpha = 0.16f) else palette.panelSurface
            )
            .border(
              1.dp,
              if (selected) palette.cyanActive else palette.border,
              RoundedCornerShape(8.dp)
            )
            .clickable { onSelectPreset(preset) }
            .testTag("eq_preset_${preset.name.lowercase()}")
            .padding(horizontal = 12.dp),
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = preset.label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) palette.cyanActive else palette.textSecondary
          )
        }
      }
    }

    // Interactive Live Frequency Response Curve Graph
    EqFrequencyResponseCanvas(
      eqEnabled = eqEnabled,
      bandGainsDb = bandGainsDb,
      evaluateEqCurve = evaluateEqCurve,
      onBandChange = onBandChange,
      modifier = Modifier
        .fillMaxWidth()
        .height(118.dp)
    )

    // 15-Band Precision Vertical Fader Bank (each band 48dp wide for compliant touch targets)
    LazyRow(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f, fill = false)
        .height(210.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
      contentPadding = PaddingValues(horizontal = 2.dp)
    ) {
      items(15) { index ->
        EqBandFaderStrip(
          freqLabel = DspConstants.EQ_BAND_LABELS[index],
          gainDb = bandGainsDb.getOrElse(index) { 0f },
          enabled = eqEnabled,
          onGainChange = { onBandChange(index, it) },
          testTag = "eq_band_$index"
        )
      }
    }
  }
}

@Composable
private fun EqFrequencyResponseCanvas(
  eqEnabled: Boolean,
  bandGainsDb: List<Float>,
  evaluateEqCurve: (Double) -> Double,
  onBandChange: (Int, Float) -> Unit,
  modifier: Modifier = Modifier
) {
  val palette = LocalStudioPalette.current
  val currentOnBandChange by rememberUpdatedState(onBandChange)

  val logMin = remember { ln(20.0) }
  val logMax = remember { ln(22000.0) }

  fun mapTouchToBandAndDb(offset: Offset, width: Float, height: Float) {
    if (width <= 0f || height <= 0f) return
    val xNorm = (offset.x / width).coerceIn(0f, 1f)
    val freq = kotlin.math.exp(logMin + xNorm * (logMax - logMin))
    // Find nearest ISO band
    var nearestIdx = 0
    var bestDist = Double.MAX_VALUE
    for (i in DspConstants.EQ_FREQUENCIES_HZ.indices) {
      val d = kotlin.math.abs(ln(freq) - ln(DspConstants.EQ_FREQUENCIES_HZ[i].toDouble()))
      if (d < bestDist) {
        bestDist = d
        nearestIdx = i
      }
    }
    val yNorm = (1f - offset.y / height).coerceIn(0f, 1f)
    val gainDb = -12f + yNorm * 24f
    currentOnBandChange(nearestIdx, gainDb)
  }

  Box(
    modifier = modifier
      .clip(RoundedCornerShape(8.dp))
      .background(palette.recessedWell)
      .border(1.dp, palette.border, RoundedCornerShape(8.dp))
      .pointerInput(Unit) {
        detectTapGestures { offset ->
          mapTouchToBandAndDb(offset, size.width.toFloat(), size.height.toFloat())
        }
      }
      .pointerInput(Unit) {
        detectDragGestures { change, _ ->
          change.consume()
          mapTouchToBandAndDb(change.position, size.width.toFloat(), size.height.toFloat())
        }
      }
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val w = size.width
      val h = size.height
      val midY = h / 2f

      // Horizontal dB reference lines (+12, +6, 0, -6, -12)
      for (dbTick in listOf(6f, 0f, -6f)) {
        val y = midY - (dbTick / 15f) * (h / 2f)
        drawLine(
          color = if (dbTick == 0f) palette.borderBright else palette.border.copy(alpha = 0.6f),
          start = Offset(0f, y),
          end = Offset(w, y),
          strokeWidth = if (dbTick == 0f) 1.2.dp.toPx() else 0.75.dp.toPx()
        )
      }

      // Vertical logarithmic frequency grid (100, 1k, 10k)
      for (fGrid in listOf(100.0, 1000.0, 10000.0)) {
        val xNorm = ((ln(fGrid) - logMin) / (logMax - logMin)).toFloat()
        val x = xNorm * w
        drawLine(
          color = palette.border.copy(alpha = 0.6f),
          start = Offset(x, 0f),
          end = Offset(x, h),
          strokeWidth = 0.75.dp.toPx()
        )
      }

      // Mini 15-band stems behind curve
      for (i in 0 until 15) {
        val freq = DspConstants.EQ_FREQUENCIES_HZ[i].toDouble()
        val xNorm = ((ln(freq) - logMin) / (logMax - logMin)).toFloat()
        val x = xNorm * w
        val g = if (eqEnabled) bandGainsDb.getOrElse(i) { 0f } else 0f
        val y = midY - (g / 15f) * (h / 2f)
        drawLine(
          color = if (g >= 0f) palette.cyanActive.copy(alpha = 0.35f) else palette.amberSolo.copy(alpha = 0.35f),
          start = Offset(x, midY),
          end = Offset(x, y),
          strokeWidth = 2.dp.toPx()
        )
        drawCircle(
          color = if (eqEnabled) palette.cyanActive else palette.textMuted,
          radius = 2.5.dp.toPx(),
          center = Offset(x, y)
        )
      }

      // Combined biquad magnitude curve
      val points = 96
      val linePath = Path()
      val fillPath = Path()
      val activeColor = if (eqEnabled) palette.cyanActive else palette.textMuted

      for (i in 0..points) {
        val t = i.toFloat() / points.toFloat()
        val freq = kotlin.math.exp(logMin + t * (logMax - logMin))
        val db = if (eqEnabled) evaluateEqCurve(freq).toFloat().coerceIn(-14.5f, 14.5f) else 0f
        val x = t * w
        val y = midY - (db / 15f) * (h / 2f)
        if (i == 0) {
          linePath.moveTo(x, y)
          fillPath.moveTo(x, midY)
          fillPath.lineTo(x, y)
        } else {
          linePath.lineTo(x, y)
          fillPath.lineTo(x, y)
        }
      }
      fillPath.lineTo(w, midY)
      fillPath.close()

      drawPath(
        path = fillPath,
        brush = Brush.verticalGradient(
          colors = listOf(activeColor.copy(alpha = 0.25f), activeColor.copy(alpha = 0.02f))
        )
      )
      drawPath(
        path = linePath,
        color = activeColor,
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
      )
    }

    // Subtle scale corner tags
    Text(
      text = "+12 dB",
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
      color = palette.textMuted,
      modifier = Modifier
        .align(Alignment.TopStart)
        .padding(4.dp)
    )
    Text(
      text = "-12 dB",
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
      color = palette.textMuted,
      modifier = Modifier
        .align(Alignment.BottomStart)
        .padding(4.dp)
    )
    Text(
      text = "SENTUH GRAFIK UNTUK SCULPT EQ",
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
      color = palette.textMuted,
      modifier = Modifier
        .align(Alignment.TopEnd)
        .padding(4.dp)
    )
  }
}

@Composable
private fun EqBandFaderStrip(
  freqLabel: String,
  gainDb: Float,
  enabled: Boolean,
  onGainChange: (Float) -> Unit,
  testTag: String
) {
  val palette = LocalStudioPalette.current
  val currentGain by rememberUpdatedState(gainDb)
  val currentOnChange by rememberUpdatedState(onGainChange)

  Column(
    modifier = Modifier
      .width(48.dp)
      .fillMaxHeight()
      .clip(RoundedCornerShape(8.dp))
      .background(palette.panelSurface)
      .border(0.75.dp, palette.border, RoundedCornerShape(8.dp))
      .padding(vertical = 6.dp, horizontal = 4.dp)
      .testTag(testTag)
      .semantics {
        contentDescription = "$freqLabel Hz EQ: ${String.format("%+.1f", gainDb)} dB"
      },
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(4.dp)
  ) {
    Text(
      text = String.format("%+.1f", gainDb),
      style = StudioMonoStyle.copy(fontSize = 10.sp),
      color = when {
        !enabled -> palette.textMuted
        gainDb > 0.2f -> palette.cyanActive
        gainDb < -0.2f -> palette.amberSolo
        else -> palette.textSecondary
      },
      maxLines = 1
    )

    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .pointerInput(enabled) {
          if (!enabled) return@pointerInput
          detectTapGestures(onDoubleTap = { currentOnChange(0f) })
        }
        .pointerInput(enabled) {
          if (!enabled) return@pointerInput
          detectVerticalDragGestures { change, dragAmount ->
            change.consume()
            val h = size.height.toFloat().coerceAtLeast(60f)
            val deltaDb = (-dragAmount / h) * 24f
            currentOnChange((currentGain + deltaDb).coerceIn(-12f, 12f))
          }
        }
    ) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val centerX = size.width / 2f
        val padY = 10.dp.toPx()
        val trackH = (size.height - padY * 2f).coerceAtLeast(20f)
        val midY = padY + trackH / 2f

        // 0 dB center notch
        drawLine(
          color = palette.borderBright,
          start = Offset(centerX - 10.dp.toPx(), midY),
          end = Offset(centerX + 10.dp.toPx(), midY),
          strokeWidth = 1.dp.toPx()
        )

        // Slot
        val slotW = 4.dp.toPx()
        drawRoundRect(
          color = palette.recessedWell,
          topLeft = Offset(centerX - slotW / 2f, padY),
          size = Size(slotW, trackH),
          cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
        )

        val norm = ((gainDb + 12f) / 24f).coerceIn(0f, 1f)
        val thumbY = padY + trackH * (1f - norm)
        val activeCol = when {
          !enabled -> palette.textMuted
          gainDb >= 0f -> palette.cyanActive
          else -> palette.amberSolo
        }

        // Active fill from 0 dB center to thumb
        val fillTop = minOf(midY, thumbY)
        val fillH = kotlin.math.abs(thumbY - midY)
        drawRoundRect(
          color = activeCol.copy(alpha = 0.75f),
          topLeft = Offset(centerX - slotW / 2f, fillTop),
          size = Size(slotW, fillH),
          cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
        )

        // Thumb cap
        val thumbW = 24.dp.toPx()
        val thumbH = 14.dp.toPx()
        drawRoundRect(
          color = palette.borderBright,
          topLeft = Offset(centerX - thumbW / 2f, thumbY - thumbH / 2f),
          size = Size(thumbW, thumbH),
          cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
        )
        drawLine(
          color = activeCol,
          start = Offset(centerX - thumbW / 2f + 3.dp.toPx(), thumbY),
          end = Offset(centerX + thumbW / 2f - 3.dp.toPx(), thumbY),
          strokeWidth = 2.dp.toPx()
        )
      }
    }

    Text(
      text = freqLabel,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
      color = palette.textPrimary,
      maxLines = 1
    )
  }
}
