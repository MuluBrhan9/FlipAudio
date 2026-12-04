package com.example.audio

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.Spatializer
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.data.LatencyTier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AudioTransportType(
  val displayName: String,
  val isHeadset: Boolean,
  val isWireless: Boolean,
  val typicalTransportRangeMs: String,
  val codecSummary: String,
) {
  WIRED(
    displayName = "Wired 3.5mm",
    isHeadset = true,
    isWireless = false,
    typicalTransportRangeMs = "5–12 ms",
    codecSummary = "Direct Analog PCM",
  ),
  USB_AUDIO(
    displayName = "USB-C Audio",
    isHeadset = true,
    isWireless = false,
    typicalTransportRangeMs = "8–18 ms",
    codecSummary = "USB Isochronous PCM",
  ),
  BLUETOOTH_LE_AUDIO(
    displayName = "Bluetooth LE Audio",
    isHeadset = true,
    isWireless = true,
    typicalTransportRangeMs = "20–40 ms",
    codecSummary = "LC3 Low-Latency",
  ),
  BLUETOOTH_A2DP(
    displayName = "Bluetooth A2DP",
    isHeadset = true,
    isWireless = true,
    typicalTransportRangeMs = "100–200 ms",
    codecSummary = "A2DP Media Stream",
  ),
  BLUETOOTH_SCO(
    displayName = "Bluetooth HFP/SCO",
    isHeadset = true,
    isWireless = true,
    typicalTransportRangeMs = "60–120 ms",
    codecSummary = "Mono Voice Profile (Avoid for Stereo)",
  ),
  SPEAKER(
    displayName = "Built-in Speaker",
    isHeadset = false,
    isWireless = false,
    typicalTransportRangeMs = "10–20 ms",
    codecSummary = "Internal Stereo Speaker",
  ),
}

data class OutputEndpointInfo(
  val id: Int,
  val name: String,
  val transport: AudioTransportType,
  val supportedSampleRatesHz: List<Int>,
  val supportedEncodings: List<String>,
  val maxChannelCount: Int,
  val isActivePreferred: Boolean,
)

data class AudioHardwareSnapshot(
  val activeEndpoint: OutputEndpointInfo?,
  val allEndpoints: List<OutputEndpointInfo>,
  val halSampleRateHz: Int,
  val halFramesPerBuffer: Int,
  val hasLowLatencyFeature: Boolean,
  val hasProAudioFeature: Boolean,
  val isBluetoothEnabled: Boolean,
  val hasBluetoothPermission: Boolean,
  val isLeAudioHardwareSupported: Boolean?,
  val a2dpConnected: Boolean,
  val leAudioConnected: Boolean,
  val isSystemSpatializerActive: Boolean,
) {
  fun pipelineBufferLatencyMs(tier: LatencyTier): Float {
    if (halSampleRateHz <= 0) return 0f
    return (halFramesPerBuffer * tier.bufferMultiplier * 1000f) / halSampleRateHz
  }
}

class AudioDeviceMonitor(private val context: Context) {

  private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
  private val bluetoothManager =
    context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
  private val mainHandler = Handler(Looper.getMainLooper())

  private val _snapshot = MutableStateFlow(captureSnapshot())
  val snapshot: StateFlow<AudioHardwareSnapshot> = _snapshot.asStateFlow()

  private var registered = false

  private val deviceCallback =
    object : AudioDeviceCallback() {
      override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
        refresh()
      }

      override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
        refresh()
      }
    }

  private val bluetoothStateReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(context: Context?, intent: Intent?) {
        refresh()
      }
    }

  fun start() {
    if (registered) return
    audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler)
    val filter =
      IntentFilter().apply {
        addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
      }
    ContextCompat.registerReceiver(
      context,
      bluetoothStateReceiver,
      filter,
      ContextCompat.RECEIVER_EXPORTED,
    )
    registered = true
    refresh()
  }

  fun stop() {
    if (!registered) return
    audioManager.unregisterAudioDeviceCallback(deviceCallback)
    try {
      context.unregisterReceiver(bluetoothStateReceiver)
    } catch (_: IllegalArgumentException) {}
    registered = false
  }

  fun refresh() {
    _snapshot.value = captureSnapshot()
  }

  @SuppressLint("MissingPermission")
  private fun captureSnapshot(): AudioHardwareSnapshot {
    val halSampleRate = AudioSwapService.queryOptimalSampleRate(audioManager)
    val halFrames = AudioSwapService.queryHalFramesPerBuffer(audioManager)

    val pm = context.packageManager
    val hasLowLatency = pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY)
    val hasProAudio = pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO)

    val hasBtPermission =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
          PackageManager.PERMISSION_GRANTED
      } else {
        true
      }

    val btAdapter = bluetoothManager?.adapter
    val btEnabled = btAdapter?.isEnabled == true

    val leAudioSupported: Boolean? =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && btAdapter != null) {
        try {
          btAdapter.isLeAudioSupported == BluetoothStatusCodes.FEATURE_SUPPORTED
        } catch (_: Throwable) {
          null
        }
      } else {
        null
      }

    var a2dpConnected = false
    var leAudioConnected = false
    if (hasBtPermission && btAdapter != null && btEnabled) {
      a2dpConnected =
        try {
          btAdapter.getProfileConnectionState(BluetoothProfile.A2DP) ==
            BluetoothProfile.STATE_CONNECTED
        } catch (_: Throwable) {
          false
        }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        leAudioConnected =
          try {
            btAdapter.getProfileConnectionState(BluetoothProfile.LE_AUDIO) ==
              BluetoothProfile.STATE_CONNECTED
          } catch (_: Throwable) {
            false
          }
      }
    }

    val rawOutputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    val preferred = AudioSwapService.findPreferredHeadsetDevice(audioManager)

    val mappedEndpoints =
      rawOutputs
        .mapNotNull { device -> mapDevice(device, preferred?.id) }
        .sortedByDescending { it.isActivePreferred }

    val activeEndpoint =
      mappedEndpoints.firstOrNull { it.isActivePreferred }
        ?: mappedEndpoints.firstOrNull { it.transport.isHeadset }
        ?: mappedEndpoints.firstOrNull()

    val spatializerActive =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2) {
        try {
          val spatializer = audioManager.spatializer
          spatializer.isEnabled &&
            spatializer.immersiveAudioLevel != Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE
        } catch (_: Throwable) {
          false
        }
      } else {
        false
      }

    return AudioHardwareSnapshot(
      activeEndpoint = activeEndpoint,
      allEndpoints = mappedEndpoints,
      halSampleRateHz = halSampleRate,
      halFramesPerBuffer = halFrames,
      hasLowLatencyFeature = hasLowLatency,
      hasProAudioFeature = hasProAudio,
      isBluetoothEnabled = btEnabled,
      hasBluetoothPermission = hasBtPermission,
      isLeAudioHardwareSupported = leAudioSupported,
      a2dpConnected = a2dpConnected,
      leAudioConnected = leAudioConnected,
      isSystemSpatializerActive = spatializerActive,
    )
  }

  private fun mapDevice(device: AudioDeviceInfo, preferredId: Int?): OutputEndpointInfo? {
    val transport =
      when (device.type) {
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> AudioTransportType.WIRED
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE -> AudioTransportType.USB_AUDIO
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> AudioTransportType.BLUETOOTH_A2DP
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> AudioTransportType.BLUETOOTH_SCO
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioTransportType.SPEAKER
        else -> {
          if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
              (device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
          ) {
            AudioTransportType.BLUETOOTH_LE_AUDIO
          } else {
            return null
          }
        }
      }

    val productLabel =
      device.productName?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: transport.displayName

    val rates =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && device.audioProfiles.isNotEmpty()) {
        device.audioProfiles.flatMap { it.sampleRates.toList() }.distinct().sorted()
      } else {
        device.sampleRates.toList().distinct().sorted()
      }

    val encodingCodes =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && device.audioProfiles.isNotEmpty()) {
        device.audioProfiles.map { it.format }.distinct()
      } else {
        device.encodings.toList().distinct()
      }

    val encodingLabels =
      encodingCodes.map(::encodingLabel).distinct().ifEmpty { listOf("PCM 16-bit") }

    val maxChannels = device.channelCounts.maxOrNull() ?: 2

    return OutputEndpointInfo(
      id = device.id,
      name = productLabel,
      transport = transport,
      supportedSampleRatesHz = rates.ifEmpty { listOf(48000) },
      supportedEncodings = encodingLabels,
      maxChannelCount = maxChannels,
      isActivePreferred = device.id == preferredId,
    )
  }

  private fun encodingLabel(encoding: Int): String =
    when (encoding) {
      AudioFormat.ENCODING_PCM_16BIT -> "PCM 16-bit"
      AudioFormat.ENCODING_PCM_8BIT -> "PCM 8-bit"
      AudioFormat.ENCODING_PCM_FLOAT -> "PCM Float32"
      AudioFormat.ENCODING_PCM_24BIT_PACKED -> "PCM 24-bit"
      AudioFormat.ENCODING_PCM_32BIT -> "PCM 32-bit"
      AudioFormat.ENCODING_AAC_LC -> "AAC-LC"
      AudioFormat.ENCODING_AAC_ELD -> "AAC-ELD"
      AudioFormat.ENCODING_AAC_HE_V1,
      AudioFormat.ENCODING_AAC_HE_V2 -> "HE-AAC"
      AudioFormat.ENCODING_OPUS -> "Opus"
      AudioFormat.ENCODING_DOLBY_TRUEHD -> "TrueHD"
      AudioFormat.ENCODING_AC3 -> "AC-3"
      else -> "Format #$encoding"
    }
}
