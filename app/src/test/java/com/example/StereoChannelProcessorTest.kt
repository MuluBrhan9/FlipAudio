package com.example

import com.example.audio.StereoChannelProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StereoChannelProcessorTest {

  @Test
  fun `swapChannels reverses interleaved left and right samples`() {
    val samples = shortArrayOf(12000, -4000, 8000, 1000)
    val metrics = StereoChannelProcessor.processStereoPcm16(samples, samples.size, swapChannels = true)

    assertEquals((-4000).toShort(), samples[0])
    assertEquals(12000.toShort(), samples[1])
    assertEquals(1000.toShort(), samples[2])
    assertEquals(8000.toShort(), samples[3])
    assertFalse(metrics.isSilent)
    assertTrue(metrics.rightRms > metrics.leftRms)
  }

  @Test
  fun `normal mode preserves left and right samples`() {
    val samples = shortArrayOf(15000, 0, 15000, 0)
    val metrics = StereoChannelProcessor.processStereoPcm16(samples, samples.size, swapChannels = false)

    assertEquals(15000.toShort(), samples[0])
    assertEquals(0.toShort(), samples[1])
    assertTrue(metrics.leftRms > 0.3f)
    assertEquals(0f, metrics.rightRms, 0.0001f)
  }

  @Test
  fun `silent buffer injects sub-audible keepalive dither when enabled`() {
    val samples = shortArrayOf(0, 0, 0, 0)
    val metrics =
      StereoChannelProcessor.processStereoPcm16(
        buffer = samples,
        sampleCount = samples.size,
        swapChannels = true,
        applyBtKeepAliveDither = true,
      )

    assertTrue(metrics.isSilent)
    assertEquals(1.toShort(), samples[0])
    assertEquals((-1).toShort(), samples[1])
    assertEquals(0.toShort(), samples[2])
  }
}
