package com.example.ui

import android.app.Application
import android.content.ComponentName
import android.os.Build
import android.service.quicksettings.TileService
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioDeviceMonitor
import com.example.audio.AudioEngineBus
import com.example.audio.AudioHardwareSnapshot
import com.example.audio.AudioSwapService
import com.example.audio.StereoTestCue
import com.example.audio.StereoTestPlayer
import com.example.data.AudioSettingsRepository
import com.example.data.AudioSettingsState
import com.example.data.LatencyTier
import com.example.data.ThemePreference
import com.example.service.ChannelSwapTileService
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AudioStudioUiState(
  val settings: AudioSettingsState = AudioSettingsState(),
  val isEngineRunning: Boolean = false,
  val leftLevel: Float = 0f,
  val rightLevel: Float = 0f,
  val activeSampleRateHz: Int = 48000,
  val activeBufferFrames: Int = 256,
  val engineError: String? = null,
  val hardware: AudioHardwareSnapshot? = null,
  val activeTestCue: StereoTestCue? = null,
  val testPanPosition: Float = 0f,
)

class AudioStudioViewModel(application: Application) : AndroidViewModel(application) {

  private val appContext = application.applicationContext
  private val settingsRepository = AudioSettingsRepository(appContext)
  private val deviceMonitor = AudioDeviceMonitor(appContext)
  private val testPlayer = StereoTestPlayer(appContext)

  val uiState: StateFlow<AudioStudioUiState> =
    combine(
        settingsRepository.settingsFlow,
        AudioEngineBus.isEngineRunning,
        AudioEngineBus.leftLevel,
        AudioEngineBus.rightLevel,
        AudioEngineBus.activeSampleRateHz,
        AudioEngineBus.activeBufferFrames,
        AudioEngineBus.engineError,
        deviceMonitor.snapshot,
        testPlayer.activeCue,
        testPlayer.testPanPosition,
      ) { values ->
        val settings = values[0] as AudioSettingsState
        val running = values[1] as Boolean
        val left = values[2] as Float
        val right = values[3] as Float
        val sampleRate = values[4] as Int
        val bufferFrames = values[5] as Int
        val error = values[6] as String?
        val hw = values[7] as AudioHardwareSnapshot
        val testCue = values[8] as StereoTestCue?
        val testPan = values[9] as Float

        AudioStudioUiState(
          settings = settings,
          isEngineRunning = running,
          leftLevel = left,
          rightLevel = right,
          activeSampleRateHz = sampleRate,
          activeBufferFrames = bufferFrames,
          engineError = error,
          hardware = hw,
          activeTestCue = testCue,
          testPanPosition = testPan,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AudioStudioUiState(),
      )

  init {
    deviceMonitor.start()
    viewModelScope.launch {
      settingsRepository.settingsFlow.collect { prefs ->
        AudioEngineBus.setSwapped(prefs.isChannelSwapped)
        AudioEngineBus.setLatencyTier(prefs.latencyTier)
        AudioEngineBus.setBypassSpatializer(prefs.bypassSpatializer)
        AudioEngineBus.setKeepBluetoothAwake(prefs.keepBluetoothAwake)
      }
    }
  }

  fun toggleChannelSwap() {
    val next = !uiState.value.settings.isChannelSwapped
    AudioEngineBus.setSwapped(next)
    viewModelScope.launch {
      settingsRepository.setChannelSwapped(next)
      AudioSwapService.notifySettingsChanged(appContext, rebuildPipeline = false)
      requestTileRefresh()
    }
  }

  fun selectLatencyTier(tier: LatencyTier) {
    AudioEngineBus.setLatencyTier(tier)
    viewModelScope.launch {
      settingsRepository.setLatencyTier(tier)
      AudioSwapService.notifySettingsChanged(appContext, rebuildPipeline = true)
    }
  }

  fun setBypassSpatializer(bypass: Boolean) {
    AudioEngineBus.setBypassSpatializer(bypass)
    viewModelScope.launch {
      settingsRepository.setBypassSpatializer(bypass)
      AudioSwapService.notifySettingsChanged(appContext, rebuildPipeline = true)
    }
  }

  fun setKeepBluetoothAwake(keepAwake: Boolean) {
    AudioEngineBus.setKeepBluetoothAwake(keepAwake)
    viewModelScope.launch {
      settingsRepository.setKeepBluetoothAwake(keepAwake)
      AudioSwapService.notifySettingsChanged(appContext, rebuildPipeline = false)
    }
  }

  fun setThemePreference(preference: ThemePreference) {
    viewModelScope.launch { settingsRepository.setThemePreference(preference) }
  }

  fun stopEngine() {
    AudioSwapService.stopCapture(appContext)
    requestTileRefresh()
  }

  fun playTestCue(cue: StereoTestCue) {
    if (uiState.value.activeTestCue == cue) {
      testPlayer.stop()
    } else {
      testPlayer.playCue(cue)
    }
  }

  fun stopTestCue() {
    testPlayer.stop()
  }

  fun refreshHardwareMonitor() {
    deviceMonitor.refresh()
  }

  fun clearError() {
    AudioEngineBus.setError(null)
  }

  private fun requestTileRefresh() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      try {
        TileService.requestListeningState(
          appContext,
          ComponentName(appContext, ChannelSwapTileService::class.java),
        )
      } catch (_: Throwable) {}
    }
  }

  override fun onCleared() {
    deviceMonitor.stop()
    testPlayer.release()
    super.onCleared()
  }
}
