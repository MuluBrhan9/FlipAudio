package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.audioSettingsDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "flipaudio_settings")

enum class LatencyTier(
  val bufferMultiplier: Int,
  val title: String,
  val subtitle: String,
) {
  ULTRA_LOW(
    bufferMultiplier = 1,
    title = "Ultra-Low",
    subtitle = "1× HAL frame buffer • Minimum delay for wired & LE Audio",
  ),
  BALANCED(
    bufferMultiplier = 2,
    title = "Balanced",
    subtitle = "2× HAL frame buffer • Smooth for Bluetooth A2DP & SBC/AAC",
  ),
  STABLE(
    bufferMultiplier = 4,
    title = "Stable",
    subtitle = "4× HAL frame buffer • Extra jitter protection on noisy wireless links",
  ),
}

enum class ThemePreference(val label: String) {
  SYSTEM("System"),
  LIGHT("Light"),
  DARK("Dark"),
}

data class AudioSettingsState(
  val isChannelSwapped: Boolean = true,
  val latencyTier: LatencyTier = LatencyTier.ULTRA_LOW,
  val bypassSpatializer: Boolean = true,
  val keepBluetoothAwake: Boolean = true,
  val themePreference: ThemePreference = ThemePreference.SYSTEM,
)

class AudioSettingsRepository(private val context: Context) {

  private object Keys {
    val IS_SWAPPED = booleanPreferencesKey("is_channel_swapped")
    val LATENCY_TIER = stringPreferencesKey("latency_tier")
    val BYPASS_SPATIALIZER = booleanPreferencesKey("bypass_spatializer")
    val KEEP_BT_AWAKE = booleanPreferencesKey("keep_bluetooth_awake")
    val THEME_PREF = stringPreferencesKey("theme_preference")
  }

  val settingsFlow: Flow<AudioSettingsState> =
    context.audioSettingsDataStore.data.map { prefs ->
      val tierName = prefs[Keys.LATENCY_TIER] ?: LatencyTier.ULTRA_LOW.name
      val tier = LatencyTier.entries.firstOrNull { it.name == tierName } ?: LatencyTier.ULTRA_LOW
      val themeName = prefs[Keys.THEME_PREF] ?: ThemePreference.SYSTEM.name
      val theme = ThemePreference.entries.firstOrNull { it.name == themeName } ?: ThemePreference.SYSTEM

      AudioSettingsState(
        isChannelSwapped = prefs[Keys.IS_SWAPPED] ?: true,
        latencyTier = tier,
        bypassSpatializer = prefs[Keys.BYPASS_SPATIALIZER] ?: true,
        keepBluetoothAwake = prefs[Keys.KEEP_BT_AWAKE] ?: true,
        themePreference = theme,
      )
    }

  suspend fun setChannelSwapped(swapped: Boolean) {
    context.audioSettingsDataStore.edit { it[Keys.IS_SWAPPED] = swapped }
  }

  suspend fun setLatencyTier(tier: LatencyTier) {
    context.audioSettingsDataStore.edit { it[Keys.LATENCY_TIER] = tier.name }
  }

  suspend fun setBypassSpatializer(bypass: Boolean) {
    context.audioSettingsDataStore.edit { it[Keys.BYPASS_SPATIALIZER] = bypass }
  }

  suspend fun setKeepBluetoothAwake(keepAwake: Boolean) {
    context.audioSettingsDataStore.edit { it[Keys.KEEP_BT_AWAKE] = keepAwake }
  }

  suspend fun setThemePreference(preference: ThemePreference) {
    context.audioSettingsDataStore.edit { it[Keys.THEME_PREF] = preference.name }
  }
}
