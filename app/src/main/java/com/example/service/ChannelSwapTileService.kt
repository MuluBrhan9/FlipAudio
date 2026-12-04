package com.example.service

import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.R
import com.example.audio.AudioEngineBus
import com.example.audio.AudioSwapService
import com.example.data.AudioSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ChannelSwapTileService : TileService() {

  private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private lateinit var settingsRepository: AudioSettingsRepository

  override fun onCreate() {
    super.onCreate()
    settingsRepository = AudioSettingsRepository(applicationContext)
  }

  override fun onStartListening() {
    super.onStartListening()
    tileScope.launch {
      val persisted = settingsRepository.settingsFlow.first()
      AudioEngineBus.setSwapped(persisted.isChannelSwapped)
      updateTileState(
        swapped = persisted.isChannelSwapped,
        running = AudioEngineBus.isEngineRunning.value,
      )
    }
  }

  override fun onClick() {
    super.onClick()
    tileScope.launch {
      val newValue = !AudioEngineBus.isSwapped.value
      AudioEngineBus.setSwapped(newValue)
      settingsRepository.setChannelSwapped(newValue)

      val running = AudioEngineBus.isEngineRunning.value
      if (running) {
        startService(
          Intent(applicationContext, AudioSwapService::class.java).apply {
            action = AudioSwapService.ACTION_REFRESH_NOTIFICATION
          }
        )
      }
      updateTileState(swapped = newValue, running = running)
    }
  }

  private fun updateTileState(swapped: Boolean, running: Boolean) {
    val tile = qsTile ?: return
    tile.label = getString(R.string.qs_tile_label)
    tile.state = if (swapped) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val directionLabel =
        if (swapped) getString(R.string.qs_tile_swapped) else getString(R.string.qs_tile_normal)
      val statusSuffix = if (running) "Live" else "Standby"
      tile.subtitle = "$directionLabel • $statusSuffix"
    }
    tile.updateTile()
  }

  override fun onDestroy() {
    tileScope.cancel()
    super.onDestroy()
  }
}
