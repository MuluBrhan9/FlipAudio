package com.example.audio

import kotlin.math.abs
import kotlin.math.sqrt

data class ChannelMetrics(
  val leftRms: Float,
  val rightRms: Float,
  val isSilent: Boolean,
)

object StereoChannelProcessor {

  /**
   * Processes interleaved 16-bit stereo PCM samples in-place.
   * When [swapChannels] is true, Left (even index) and Right (odd index) samples are swapped.
   * Returns normalized RMS amplitudes (0f..1f) of the *output* Left and Right channels.
   */
  fun processStereoPcm16(
    buffer: ShortArray,
    sampleCount: Int,
    swapChannels: Boolean,
    applyBtKeepAliveDither: Boolean = false,
  ): ChannelMetrics {
    val pairLimit = sampleCount - (sampleCount % 2)
    if (pairLimit <= 0) return ChannelMetrics(0f, 0f, true)

    var sumSqLeft = 0.0
    var sumSqRight = 0.0
    var maxAbs = 0

    var i = 0
    while (i < pairLimit) {
      val inLeft = buffer[i]
      val inRight = buffer[i + 1]

      val aLeft = abs(inLeft.toInt())
      val aRight = abs(inRight.toInt())
      if (aLeft > maxAbs) maxAbs = aLeft
      if (aRight > maxAbs) maxAbs = aRight

      val outLeft: Short
      val outRight: Short
      if (swapChannels) {
        outLeft = inRight
        outRight = inLeft
      } else {
        outLeft = inLeft
        outRight = inRight
      }

      buffer[i] = outLeft
      buffer[i + 1] = outRight

      val lNorm = outLeft / 32768.0
      val rNorm = outRight / 32768.0
      sumSqLeft += lNorm * lNorm
      sumSqRight += rNorm * rNorm
      i += 2
    }

    val isSilent = maxAbs == 0
    if (isSilent && applyBtKeepAliveDither && pairLimit >= 2) {
      // Injects a sub-audible 1-LSB alternating pulse on the first frame to prevent
      // Bluetooth A2DP/LE Audio controllers from entering sleep/suspend state.
      buffer[0] = 1
      buffer[1] = -1
    }

    val frameCount = pairLimit / 2.0
    val leftRms = sqrt(sumSqLeft / frameCount).toFloat().coerceIn(0f, 1f)
    val rightRms = sqrt(sumSqRight / frameCount).toFloat().coerceIn(0f, 1f)
    return ChannelMetrics(leftRms = leftRms, rightRms = rightRms, isSilent = isSilent)
  }
}
