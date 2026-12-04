package com.example.ui.screens

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.SettingsBluetooth
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.LatencyTier
import com.example.data.ThemePreference
import com.example.ui.AudioStudioUiState
import com.example.ui.theme.LocalStudioAudioColors
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CodecLatencyScreen(
  state: AudioStudioUiState,
  onSelectLatencyTier: (LatencyTier) -> Unit,
  onToggleBypassSpatializer: (Boolean) -> Unit,
  onToggleKeepBluetoothAwake: (Boolean) -> Unit,
  onSelectTheme: (ThemePreference) -> Unit,
  onRequestBluetoothPermission: () -> Unit,
  onRefreshHardware: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val studioColors = LocalStudioAudioColors.current
  val hw = state.hardware
  val active = hw?.activeEndpoint

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // Bluetooth Permission Prompt (Android 12+) if missing
    if (hw != null && !hw.hasBluetoothPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      item {
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.secondaryContainer,
          modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Filled.Bluetooth,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
              text = "Grant Nearby Devices access to display live Bluetooth A2DP / LE Audio connection profiles.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.weight(1f),
            )
            TextButton(
              onClick = onRequestBluetoothPermission,
              modifier = Modifier.testTag("grant_bluetooth_permission_button"),
            ) {
              Text("Grant")
            }
          }
        }
      }
    }

    // Live Codec & Hardware Pipeline Monitor Card
    item {
      ElevatedCard(
        modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp),
        shape = MaterialTheme.shapes.large,
      ) {
        Column(modifier = Modifier.padding(18.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Filled.GraphicEq,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "Live Output & Codec Monitor",
                style = MaterialTheme.typography.titleMedium,
              )
            }
            IconButton(
              onClick = onRefreshHardware,
              modifier = Modifier.testTag("refresh_codec_button"),
            ) {
              Icon(imageVector = Icons.Filled.Refresh, contentDescription = "Refresh device telemetry")
            }
          }

          Spacer(modifier = Modifier.height(12.dp))

          MetricRow(
            label = "Active Headset",
            value = active?.name ?: "None detected",
          )
          MetricRow(
            label = "Transport Path",
            value = active?.transport?.displayName ?: "Built-in Speaker",
          )
          MetricRow(
            label = "Codec / Profile",
            value = active?.transport?.codecSummary ?: "Standard PCM",
          )
          MetricRow(
            label = "Typical Transport Overhead",
            value = active?.transport?.typicalTransportRangeMs ?: "10–20 ms",
          )
          MetricRow(
            label = "HAL Native Rate / Frame",
            value =
              "${hw?.halSampleRateHz ?: 48000} Hz • ${hw?.halFramesPerBuffer ?: 256} frames",
          )
          MetricRow(
            label = "DSP Pipeline Buffer",
            value =
              String.format(
                Locale.US,
                "%.2f ms (%s)",
                hw?.pipelineBufferLatencyMs(state.settings.latencyTier) ?: 0f,
                state.settings.latencyTier.title,
              ),
            valueColor = studioColors.lowLatency,
          )
          MetricRow(
            label = "Device Low-Latency Audio",
            value =
              when {
                hw?.hasProAudioFeature == true -> "Pro Audio + Low Latency"
                hw?.hasLowLatencyFeature == true -> "Supported"
                else -> "Standard HAL"
              },
          )
          MetricRow(
            label = "Bluetooth LE Audio (LC3)",
            value =
              when {
                hw?.leAudioConnected == true -> "Active (Connected)"
                hw?.isLeAudioHardwareSupported == true -> "Hardware Ready"
                hw?.isLeAudioHardwareSupported == false -> "Not Supported on Device"
                else -> "Android 13+ Required"
              },
          )
          MetricRow(
            label = "Bluetooth Classic (A2DP)",
            value = if (hw?.a2dpConnected == true) "Connected" else "Idle",
          )

          if (active != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
              text = "Supported Endpoint Formats",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              active.supportedEncodings.forEach { enc ->
                Surface(
                  shape = MaterialTheme.shapes.small,
                  color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                  Text(
                    text = enc,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  )
                }
              }
              active.supportedSampleRatesHz.take(4).forEach { rate ->
                Surface(
                  shape = MaterialTheme.shapes.small,
                  color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                  Text(
                    text = "${rate / 1000f} kHz",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  )
                }
              }
            }
          }
        }
      }
    }

    // Bluetooth Low-Latency Buffer Tier Card
    item {
      ElevatedCard(
        modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp),
        shape = MaterialTheme.shapes.large,
      ) {
        Column(modifier = Modifier.padding(18.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.Speed,
              contentDescription = null,
              tint = studioColors.lowLatency,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "Bluetooth & DSP Buffer Tuning",
              style = MaterialTheme.typography.titleMedium,
            )
          }
          Spacer(modifier = Modifier.height(12.dp))

          LatencyTier.entries.forEach { tier ->
            val selected = state.settings.latencyTier == tier
            Surface(
              shape = MaterialTheme.shapes.medium,
              color =
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.surfaceContainerLow,
              border =
                if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                else null,
              modifier =
                Modifier.fillMaxWidth()
                  .padding(vertical = 4.dp)
                  .clickable { onSelectLatencyTier(tier) }
                  .testTag("latency_tier_${tier.name.lowercase()}"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                RadioButton(selected = selected, onClick = { onSelectLatencyTier(tier) })
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = tier.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text = tier.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }

          Spacer(modifier = Modifier.height(12.dp))

          ToggleSettingRow(
            title = "Bypass Spatializer DSP",
            subtitle =
              "Sets SPATIALIZATION_BEHAVIOR_NEVER to prevent virtualizer lag and preserve sharp L/R separation.",
            checked = state.settings.bypassSpatializer,
            onCheckedChange = onToggleBypassSpatializer,
            testTag = "toggle_bypass_spatializer",
          )

          Spacer(modifier = Modifier.height(8.dp))

          ToggleSettingRow(
            title = "Keep Bluetooth Link Awake",
            subtitle =
              "Injects sub-audible 1-LSB keepalive frames during silence so wireless buds do not sleep between footsteps.",
            checked = state.settings.keepBluetoothAwake,
            onCheckedChange = onToggleKeepBluetoothAwake,
            testTag = "toggle_keep_bt_awake",
          )
        }
      }
    }

    // System Bluetooth & Theme Preferences Card
    item {
      OutlinedCard(
        modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp),
        shape = MaterialTheme.shapes.large,
      ) {
        Column(modifier = Modifier.padding(18.dp)) {
          Text(
            text = "System Shortcuts & Studio Theme",
            style = MaterialTheme.typography.titleMedium,
          )
          Spacer(modifier = Modifier.height(10.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            OutlinedButton(
              onClick = {
                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
              },
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("open_bt_settings_button"),
            ) {
              Icon(imageVector = Icons.Outlined.SettingsBluetooth, contentDescription = null)
              Spacer(modifier = Modifier.width(6.dp))
              Text(stringResource(R.string.action_open_bt_settings))
            }

            OutlinedButton(
              onClick = {
                context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
              },
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("open_sound_settings_button"),
            ) {
              Icon(imageVector = Icons.Outlined.VolumeUp, contentDescription = null)
              Spacer(modifier = Modifier.width(6.dp))
              Text("Sound Settings")
            }
          }

          Spacer(modifier = Modifier.height(16.dp))
          Text(
            text = "Appearance",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.height(8.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemePreference.entries.forEach { pref ->
              FilterChip(
                selected = state.settings.themePreference == pref,
                onClick = { onSelectTheme(pref) },
                label = { Text(pref.label) },
                modifier = Modifier.testTag("theme_chip_${pref.name.lowercase()}"),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun MetricRow(
  label: String,
  value: String,
  valueColor: androidx.compose.ui.graphics.Color? = null,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.width(12.dp))
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium,
      color = valueColor ?: MaterialTheme.colorScheme.onSurface,
    )
  }
}

@Composable
private fun ToggleSettingRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Spacer(modifier = Modifier.width(12.dp))
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
    )
  }
}
