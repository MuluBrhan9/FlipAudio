package com.example.audio

import com.example.data.LatencyTier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object AudioEngineBus {

  private val _isEngineRunning = MutableStateFlow(false)
  val isEngineRunning: StateFlow<Boolean> = _isEngineRunning.asStateFlow()

  private val _isSwapped = MutableStateFlow(true)
  val isSwapped: StateFlow<Boolean> = _isSwapped.asStateFlow()

  private val _latencyTier = MutableStateFlow(LatencyTier.ULTRA_LOW)
  val latencyTier: StateFlow<LatencyTier> = _latencyTier.asStateFlow()

  private val _bypassSpatializer = MutableStateFlow(true)
  val bypassSpatializer: StateFlow<Boolean> = _bypassSpatializer.asStateFlow()

  private val _keepBluetoothAwake = MutableStateFlow(true)
  val keepBluetoothAwake: StateFlow<Boolean> = _keepBluetoothAwake.asStateFlow()

  private val _leftLevel = MutableStateFlow(0f)
  val leftLevel: StateFlow<Float> = _leftLevel.asStateFlow()

  private val _rightLevel = MutableStateFlow(0f)
  val rightLevel: StateFlow<Float> = _rightLevel.asStateFlow()

  private val _activeSampleRateHz = MutableStateFlow(48000)
  val activeSampleRateHz: StateFlow<Int> = _activeSampleRateHz.asStateFlow()

  private val _activeBufferFrames = MutableStateFlow(256)
  val activeBufferFrames: StateFlow<Int> = _activeBufferFrames.asStateFlow()

  private val _engineError = MutableStateFlow<String?>(null)
  val engineError: StateFlow<String?> = _engineError.asStateFlow()

  fun setRunning(running: Boolean) {
    _isEngineRunning.value = running
    if (!running) {
      _leftLevel.value = 0f
      _rightLevel.value = 0f
    }
  }

  fun setSwapped(swapped: Boolean) {
    _isSwapped.value = swapped
  }

  fun setLatencyTier(tier: LatencyTier) {
    _latencyTier.value = tier
  }

  fun setBypassSpatializer(bypass: Boolean) {
    _bypassSpatializer.value = bypass
  }

  fun setKeepBluetoothAwake(keepAwake: Boolean) {
    _keepBluetoothAwake.value = keepAwake
  }

  fun updateMeters(left: Float, right: Float) {
    _leftLevel.value = left
    _rightLevel.value = right
  }

  fun updatePipelineStats(sampleRateHz: Int, bufferFrames: Int) {
    _activeSampleRateHz.value = sampleRateHz
    _activeBufferFrames.value = bufferFrames
  }

  fun setError(message: String?) {
    _engineError.value = message
  }
}
