package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalStudioAudioColors

@Composable
fun StereoRoutingVisualizer(
  isSwapped: Boolean,
  isLive: Boolean,
  leftRms: Float,
  rightRms: Float,
  modifier: Modifier = Modifier,
) {
  val studioColors = LocalStudioAudioColors.current
  val surfaceVariant = MaterialTheme.colorScheme.surfaceContainerHigh
  val outlineColor = MaterialTheme.colorScheme.outlineVariant

  val crossProgress by
    animateFloatAsState(
      targetValue = if (isSwapped) 1f else 0f,
      animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
      label = "channel_swap_animation",
    )

  val animatedLeftRms by
    animateFloatAsState(
      targetValue = leftRms.coerceIn(0f, 1f),
      animationSpec = spring(stiffness = Spring.StiffnessMedium),
      label = "left_rms",
    )
  val animatedRightRms by
    animateFloatAsState(
      targetValue = rightRms.coerceIn(0f, 1f),
      animationSpec = spring(stiffness = Spring.StiffnessMedium),
      label = "right_rms",
    )

  Column(
    modifier =
      modifier.fillMaxWidth().semantics {
        contentDescription =
          if (isSwapped) "Stereo routing swapped: Left source goes to Right ear, Right to Left"
          else "Stereo routing normal: Left goes to Left ear, Right to Right"
      }
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "GAME SOURCE",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Surface(
        shape = MaterialTheme.shapes.small,
        color =
          if (isLive) studioColors.lowLatency.copy(alpha = 0.14f)
          else MaterialTheme.colorScheme.surfaceContainerHigh,
      ) {
        Text(
          text = if (isLive) "LIVE DSP ACTIVE" else "STANDBY",
          style = MaterialTheme.typography.labelSmall,
          color =
            if (isLive) studioColors.lowLatency
            else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
      }
      Text(
        text = "HEADSET EAR",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    Spacer(modifier = Modifier.height(12.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // Source L / R badges
      Column(
        verticalArrangement = Arrangement.spacedBy(24.dp),
        horizontalAlignment = Alignment.Start,
      ) {
        ChannelNodePill(
          code = "L",
          subtitle = "Src Left",
          accentColor = studioColors.leftChannel,
        )
        ChannelNodePill(
          code = "R",
          subtitle = "Src Right",
          accentColor = studioColors.rightChannel,
        )
      }

      // Animated Crossover Canvas
      Canvas(
        modifier =
          Modifier.weight(1f).height(116.dp).padding(horizontal = 10.dp)
      ) {
        val w = size.width
        val h = size.height
        val topY = h * 0.23f
        val bottomY = h * 0.77f

        val targetLeftY = topY + (bottomY - topY) * crossProgress
        val targetRightY = bottomY - (bottomY - topY) * crossProgress

        // Subtle studio grid lines
        drawLine(
          color = outlineColor.copy(alpha = 0.45f),
          start = Offset(0f, h * 0.5f),
          end = Offset(w, h * 0.5f),
          strokeWidth = 1.dp.toPx(),
        )

        // Path from Source Left -> targetLeftY
        val pathL =
          Path().apply {
            moveTo(0f, topY)
            cubicTo(w * 0.45f, topY, w * 0.55f, targetLeftY, w, targetLeftY)
          }
        drawPath(
          path = pathL,
          brush =
            Brush.horizontalGradient(
              colors = listOf(studioColors.leftChannel, studioColors.leftChannel.copy(alpha = 0.85f))
            ),
          style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
        )

        // Path from Source Right -> targetRightY
        val pathR =
          Path().apply {
            moveTo(0f, bottomY)
            cubicTo(w * 0.45f, bottomY, w * 0.55f, targetRightY, w, targetRightY)
          }
        drawPath(
          path = pathR,
          brush =
            Brush.horizontalGradient(
              colors = listOf(studioColors.rightChannel, studioColors.rightChannel.copy(alpha = 0.85f))
            ),
          style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
        )

        // Endpoint terminals
        drawCircle(color = studioColors.leftChannel, radius = 5.dp.toPx(), center = Offset(0f, topY))
        drawCircle(color = studioColors.rightChannel, radius = 5.dp.toPx(), center = Offset(0f, bottomY))
        drawCircle(
          color = studioColors.leftChannel,
          radius = 5.dp.toPx(),
          center = Offset(w, targetLeftY),
        )
        drawCircle(
          color = studioColors.rightChannel,
          radius = 5.dp.toPx(),
          center = Offset(w, targetRightY),
        )

        // Output RMS Meter Strip on the right edge
        val barWidth = 10.dp.toPx()
        val barX = w - barWidth
        if (animatedLeftRms > 0.01f || animatedRightRms > 0.01f) {
          drawRoundRect(
            color = surfaceVariant,
            topLeft = Offset(barX - 16.dp.toPx(), topY - 12.dp.toPx()),
            size = Size(barWidth, 24.dp.toPx()),
            cornerRadius = CornerRadius(4.dp.toPx()),
          )
        }
      }

      // Destination Ear L / R badges with active source color indicator
      Column(
        verticalArrangement = Arrangement.spacedBy(24.dp),
        horizontalAlignment = Alignment.End,
      ) {
        ChannelNodePill(
          code = "L",
          subtitle = if (isSwapped) "Gets R" else "Gets L",
          accentColor = if (isSwapped) studioColors.rightChannel else studioColors.leftChannel,
          rmsLevel = animatedLeftRms,
        )
        ChannelNodePill(
          code = "R",
          subtitle = if (isSwapped) "Gets L" else "Gets R",
          accentColor = if (isSwapped) studioColors.leftChannel else studioColors.rightChannel,
          rmsLevel = animatedRightRms,
        )
      }
    }
  }
}

@Composable
private fun ChannelNodePill(
  code: String,
  subtitle: String,
  accentColor: androidx.compose.ui.graphics.Color,
  rmsLevel: Float = 0f,
) {
  Surface(
    shape = MaterialTheme.shapes.small,
    color = accentColor.copy(alpha = 0.12f),
    tonalElevation = 1.dp,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = MaterialTheme.shapes.small,
        color = accentColor,
      ) {
        Text(
          text = code,
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.surface,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
      }
      Spacer(modifier = Modifier.width(8.dp))
      Column {
        Text(
          text = subtitle,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        if (rmsLevel > 0.01f) {
          Text(
            text = "${(rmsLevel * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = accentColor,
          )
        }
      }
    }
  }
}
