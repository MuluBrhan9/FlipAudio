package com.example.audio

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AudioSettingsRepository
import com.example.data.LatencyTier
import com.example.service.ChannelSwapTileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AudioSwapService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private lateinit var settingsRepository: AudioSettingsRepository
  private lateinit var audioManager: AudioManager

  private var mediaProjection: MediaProjection? = null
  private var projectionCallback: MediaProjection.Callback? = null
  private var audioThread: Thread? = null

  @Volatile private var keepRunning = false
  @Volatile private var rebuildTrackRequested = false
  private var noisyReceiverRegistered = false

  private val becomingNoisyReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
          // Headset disconnected — pause channel swap to avoid sudden loudspeaker bleed
          if (AudioEngineBus.isSwapped.value) {
            toggleSwapState()
          }
        }
      }
    }

  override fun onCreate() {
    super.onCreate()
    settingsRepository = AudioSettingsRepository(applicationContext)
    audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
    createNotificationChannel()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_START -> {
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        val resultData: Intent? =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
          } else {
            @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_RESULT_DATA)
          }

        if (resultCode != Activity.RESULT_OK || resultData == null) {
          AudioEngineBus.setError("Screen/audio capture permission was not granted.")
          stopSelf()
          return START_NOT_STICKY
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
          AudioEngineBus.setError(
            "System-wide game capture requires Android 10 or newer. Use the Audio Test tab to verify your headset."
          )
          stopSelf()
          return START_NOT_STICKY
        }

        startForegroundCompat()
        serviceScope.launch {
          val persisted = settingsRepository.settingsFlow.first()
          AudioEngineBus.setSwapped(persisted.isChannelSwapped)
          AudioEngineBus.setLatencyTier(persisted.latencyTier)
          AudioEngineBus.setBypassSpatializer(persisted.bypassSpatializer)
          AudioEngineBus.setKeepBluetoothAwake(persisted.keepBluetoothAwake)
          startAudioPipeline(resultCode, resultData)
        }
      }

      ACTION_TOGGLE_SWAP -> toggleSwapState()

      ACTION_CYCLE_LATENCY -> {
        val entries = LatencyTier.entries
        val next = entries[(AudioEngineBus.latencyTier.value.ordinal + 1) % entries.size]
        AudioEngineBus.setLatencyTier(next)
        rebuildTrackRequested = true
        serviceScope.launch { settingsRepository.setLatencyTier(next) }
        updateNotification()
      }

      ACTION_REBUILD_PIPELINE -> {
        rebuildTrackRequested = true
        updateNotification()
      }

      ACTION_REFRESH_NOTIFICATION -> {
        updateNotification()
        requestTileRefresh()
      }

      ACTION_STOP -> {
        stopAudioPipeline()
        stopSelf()
      }
    }
    return START_NOT_STICKY
  }

  private fun toggleSwapState() {
    val newValue = !AudioEngineBus.isSwapped.value
    AudioEngineBus.setSwapped(newValue)
    serviceScope.launch { settingsRepository.setChannelSwapped(newValue) }
    updateNotification()
    requestTileRefresh()
  }

  private fun startForegroundCompat() {
    val notification = buildNotification()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
          ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  @RequiresApi(Build.VERSION_CODES.Q)
  @SuppressLint("MissingPermission")
  private fun startAudioPipeline(resultCode: Int, resultData: Intent) {
    stopAudioPipeline(resetRunning = false)

    val projectionManager =
      getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    val projection =
      try {
        projectionManager.getMediaProjection(resultCode, resultData)
      } catch (e: Exception) {
        AudioEngineBus.setError("Failed to initialize audio capture: ${e.message}")
        stopSelf()
        return
      }

    if (projection == null) {
      AudioEngineBus.setError("MediaProjection session unavailable.")
      stopSelf()
      return
    }

    val callback =
      object : MediaProjection.Callback() {
        override fun onStop() {
          stopAudioPipeline()
          stopSelf()
        }
      }
    projection.registerCallback(callback, Handler(Looper.getMainLooper()))
    mediaProjection = projection
    projectionCallback = callback

    registerNoisyReceiver()
    AudioEngineBus.setError(null)
    AudioEngineBus.setRunning(true)
    keepRunning = true
    updateNotification()
    requestTileRefresh()

    audioThread =
      Thread(
          {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            runCaptureLoop(projection)
          },
          "FlipAudio-DSP",
        )
        .apply { start() }
  }

  @RequiresApi(Build.VERSION_CODES.Q)
  @SuppressLint("MissingPermission")
  private fun runCaptureLoop(projection: MediaProjection) {
    val sampleRate = queryOptimalSampleRate(audioManager)
    val halFramesPerBuffer = queryHalFramesPerBuffer(audioManager)

    val captureConfig =
      AudioPlaybackCaptureConfiguration.Builder(projection)
        .addMatchingUsage(AudioAttributes.USAGE_GAME)
        .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
        .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
        .excludeUid(Process.myUid())
        .build()

    val inputFormat =
      AudioFormat.Builder()
        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
        .setSampleRate(sampleRate)
        .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
        .build()

    val minRecordBytes =
      AudioRecord.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_IN_STEREO,
        AudioFormat.ENCODING_PCM_16BIT,
      )
    val recordBufferBytes = maxOf(minRecordBytes, halFramesPerBuffer * 4 * 2)

    var audioRecord: AudioRecord? = null
    var audioTrack: AudioTrack? = null

    try {
      audioRecord =
        AudioRecord.Builder()
          .setAudioFormat(inputFormat)
          .setBufferSizeInBytes(recordBufferBytes)
          .setAudioPlaybackCaptureConfig(captureConfig)
          .build()

      if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
        AudioEngineBus.setError(
          "AudioRecord failed to initialize. Ensure Microphone permission is granted."
        )
        return
      }

      var activeTrack = buildLowLatencyOutputTrack(sampleRate, halFramesPerBuffer)
      audioTrack = activeTrack
      if (activeTrack.state != AudioTrack.STATE_INITIALIZED) {
        AudioEngineBus.setError("Low-latency AudioTrack failed to initialize.")
        return
      }

      audioRecord.startRecording()
      activeTrack.play()

      val readShortsCount = halFramesPerBuffer * 2
      val pcmBuffer = ShortArray(readShortsCount)
      var lastMeterUpdateMs = 0L

      while (keepRunning) {
        if (rebuildTrackRequested) {
          rebuildTrackRequested = false
          activeTrack.stop()
          activeTrack.release()
          activeTrack = buildLowLatencyOutputTrack(sampleRate, halFramesPerBuffer)
          audioTrack = activeTrack
          if (activeTrack.state != AudioTrack.STATE_INITIALIZED) break
          activeTrack.play()
        }

        val readCount = audioRecord.read(pcmBuffer, 0, pcmBuffer.size, AudioRecord.READ_BLOCKING)
        if (readCount > 0) {
          val metrics =
            StereoChannelProcessor.processStereoPcm16(
              buffer = pcmBuffer,
              sampleCount = readCount,
              swapChannels = AudioEngineBus.isSwapped.value,
              applyBtKeepAliveDither = AudioEngineBus.keepBluetoothAwake.value,
            )

          activeTrack.write(pcmBuffer, 0, readCount, AudioTrack.WRITE_BLOCKING)

          val now = System.currentTimeMillis()
          if (now - lastMeterUpdateMs >= 45L) {
            lastMeterUpdateMs = now
            AudioEngineBus.updateMeters(metrics.leftRms, metrics.rightRms)
          }
        } else if (readCount < 0) {
          AudioEngineBus.setError("Capture read interrupted (code $readCount).")
          break
        }
      }
    } catch (t: Throwable) {
      AudioEngineBus.setError("Audio DSP loop stopped: ${t.localizedMessage ?: "Unknown error"}")
    } finally {
      try {
        audioRecord?.stop()
      } catch (_: Throwable) {}
      try {
        audioRecord?.release()
      } catch (_: Throwable) {}
      try {
        audioTrack?.stop()
      } catch (_: Throwable) {}
      try {
        audioTrack?.release()
      } catch (_: Throwable) {}

      AudioEngineBus.setRunning(false)
      requestTileRefresh()
    }
  }

  private fun buildLowLatencyOutputTrack(sampleRate: Int, halFramesPerBuffer: Int): AudioTrack {
    val tier = AudioEngineBus.latencyTier.value
    val bypassSpatial = AudioEngineBus.bypassSpatializer.value

    val attrBuilder =
      AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2 && bypassSpatial) {
      attrBuilder.setSpatializationBehavior(AudioAttributes.SPATIALIZATION_BEHAVIOR_NEVER)
    }

    val outFormat =
      AudioFormat.Builder()
        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
        .setSampleRate(sampleRate)
        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
        .build()

    val minBytes =
      AudioTrack.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_OUT_STEREO,
        AudioFormat.ENCODING_PCM_16BIT,
      )
    val desiredFrames = halFramesPerBuffer * tier.bufferMultiplier
    val targetBytes = maxOf(minBytes, desiredFrames * 4)

    AudioEngineBus.updatePipelineStats(sampleRate, targetBytes / 4)

    val builder =
      AudioTrack.Builder()
        .setAudioAttributes(attrBuilder.build())
        .setAudioFormat(outFormat)
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setBufferSizeInBytes(targetBytes)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
    }

    val track = builder.build()
    findPreferredHeadsetDevice(audioManager)?.let { preferred ->
      track.setPreferredDevice(preferred)
    }
    return track
  }

  private fun stopAudioPipeline(resetRunning: Boolean = true) {
    keepRunning = false
    audioThread?.let { thread ->
      try {
        thread.join(500)
      } catch (_: InterruptedException) {}
    }
    audioThread = null

    projectionCallback?.let { cb ->
      try {
        mediaProjection?.unregisterCallback(cb)
      } catch (_: Throwable) {}
    }
    projectionCallback = null
    try {
      mediaProjection?.stop()
    } catch (_: Throwable) {}
    mediaProjection = null

    unregisterNoisyReceiver()

    if (resetRunning) {
      AudioEngineBus.setRunning(false)
      requestTileRefresh()
    }
  }

  private fun registerNoisyReceiver() {
    if (!noisyReceiverRegistered) {
      ContextCompat.registerReceiver(
        this,
        becomingNoisyReceiver,
        IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
        ContextCompat.RECEIVER_NOT_EXPORTED,
      )
      noisyReceiverRegistered = true
    }
  }

  private fun unregisterNoisyReceiver() {
    if (noisyReceiverRegistered) {
      try {
        unregisterReceiver(becomingNoisyReceiver)
      } catch (_: IllegalArgumentException) {}
      noisyReceiverRegistered = false
    }
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java)
      val channel =
        NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
          )
          .apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
          }
      manager.createNotificationChannel(channel)
    }
  }

  private fun buildNotification(): Notification {
    val swapped = AudioEngineBus.isSwapped.value
    val tier = AudioEngineBus.latencyTier.value

    val openAppIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    val toggleSwapIntent =
      PendingIntent.getService(
        this,
        1,
        Intent(this, AudioSwapService::class.java).apply { action = ACTION_TOGGLE_SWAP },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    val cycleLatencyIntent =
      PendingIntent.getService(
        this,
        2,
        Intent(this, AudioSwapService::class.java).apply { action = ACTION_CYCLE_LATENCY },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    val stopIntent =
      PendingIntent.getService(
        this,
        3,
        Intent(this, AudioSwapService::class.java).apply { action = ACTION_STOP },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    val title =
      if (swapped) "Channels Swapped (R ↔ L)" else "Normal Stereo (L → L)"
    val subtitle = "${tier.title} Latency • Tap actions to switch in-game"
    val swapActionLabel = if (swapped) "Switch to Normal" else "Swap L ↔ R"

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_qs_swap)
      .setContentTitle(title)
      .setContentText(subtitle)
      .setContentIntent(openAppIntent)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .addAction(R.drawable.ic_qs_swap, swapActionLabel, toggleSwapIntent)
      .addAction(0, "Tier: ${tier.title}", cycleLatencyIntent)
      .addAction(0, "Stop", stopIntent)
      .build()
  }

  private fun updateNotification() {
    if (AudioEngineBus.isEngineRunning.value) {
      val manager = getSystemService(NotificationManager::class.java)
      manager.notify(NOTIFICATION_ID, buildNotification())
    }
  }

  private fun requestTileRefresh() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      try {
        TileService.requestListeningState(
          applicationContext,
          ComponentName(applicationContext, ChannelSwapTileService::class.java),
        )
      } catch (_: Throwable) {}
    }
  }

  override fun onDestroy() {
    stopAudioPipeline()
    serviceScope.cancel()
    super.onDestroy()
  }

  companion object {
    private const val CHANNEL_ID = "flipaudio_channel_swap"
    private const val NOTIFICATION_ID = 4102

    const val ACTION_START = "com.example.audio.ACTION_START"
    const val ACTION_STOP = "com.example.audio.ACTION_STOP"
    const val ACTION_TOGGLE_SWAP = "com.example.audio.ACTION_TOGGLE_SWAP"
    const val ACTION_CYCLE_LATENCY = "com.example.audio.ACTION_CYCLE_LATENCY"
    const val ACTION_REBUILD_PIPELINE = "com.example.audio.ACTION_REBUILD_PIPELINE"
    const val ACTION_REFRESH_NOTIFICATION = "com.example.audio.ACTION_REFRESH_NOTIFICATION"

    const val EXTRA_RESULT_CODE = "extra_result_code"
    const val EXTRA_RESULT_DATA = "extra_result_data"

    fun startCapture(context: Context, resultCode: Int, data: Intent) {
      val intent =
        Intent(context, AudioSwapService::class.java).apply {
          action = ACTION_START
          putExtra(EXTRA_RESULT_CODE, resultCode)
          putExtra(EXTRA_RESULT_DATA, data)
        }
      ContextCompat.startForegroundService(context, intent)
    }

    fun stopCapture(context: Context) {
      val intent =
        Intent(context, AudioSwapService::class.java).apply { action = ACTION_STOP }
      context.startService(intent)
    }

    fun notifySettingsChanged(context: Context, rebuildPipeline: Boolean = false) {
      if (!AudioEngineBus.isEngineRunning.value) return
      val intent =
        Intent(context, AudioSwapService::class.java).apply {
          action =
            if (rebuildPipeline) ACTION_REBUILD_PIPELINE else ACTION_REFRESH_NOTIFICATION
        }
      context.startService(intent)
    }

    fun queryOptimalSampleRate(audioManager: AudioManager): Int {
      val raw = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
      return raw?.toIntOrNull()?.takeIf { it > 0 } ?: 48000
    }

    fun queryHalFramesPerBuffer(audioManager: AudioManager): Int {
      val raw = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)
      return raw?.toIntOrNull()?.takeIf { it > 0 } ?: 256
    }

    fun findPreferredHeadsetDevice(audioManager: AudioManager): AudioDeviceInfo? {
      val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
      val priorityTypes = buildList {
        add(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
        add(AudioDeviceInfo.TYPE_WIRED_HEADSET)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          add(AudioDeviceInfo.TYPE_USB_HEADSET)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          add(AudioDeviceInfo.TYPE_BLE_HEADSET)
          add(AudioDeviceInfo.TYPE_BLE_SPEAKER)
        }
        add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
      }
      for (type in priorityTypes) {
        val match = outputs.firstOrNull { it.type == type }
        if (match != null) return match
      }
      return null
    }
  }
}
