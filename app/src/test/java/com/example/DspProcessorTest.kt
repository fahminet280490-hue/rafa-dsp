package com.example

import com.example.dsp.DspParams
import com.example.dsp.DspProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class DspProcessorTest {

  private fun generateStereoSine(freqHz: Double, amplitude: Float, frames: Int, sr: Int = 48000): FloatArray {
    val buf = FloatArray(frames * 2)
    for (i in 0 until frames) {
      val s = (sin(2.0 * PI * freqHz * i / sr) * amplitude).toFloat()
      buf[i * 2] = s
      buf[i * 2 + 1] = s
    }
    return buf
  }

  @Test
  fun inputGain_boostsSignalAccurately() {
    val processor = DspProcessor(48000)
    processor.updateParams(
      DspParams(inputGainDb = 6.0206f, eqEnabled = false, compEnabled = false, faderDb = 0f)
    )
    // Run 4096 frames so parameter smoother reaches steady state
    val buf = generateStereoSine(1000.0, 0.25f, 4096)
    processor.processInterleaved(buf, 4096)

    var peak = 0f
    for (i in 3500 until 4096) {
      peak = maxOf(peak, abs(buf[i * 2]))
    }
    assertEquals(0.5f, peak, 0.03f)
  }

  @Test
  fun eq15Band_boostsTargetBandFrequency() {
    val processor = DspProcessor(48000)
    val bands = MutableList(15) { 0f }
    bands[8] = 9.0f // Band 8 = 1000 Hz
    processor.updateParams(
      DspParams(eqEnabled = true, eqBandGainsDb = bands, compEnabled = false)
    )
    val buf = generateStereoSine(1000.0, 0.2f, 4096)
    processor.processInterleaved(buf, 4096)

    var peak = 0f
    for (i in 3000 until 4096) {
      peak = maxOf(peak, abs(buf[i * 2]))
    }
    // +9 dB ~= 2.818x -> 0.2 * 2.818 = 0.563
    assertTrue("Expected boosted 1kHz peak > 0.48, got $peak", peak > 0.48f)
  }

  @Test
  fun compressor_appliesGainReductionAboveThreshold() {
    val processor = DspProcessor(48000)
    processor.updateParams(
      DspParams(
        eqEnabled = false,
        compEnabled = true,
        compThresholdDb = -20f,
        compRatio = 8f,
        compAttackMs = 1f,
        compReleaseMs = 50f,
        compMakeupDb = 0f
      )
    )
    // -6 dBFS input (0.5 amplitude) is 14 dB above -20 dB threshold
    val buf = generateStereoSine(440.0, 0.5f, 4096)
    val telemetry = processor.processInterleaved(buf, 4096)

    assertTrue("Expected gainReductionDb > 6 dB, got ${telemetry.gainReductionDb}", telemetry.gainReductionDb > 6f)
  }

  @Test
  fun pan_hardLeftAndHardRightIsolateChannels() {
    val processor = DspProcessor(48000)
    processor.updateParams(DspParams(eqEnabled = false, compEnabled = false, pan = -1.0f))
    val bufLeft = generateStereoSine(1000.0, 0.5f, 4096)
    processor.processInterleaved(bufLeft, 4096)

    var maxL = 0f
    var maxR = 0f
    for (i in 3800 until 4096) {
      maxL = maxOf(maxL, abs(bufLeft[i * 2]))
      maxR = maxOf(maxR, abs(bufLeft[i * 2 + 1]))
    }
    assertTrue("Expected strong Left channel", maxL > 0.45f)
    assertTrue("Expected silent Right channel on hard left pan, got $maxR", maxR < 0.01f)
  }

  @Test
  fun muteAndSolo_andClipResetBehavior() {
    val processor = DspProcessor(48000)
    // Hot signal to trigger clip
    processor.updateParams(DspParams(inputGainDb = 12f, eqEnabled = false, compEnabled = false))
    val hotBuf = generateStereoSine(1000.0, 0.5f, 2048)
    val clipTelemetry = processor.processInterleaved(hotBuf, 2048)
    assertTrue("Expected clipL latched", clipTelemetry.clipL)

    // Settle input gain at 0 dB before resetting clip indicator
    processor.updateParams(DspParams(inputGainDb = 0f, eqEnabled = false, compEnabled = false, isMuted = true, isSoloed = false))
    processor.processInterleaved(generateStereoSine(1000.0, 0.5f, 4096), 4096)

    processor.requestClipReset()
    val muteBuf = generateStereoSine(1000.0, 0.5f, 4096)
    val muteTelemetry = processor.processInterleaved(muteBuf, 4096)
    assertFalse("Clip should be cleared after reset", muteTelemetry.clipL)
    assertTrue("Input peak meter should remain active while muted", muteTelemetry.inputPeakDbL > -10f)
    // Tail audio samples after 8ms ramp should be completely silent
    assertTrue("Tail audio samples should be silent when muted", abs(muteBuf[4095 * 2]) < 0.001f)
    // Run additional blocks to verify ballistic meter decays toward -60 dB
    var decayedTelemetry = muteTelemetry
    repeat(35) {
      val b = generateStereoSine(1000.0, 0.5f, 4096)
      decayedTelemetry = processor.processInterleaved(b, 4096)
    }
    assertTrue("Output peak meter should decay below -40 dB when muted", decayedTelemetry.outputPeakDbL < -40f)

    // Solo overrides mute (PFL audition)
    processor.updateParams(DspParams(inputGainDb = 0f, eqEnabled = false, compEnabled = false, isMuted = true, isSoloed = true))
    val soloBuf = generateStereoSine(1000.0, 0.5f, 4096)
    val soloTelemetry = processor.processInterleaved(soloBuf, 4096)
    assertTrue("Solo should override Mute and pass audio", soloTelemetry.outputPeakDbL > -10f)
  }
}
