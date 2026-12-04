package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

enum class StereoTestCue(val label: String, val description: String) {
  LEFT_PING("Left Cue", "Three crisp acoustic pings routed to the logical Left channel"),
  RIGHT_PING("Right Cue", "Three crisp acoustic pings routed to the logical Right channel"),
  FOOTSTEP_ALTERNATE(
    "Footsteps L/R",
    "Tactical dual-tone footstep cadence alternating Left then Right",
  ),
  SWEEP_360(
    "L → R Sweep",
    "Continuous stereo pan sweeping smoothly from Left ear to Right ear",
  ),
}

class StereoTestPlayer(context: Context) {

  private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private var activeJob: Job? = null

  private val _activeCue = MutableStateFlow<StereoTestCue?>(null)
  val activeCue: StateFlow<StereoTestCue?> = _activeCue.asStateFlow()

  private val _testPanPosition = MutableStateFlow(0f) // -1f = Left, +1f = Right
  val testPanPosition: StateFlow<Float> = _testPanPosition.asStateFlow()

  fun playCue(cue: StereoTestCue) {
    stop()
    _activeCue.value = cue
    activeJob =
      scope.launch {
        val sampleRate = AudioSwapService.queryOptimalSampleRate(audioManager)
        val halFrames = AudioSwapService.queryHalFramesPerBuffer(audioManager)
        val tier = AudioEngineBus.latencyTier.value
        val bypassSpatial = AudioEngineBus.bypassSpatializer.value

        val attrBuilder =
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2 && bypassSpatial) {
          attrBuilder.setSpatializationBehavior(AudioAttributes.SPATIALIZATION_BEHAVIOR_NEVER)
        }

        val format =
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
        val targetBytes = maxOf(minBytes, halFrames * tier.bufferMultiplier * 4)

        val builder =
          AudioTrack.Builder()
            .setAudioAttributes(attrBuilder.build())
            .setAudioFormat(format)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(targetBytes)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        }

        val track = builder.build()
        AudioSwapService.findPreferredHeadsetDevice(audioManager)?.let {
          track.setPreferredDevice(it)
        }

        try {
          if (track.state != AudioTrack.STATE_INITIALIZED) return@launch
          track.play()

          val chunkFrames = halFrames * 2
          val pcmChunk = ShortArray(chunkFrames * 2)
          val totalDurationSec =
            when (cue) {
              StereoTestCue.LEFT_PING, StereoTestCue.RIGHT_PING -> 1.8
              StereoTestCue.FOOTSTEP_ALTERNATE -> 2.8
              StereoTestCue.SWEEP_360 -> 3.0
            }
          val totalFrames = (sampleRate * totalDurationSec).toInt()
          var frameCursor = 0

          while (isActive && frameCursor < totalFrames) {
            val framesThisChunk = minOf(chunkFrames, totalFrames - frameCursor)
            var panForMeter = 0f

            for (i in 0 until framesThisChunk) {
              val globalFrame = frameCursor + i
              val t = globalFrame.toDouble() / sampleRate

              val (logicalL, logicalR, pan) =
                synthesizeFrame(cue = cue, timeSec = t, durationSec = totalDurationSec)
              panForMeter = pan

              pcmChunk[i * 2] = (logicalL * 24000.0).toInt().coerceIn(-32767, 32767).toShort()
              pcmChunk[i * 2 + 1] = (logicalR * 24000.0).toInt().coerceIn(-32767, 32767).toShort()
            }

            val swapped = AudioEngineBus.isSwapped.value
            val metrics =
              StereoChannelProcessor.processStereoPcm16(
                buffer = pcmChunk,
                sampleCount = framesThisChunk * 2,
                swapChannels = swapped,
              )

            _testPanPosition.value = if (swapped) -panForMeter else panForMeter
            if (!AudioEngineBus.isEngineRunning.value) {
              AudioEngineBus.updateMeters(metrics.leftRms, metrics.rightRms)
            }

            track.write(pcmChunk, 0, framesThisChunk * 2, AudioTrack.WRITE_BLOCKING)
            frameCursor += framesThisChunk
          }
        } finally {
          try {
            track.stop()
          } catch (_: Throwable) {}
          try {
            track.release()
          } catch (_: Throwable) {}
          _activeCue.value = null
          _testPanPosition.value = 0f
          if (!AudioEngineBus.isEngineRunning.value) {
            AudioEngineBus.updateMeters(0f, 0f)
          }
        }
      }
  }

  private fun synthesizeFrame(
    cue: StereoTestCue,
    timeSec: Double,
    durationSec: Double,
  ): Triple<Double, Double, Float> {
    return when (cue) {
      StereoTestCue.LEFT_PING -> {
        val localT = timeSec % 0.6
        val env = exp(-localT * 10.0)
        val tone = (0.7 * sin(2.0 * PI * 587.33 * timeSec) + 0.3 * sin(2.0 * PI * 1174.66 * timeSec)) * env
        Triple(tone, 0.0, -1f)
      }
      StereoTestCue.RIGHT_PING -> {
        val localT = timeSec % 0.6
        val env = exp(-localT * 10.0)
        val tone = (0.7 * sin(2.0 * PI * 659.25 * timeSec) + 0.3 * sin(2.0 * PI * 1318.51 * timeSec)) * env
        Triple(0.0, tone, 1f)
      }
      StereoTestCue.FOOTSTEP_ALTERNATE -> {
        // 4 steps: L (0.0-0.7), R (0.7-1.4), L (1.4-2.1), R (2.1-2.8)
        val stepIndex = (timeSec / 0.7).toInt()
        val localT = timeSec % 0.7
        val env = exp(-localT * 22.0)
        // Tactile thud + crisp heel click
        val thud = sin(2.0 * PI * 140.0 * localT) * 0.65 + sin(2.0 * PI * 920.0 * localT) * 0.35
        val sample = thud * env
        val isLeft = stepIndex % 2 == 0
        if (isLeft) Triple(sample, sample * 0.06, -0.9f)
        else Triple(sample * 0.06, sample, 0.9f)
      }
      StereoTestCue.SWEEP_360 -> {
        val progress = (timeSec / durationSec).coerceIn(0.0, 1.0)
        val pan = (-1.0 + 2.0 * progress).toFloat()
        val leftGain = 1.0 - progress
        val rightGain = progress
        val carrier =
          0.65 * sin(2.0 * PI * 440.0 * timeSec) + 0.35 * sin(2.0 * PI * 880.0 * timeSec)
        Triple(carrier * leftGain, carrier * rightGain, pan)
      }
    }
  }

  fun stop() {
    activeJob?.cancel()
    activeJob = null
    _activeCue.value = null
    _testPanPosition.value = 0f
    if (!AudioEngineBus.isEngineRunning.value) {
      AudioEngineBus.updateMeters(0f, 0f)
    }
  }

  fun release() {
    stop()
    scope.cancel()
  }
}
