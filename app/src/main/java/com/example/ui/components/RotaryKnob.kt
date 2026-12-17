package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioMonoStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Tactile pro-audio rotary knob with vertical drag adjustment and double-tap reset.
 */
@Composable
fun RotaryKnob(
  label: String,
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  defaultValue: Float,
  valueFormatted: String,
  onValueChange: (Float) -> Unit,
  modifier: Modifier = Modifier,
  knobSize: Dp = 64.dp,
  bipolar: Boolean = false,
  accentColor: Color = LocalStudioPalette.current.cyanActive,
  enabled: Boolean = true,
  testTag: String = "rotary_knob"
) {
  val palette = LocalStudioPalette.current
  val currentVal by rememberUpdatedState(value)
  val currentOnChange by rememberUpdatedState(onValueChange)

  val minV = valueRange.start
  val maxV = valueRange.endInclusive
  val span = (maxV - minV).coerceAtLeast(1e-4f)
  val normalized = ((value - minV) / span).coerceIn(0f, 1f)

  val activeColor = if (enabled) accentColor else palette.textMuted

  Column(
    modifier = modifier
      .defaultMinSize(minWidth = 64.dp, minHeight = 84.dp)
      .testTag(testTag)
      .semantics {
        contentDescription = "$label: $valueFormatted"
      },
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(4.dp)
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = if (enabled) palette.textSecondary else palette.textMuted,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )

    Box(
      modifier = Modifier
        .size(maxOf(knobSize, 48.dp))
        .pointerInput(enabled, minV, maxV, defaultValue) {
          if (!enabled) return@pointerInput
          detectTapGestures(
            onDoubleTap = { currentOnChange(defaultValue) }
          )
        }
        .pointerInput(enabled, minV, maxV) {
          if (!enabled) return@pointerInput
          detectVerticalDragGestures { change, dragAmount ->
            change.consume()
            val delta = (-dragAmount / 180f) * span
            val next = (currentVal + delta).coerceIn(minV, maxV)
            currentOnChange(next)
          }
        },
      contentAlignment = Alignment.Center
    ) {
      Canvas(modifier = Modifier.size(knobSize)) {
        val strokeW = 4.dp.toPx()
        val arcPad = strokeW / 2f + 2.dp.toPx()
        val arcDiameter = size.minDimension - arcPad * 2f
        val topLeft = Offset(arcPad, arcPad)
        val arcSize = Size(arcDiameter, arcDiameter)

        val startAngle = 135f
        val sweepMax = 270f

        // Background track arc
        drawArc(
          color = palette.recessedWell,
          startAngle = startAngle,
          sweepAngle = sweepMax,
          useCenter = false,
          topLeft = topLeft,
          size = arcSize,
          style = Stroke(width = strokeW, cap = StrokeCap.Round)
        )

        // Active value arc
        if (bipolar) {
          val centerAngle = 270f // 12 o'clock
          val valAngle = startAngle + normalized * sweepMax
          val sweep = valAngle - centerAngle
          drawArc(
            color = activeColor,
            startAngle = centerAngle,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeW, cap = StrokeCap.Round)
          )
        } else {
          drawArc(
            color = activeColor,
            startAngle = startAngle,
            sweepAngle = normalized * sweepMax,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeW, cap = StrokeCap.Round)
          )
        }

        // Machined metallic cap body
        val capRadius = (arcDiameter * 0.36f)
        val center = Offset(size.width / 2f, size.height / 2f)
        drawCircle(
          brush = Brush.verticalGradient(
            colors = listOf(palette.borderBright, palette.panelSurface, palette.recessedWell)
          ),
          radius = capRadius,
          center = center
        )
        drawCircle(
          color = palette.border,
          radius = capRadius,
          center = center,
          style = Stroke(width = 1.2.dp.toPx())
        )

        // Pointer notch
        val angleDeg = startAngle + normalized * sweepMax
        val angleRad = (angleDeg * PI / 180.0).toFloat()
        val innerR = capRadius * 0.35f
        val outerR = capRadius * 0.85f
        val p1 = Offset(
          center.x + cos(angleRad) * innerR,
          center.y + sin(angleRad) * innerR
        )
        val p2 = Offset(
          center.x + cos(angleRad) * outerR,
          center.y + sin(angleRad) * outerR
        )
        drawLine(
          color = activeColor,
          start = p1,
          end = p2,
          strokeWidth = 2.5.dp.toPx(),
          cap = StrokeCap.Round
        )
      }
    }

    Box(
      modifier = Modifier
        .background(palette.recessedWell, RoundedCornerShape(4.dp))
        .border(0.75.dp, palette.border, RoundedCornerShape(4.dp))
        .padding(horizontal = 6.dp, vertical = 2.dp),
      contentAlignment = Alignment.Center
    ) {
      Text(
        text = valueFormatted,
        style = StudioMonoStyle,
        color = if (enabled) palette.textPrimary else palette.textMuted,
        maxLines = 1
      )
    }
  }
}
