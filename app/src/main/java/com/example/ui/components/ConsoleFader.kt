package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dsp.DspConstants
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioMonoStyle
import kotlin.math.pow

/**
 * Audio-taper logarithmic console fader mapping between fader travel [0..1]
 * and dB [-60..+12], placing 0.0 dB at ~75% travel just like hardware consoles.
 */
private fun dbToFaderPos(db: Float): Float {
  return when {
    db <= DspConstants.FADER_MIN_DB -> 0f
    db >= 0f -> 0.75f + (db / DspConstants.FADER_MAX_DB) * 0.25f
    else -> {
      val norm = (db - DspConstants.FADER_MIN_DB) / (0f - DspConstants.FADER_MIN_DB)
      norm.pow(1.45f) * 0.75f
    }
  }.coerceIn(0f, 1f)
}

private fun faderPosToDb(pos: Float): Float {
  val p = pos.coerceIn(0f, 1f)
  return if (p >= 0.75f) {
    ((p - 0.75f) / 0.25f) * DspConstants.FADER_MAX_DB
  } else {
    val norm = (p / 0.75f).pow(1f / 1.45f)
    DspConstants.FADER_MIN_DB + norm * (0f - DspConstants.FADER_MIN_DB)
  }
}

@Composable
fun ConsoleVolumeFader(
  faderDb: Float,
  onFaderChange: (Float) -> Unit,
  modifier: Modifier = Modifier,
  isMuted: Boolean = false
) {
  val palette = LocalStudioPalette.current
  val currentPos = dbToFaderPos(faderDb)
  val currentOnChange by rememberUpdatedState(onFaderChange)
  val currentDbState by rememberUpdatedState(faderDb)
  var trackHeightPx by remember { mutableFloatStateOf(300f) }

  val labelText = if (faderDb <= DspConstants.FADER_MIN_DB + 0.2f) {
    "-∞ dB"
  } else {
    String.format("%+.1f dB", faderDb)
  }

  Column(
    modifier = modifier
      .background(palette.panelSurface, RoundedCornerShape(10.dp))
      .border(1.dp, palette.border, RoundedCornerShape(10.dp))
      .padding(horizontal = 10.dp, vertical = 10.dp)
      .testTag("volume_fader")
      .semantics {
        contentDescription = "Volume Fader: $labelText"
      },
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    Text(
      text = "FADER VOL",
      style = MaterialTheme.typography.labelSmall,
      color = palette.textSecondary
    )

    Row(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically
    ) {
      // Engraved dB scale ticks
      Column(
        modifier = Modifier
          .fillMaxHeight()
          .padding(vertical = 12.dp)
          .width(28.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.End
      ) {
        listOf("+12", "+6", "0", "-6", "-15", "-30", "-∞").forEach { tick ->
          Text(
            text = tick,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = if (tick == "0") palette.cyanActive else palette.textMuted
          )
        }
      }

      // Tactile Fader Well & Cap
      Box(
        modifier = Modifier
          .width(64.dp)
          .fillMaxHeight()
          .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(100f) }
          .pointerInput(Unit) {
            detectTapGestures(
              onDoubleTap = { currentOnChange(0f) }
            )
          }
          .pointerInput(Unit) {
            detectVerticalDragGestures { change, dragAmount ->
              change.consume()
              val capMargin = 22.dp.toPx()
              val usableH = (trackHeightPx - capMargin * 2f).coerceAtLeast(40f)
              val prevPos = dbToFaderPos(currentDbState)
              val nextPos = (prevPos - dragAmount / usableH).coerceIn(0f, 1f)
              currentOnChange(faderPosToDb(nextPos))
            }
          }
      ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
          val capHeight = 40.dp.toPx()
          val capWidth = 44.dp.toPx()
          val padY = capHeight / 2f + 4.dp.toPx()
          val usableH = (size.height - padY * 2f).coerceAtLeast(20f)
          val centerX = size.width / 2f

          // Engraved 0 dB unity line
          val zeroY = padY + usableH * (1f - dbToFaderPos(0f))
          drawLine(
            color = palette.cyanActive.copy(alpha = 0.65f),
            start = Offset(centerX - 24.dp.toPx(), zeroY),
            end = Offset(centerX + 24.dp.toPx(), zeroY),
            strokeWidth = 1.5.dp.toPx()
          )

          // Recessed fader slot
          val slotW = 6.dp.toPx()
          drawRoundRect(
            color = palette.recessedWell,
            topLeft = Offset(centerX - slotW / 2f, padY),
            size = Size(slotW, usableH),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
          )

          // Active glowing level fill below fader cap
          val capCenterY = padY + usableH * (1f - currentPos)
          val activeColor = if (isMuted) palette.muteRed else palette.cyanActive
          drawRoundRect(
            color = activeColor.copy(alpha = 0.7f),
            topLeft = Offset(centerX - slotW / 2f, capCenterY),
            size = Size(slotW, (padY + usableH - capCenterY).coerceAtLeast(0f)),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
          )

          // Machined 3D Fader Cap
          val capTop = capCenterY - capHeight / 2f
          val capLeft = centerX - capWidth / 2f
          drawRoundRect(
            brush = Brush.verticalGradient(
              colors = listOf(palette.borderBright, palette.panelSurface, palette.rackSurface)
            ),
            topLeft = Offset(capLeft, capTop),
            size = Size(capWidth, capHeight),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
          )
          drawRoundRect(
            color = palette.borderBright,
            topLeft = Offset(capLeft, capTop),
            size = Size(capWidth, capHeight),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2.dp.toPx())
          )

          // Center fader cap hairline
          drawLine(
            color = activeColor,
            start = Offset(capLeft + 5.dp.toPx(), capCenterY),
            end = Offset(capLeft + capWidth - 5.dp.toPx(), capCenterY),
            strokeWidth = 2.5.dp.toPx()
          )
        }
      }
    }

    // Numeric dB readout
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .background(palette.recessedWell, RoundedCornerShape(5.dp))
        .border(0.75.dp, palette.border, RoundedCornerShape(5.dp))
        .padding(vertical = 4.dp),
      contentAlignment = Alignment.Center
    ) {
      Text(
        text = labelText,
        style = StudioMonoStyle,
        color = if (isMuted) palette.muteRed else palette.textPrimary,
        maxLines = 1
      )
    }
  }
}
