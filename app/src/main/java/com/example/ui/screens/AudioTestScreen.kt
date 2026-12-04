package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.StereoTestCue
import com.example.ui.AudioStudioUiState
import com.example.ui.theme.LocalStudioAudioColors

@Composable
fun AudioTestScreen(
  state: AudioStudioUiState,
  onToggleSwap: () -> Unit,
  onPlayCue: (StereoTestCue) -> Unit,
  onStopCue: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val studioColors = LocalStudioAudioColors.current
  val animatedPan by
    animateFloatAsState(
      targetValue = state.testPanPosition,
      animationSpec = spring(stiffness = 380f),
      label = "pan_indicator",
    )

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // Visual Studio Acoustic Banner + Quick Swap Control
    item {
      ElevatedCard(
        modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp),
        shape = MaterialTheme.shapes.large,
      ) {
        Column {
          Box(modifier = Modifier.fillMaxWidth().height(150.dp)) {
            Image(
              painter = painterResource(id = R.drawable.img_acoustic_radar_1796370871004),
              contentDescription = "Acoustic stereo field orientation diagram",
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize().clip(MaterialTheme.shapes.large),
            )
            Surface(
              shape = MaterialTheme.shapes.small,
              color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
              modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Filled.SwapHoriz,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text =
                    if (state.settings.isChannelSwapped) "Test Mode: Swapped (R ↔ L)"
                    else "Test Mode: Normal (L → L)",
                  style = MaterialTheme.typography.labelLarge,
                )
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Headset Orientation Check",
                style = MaterialTheme.typography.titleMedium,
              )
              Text(
                text =
                  "Play directional pings or tactical footsteps to verify left/right ear positioning through the active swap state.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
              checked = state.settings.isChannelSwapped,
              onCheckedChange = { onToggleSwap() },
              modifier = Modifier.testTag("test_screen_swap_switch"),
            )
          }
        }
      }
    }

    // Live Panning Radar Bar
    item {
      OutlinedCard(
        modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp),
        shape = MaterialTheme.shapes.large,
      ) {
        Column(modifier = Modifier.padding(18.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "PHYSICAL LEFT EAR",
              style = MaterialTheme.typography.labelSmall,
              color =
                if (state.settings.isChannelSwapped) studioColors.rightChannel
                else studioColors.leftChannel,
            )
            Text(
              text = state.activeTestCue?.label ?: "READY",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = "PHYSICAL RIGHT EAR",
              style = MaterialTheme.typography.labelSmall,
              color =
                if (state.settings.isChannelSwapped) studioColors.leftChannel
                else studioColors.rightChannel,
            )
          }

          Spacer(modifier = Modifier.height(12.dp))

          val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
          val indicatorColor =
            when {
              animatedPan < -0.1f -> studioColors.leftChannel
              animatedPan > 0.1f -> studioColors.rightChannel
              else -> MaterialTheme.colorScheme.primary
            }

          Canvas(modifier = Modifier.fillMaxWidth().height(28.dp)) {
            val midY = size.height / 2f
            drawLine(
              color = trackColor,
              start = Offset(12.dp.toPx(), midY),
              end = Offset(size.width - 12.dp.toPx(), midY),
              strokeWidth = 8.dp.toPx(),
              cap = StrokeCap.Round,
            )
            // Center tick
            drawLine(
              color = trackColor,
              start = Offset(size.width / 2f, 2.dp.toPx()),
              end = Offset(size.width / 2f, size.height - 2.dp.toPx()),
              strokeWidth = 2.dp.toPx(),
            )
            // Active pan marker (-1f = left, +1f = right)
            val usableWidth = size.width - 24.dp.toPx()
            val markerX = 12.dp.toPx() + ((animatedPan + 1f) / 2f) * usableWidth
            drawCircle(
              color = indicatorColor,
              radius = if (state.activeTestCue != null) 10.dp.toPx() else 6.dp.toPx(),
              center = Offset(markerX, midY),
            )
          }
        }
      }
    }

    // Directional Cue Buttons
    item {
      Column(
        modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          CueActionCard(
            cue = StereoTestCue.LEFT_PING,
            isPlaying = state.activeTestCue == StereoTestCue.LEFT_PING,
            icon = Icons.Filled.VolumeUp,
            accent = studioColors.leftChannel,
            onClick = { onPlayCue(StereoTestCue.LEFT_PING) },
            modifier = Modifier.weight(1f).testTag("test_cue_left_ping"),
          )
          CueActionCard(
            cue = StereoTestCue.RIGHT_PING,
            isPlaying = state.activeTestCue == StereoTestCue.RIGHT_PING,
            icon = Icons.Filled.VolumeUp,
            accent = studioColors.rightChannel,
            onClick = { onPlayCue(StereoTestCue.RIGHT_PING) },
            modifier = Modifier.weight(1f).testTag("test_cue_right_ping"),
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          CueActionCard(
            cue = StereoTestCue.FOOTSTEP_ALTERNATE,
            isPlaying = state.activeTestCue == StereoTestCue.FOOTSTEP_ALTERNATE,
            icon = Icons.Filled.DirectionsRun,
            accent = MaterialTheme.colorScheme.primary,
            onClick = { onPlayCue(StereoTestCue.FOOTSTEP_ALTERNATE) },
            modifier = Modifier.weight(1f).testTag("test_cue_footsteps"),
          )
          CueActionCard(
            cue = StereoTestCue.SWEEP_360,
            isPlaying = state.activeTestCue == StereoTestCue.SWEEP_360,
            icon = Icons.Filled.GraphicEq,
            accent = studioColors.lowLatency,
            onClick = { onPlayCue(StereoTestCue.SWEEP_360) },
            modifier = Modifier.weight(1f).testTag("test_cue_sweep"),
          )
        }

        if (state.activeTestCue != null) {
          FilledTonalButton(
            onClick = onStopCue,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("stop_test_cue_button"),
          ) {
            Icon(imageVector = Icons.Filled.Stop, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Stop Test Audio")
          }
        }
      }
    }
  }
}

@Composable
private fun CueActionCard(
  cue: StereoTestCue,
  isPlaying: Boolean,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  accent: androidx.compose.ui.graphics.Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  ElevatedCard(
    onClick = onClick,
    modifier = modifier.heightIn(min = 124.dp),
    shape = MaterialTheme.shapes.medium,
  ) {
    Column(
      modifier = Modifier.fillMaxSize().padding(14.dp),
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = MaterialTheme.shapes.small,
          color = accent.copy(alpha = 0.14f),
        ) {
          Icon(
            imageVector = if (isPlaying) Icons.Filled.Stop else icon,
            contentDescription = cue.label,
            tint = accent,
            modifier = Modifier.padding(8.dp),
          )
        }
        if (isPlaying) {
          Text(
            text = "PLAYING",
            style = MaterialTheme.typography.labelSmall,
            color = accent,
          )
        }
      }

      Spacer(modifier = Modifier.height(10.dp))

      Column {
        Text(
          text = cue.label,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = cue.description,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
        )
      }
    }
  }
}
