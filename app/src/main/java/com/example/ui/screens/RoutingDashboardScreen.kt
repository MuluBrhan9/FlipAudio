package com.example.ui.screens

import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.SettingsSuggest
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioTransportType
import com.example.service.ChannelSwapTileService
import com.example.ui.AudioStudioUiState
import com.example.ui.components.StereoRoutingVisualizer
import com.example.ui.theme.LocalStudioAudioColors
import java.util.Locale

@Composable
fun RoutingDashboardScreen(
  state: AudioStudioUiState,
  onToggleSwap: () -> Unit,
  onStartEngine: () -> Unit,
  onStopEngine: () -> Unit,
  onNavigateToTest: () -> Unit,
  onClearError: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val studioColors = LocalStudioAudioColors.current
  val context = LocalContext.current
  var tilePinFeedback by remember { mutableStateOf<String?>(null) }

  val activeEndpoint = state.hardware?.activeEndpoint
  val transport = activeEndpoint?.transport ?: AudioTransportType.SPEAKER
  val bufferLatencyMs =
    state.hardware?.pipelineBufferLatencyMs(state.settings.latencyTier) ?: 0f

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // Error Banner if capture permission/hardware error occurred
    if (state.engineError != null) {
      item {
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.errorContainer,
          modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Outlined.Info,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
              text = state.engineError,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onClearError) {
              Text("Dismiss")
            }
          }
        }
      }
    }

    // Active Output Device Hero Card
    item {
      ElevatedCard(
        modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp),
        shape = MaterialTheme.shapes.large,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(18.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            shape = MaterialTheme.shapes.medium,
            color =
              if (transport.isHeadset) MaterialTheme.colorScheme.primaryContainer
              else MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(52.dp),
          ) {
            Icon(
              imageVector =
                when (transport) {
                  AudioTransportType.BLUETOOTH_A2DP,
                  AudioTransportType.BLUETOOTH_LE_AUDIO,
                  AudioTransportType.BLUETOOTH_SCO -> Icons.Filled.BluetoothAudio
                  AudioTransportType.USB_AUDIO -> Icons.Filled.Usb
                  AudioTransportType.WIRED -> Icons.Filled.Headphones
                  AudioTransportType.SPEAKER -> Icons.Filled.Speaker
                },
              contentDescription = stringResource(R.string.cd_headset_icon),
              tint =
                if (transport.isHeadset) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(12.dp),
            )
          }

          Spacer(modifier = Modifier.width(14.dp))

          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = activeEndpoint?.name ?: "Built-in Speaker",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = "${transport.displayName} • ${transport.codecSummary}",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              TelemetryChip(
                text = String.format(Locale.US, "%.1f kHz", (state.hardware?.halSampleRateHz ?: 48000) / 1000f),
              )
              TelemetryChip(
                text = String.format(Locale.US, "%.1f ms DSP", bufferLatencyMs),
                accent = studioColors.lowLatency,
              )
            }
          }
        }
      }
    }

    // Master Channel Swap Card
    item {
      ElevatedCard(
        modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp),
        shape = MaterialTheme.shapes.large,
      ) {
        Column(modifier = Modifier.padding(20.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text =
                  if (state.settings.isChannelSwapped) "Channels Swapped (R ↔ L)"
                  else "Normal Stereo (L → L)",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text =
                  if (state.settings.isChannelSwapped)
                    "Enemy audio from game Left plays in your Right ear and vice versa."
                  else "Standard pass-through stereo orientation.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
              checked = state.settings.isChannelSwapped,
              onCheckedChange = { onToggleSwap() },
              modifier = Modifier.testTag("toggle_swap_switch"),
            )
          }

          Spacer(modifier = Modifier.height(20.dp))

          StereoRoutingVisualizer(
            isSwapped = state.settings.isChannelSwapped,
            isLive = state.isEngineRunning || state.activeTestCue != null,
            leftRms = state.leftLevel,
            rightRms = state.rightLevel,
          )

          Spacer(modifier = Modifier.height(20.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Button(
              onClick = {
                if (state.isEngineRunning) onStopEngine() else onStartEngine()
              },
              colors =
                if (state.isEngineRunning)
                  ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                  )
                else ButtonDefaults.buttonColors(),
              modifier =
                Modifier.weight(1f)
                  .heightIn(min = 52.dp)
                  .testTag(if (state.isEngineRunning) "stop_engine_button" else "start_engine_button"),
            ) {
              Icon(
                imageVector = if (state.isEngineRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                contentDescription = null,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text =
                  if (state.isEngineRunning) stringResource(R.string.action_stop_engine)
                  else stringResource(R.string.action_start_engine),
                fontWeight = FontWeight.SemiBold,
              )
            }

            FilledTonalButton(
              onClick = onToggleSwap,
              modifier = Modifier.heightIn(min = 52.dp).testTag("quick_flip_button"),
            ) {
              Icon(imageVector = Icons.Filled.SwapHoriz, contentDescription = null)
              Spacer(modifier = Modifier.width(6.dp))
              Text("Flip")
            }
          }
        }
      }
    }

    // Quick Settings Tile & Notification Controls Card
    item {
      OutlinedCard(
        modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp),
        shape = MaterialTheme.shapes.large,
      ) {
        Column(modifier = Modifier.padding(18.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.NotificationsActive,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
              text = "In-Game Quick Controls",
              style = MaterialTheme.typography.titleMedium,
            )
          }

          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text =
              "While in a match, swipe down the shade to tap the FlipAudio Quick Settings tile or use the persistent notification buttons to flip L ↔ R and cycle Bluetooth latency tiers.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          Spacer(modifier = Modifier.height(14.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
              FilledTonalButton(
                onClick = {
                  val sbm = context.getSystemService(StatusBarManager::class.java)
                  sbm?.requestAddTileService(
                    ComponentName(context, ChannelSwapTileService::class.java),
                    context.getString(R.string.qs_tile_label),
                    Icon.createWithResource(context, R.drawable.ic_qs_swap),
                    context.mainExecutor,
                  ) { resultCode ->
                    tilePinFeedback =
                      when (resultCode) {
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                          "Quick Settings tile added to your shade."
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                          "FlipAudio tile is already in Quick Settings."
                        else -> "You can drag FlipAudio Swap in from Quick Settings Edit."
                      }
                  }
                },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("pin_qs_tile_button"),
              ) {
                Icon(imageVector = Icons.Outlined.SettingsSuggest, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Pin Quick Tile")
              }
            }

            FilledTonalButton(
              onClick = onNavigateToTest,
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("open_audio_test_button"),
            ) {
              Icon(imageVector = Icons.Filled.Tune, contentDescription = null)
              Spacer(modifier = Modifier.width(6.dp))
              Text("Test L/R Ears")
            }
          }

          AnimatedVisibility(visible = tilePinFeedback != null) {
            Text(
              text = tilePinFeedback.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(top = 10.dp),
            )
          }
        }
      }
    }

    // Android Playback Capture Transparency Note
    item {
      Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp),
      ) {
        Row(
          modifier = Modifier.padding(14.dp),
          verticalAlignment = Alignment.Top,
        ) {
          Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Text(
            text =
              "Android AudioPlaybackCapture processes games that allow audio capture (Android 10+). Use Low-Latency mode with Spatial Audio disabled for crisp stereo footstep separation.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun TelemetryChip(
  text: String,
  accent: androidx.compose.ui.graphics.Color? = null,
) {
  Surface(
    shape = MaterialTheme.shapes.small,
    color =
      accent?.copy(alpha = 0.14f) ?: MaterialTheme.colorScheme.surfaceContainerHigh,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelMedium,
      color = accent ?: MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
    )
  }
}
