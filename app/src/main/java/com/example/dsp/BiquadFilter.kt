package com.example.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Stereo Direct Form II Transposed Biquad Peaking EQ filter
 * using Robert Bristow-Johnson's Audio EQ Cookbook formulas.
 */
class BiquadPeakingFilter(
  val centerFreqHz: Float,
  val qFactor: Float = DspConstants.EQ_Q_FACTOR
) {
  @Volatile private var b0 = 1.0
  @Volatile private var b1 = 0.0
  @Volatile private var b2 = 0.0
  @Volatile private var a1 = 0.0
  @Volatile private var a2 = 0.0

  // Direct Form II Transposed state registers (audio thread only)
  private var z1L = 0.0
  private var z2L = 0.0
  private var z1R = 0.0
  private var z2R = 0.0

  private var lastSampleRate = 48000
  private var lastGainDb = Float.NaN

  fun updateCoefficients(sampleRate: Int, gainDb: Float) {
    if (sampleRate == lastSampleRate && gainDb == lastGainDb) return
    lastSampleRate = sampleRate
    lastGainDb = gainDb

    if (abs(gainDb) < 0.05f) {
      b0 = 1.0
      b1 = 0.0
      b2 = 0.0
      a1 = 0.0
      a2 = 0.0
      return
    }

    val clampedFreq = centerFreqHz.toDouble().coerceIn(10.0, sampleRate * 0.45)
    val aAmp = 10.0.pow(gainDb / 40.0)
    val omega = 2.0 * PI * clampedFreq / sampleRate.toDouble()
    val sinW = sin(omega)
    val cosW = cos(omega)
    val alpha = sinW / (2.0 * qFactor.toDouble())

    val a0 = 1.0 + alpha / aAmp
    val invA0 = 1.0 / a0

    b0 = (1.0 + alpha * aAmp) * invA0
    b1 = (-2.0 * cosW) * invA0
    b2 = (1.0 - alpha * aAmp) * invA0
    a1 = (-2.0 * cosW) * invA0
    a2 = (1.0 - alpha / aAmp) * invA0
  }

  fun processSampleLeft(x: Float): Float {
    val xd = x.toDouble()
    val y = b0 * xd + z1L
    z1L = b1 * xd - a1 * y + z2L
    z2L = b2 * xd - a2 * y
    if (abs(z1L) < 1e-18) z1L = 0.0
    if (abs(z2L) < 1e-18) z2L = 0.0
    return y.toFloat()
  }

  fun processSampleRight(x: Float): Float {
    val xd = x.toDouble()
    val y = b0 * xd + z1R
    z1R = b1 * xd - a1 * y + z2R
    z2R = b2 * xd - a2 * y
    if (abs(z1R) < 1e-18) z1R = 0.0
    if (abs(z2R) < 1e-18) z2R = 0.0
    return y.toFloat()
  }

  fun resetState() {
    z1L = 0.0
    z2L = 0.0
    z1R = 0.0
    z2R = 0.0
  }

  /**
   * Computes exact filter magnitude response in dB at frequency [freqHz]
   * for plotting the live EQ curve in the UI.
   */
  fun magnitudeResponseDb(freqHz: Double, sampleRate: Int): Double {
    val w = 2.0 * PI * freqHz / sampleRate.toDouble()
    val cosW = cos(w)
    val sinW = sin(w)
    val cos2W = cos(2.0 * w)
    val sin2W = sin(2.0 * w)

    val numRe = b0 + b1 * cosW + b2 * cos2W
    val numIm = -b1 * sinW - b2 * sin2W
    val denRe = 1.0 + a1 * cosW + a2 * cos2W
    val denIm = -a1 * sinW - a2 * sin2W

    val numMagSq = numRe * numRe + numIm * numIm
    val denMagSq = (denRe * denRe + denIm * denIm).coerceAtLeast(1e-24)
    val mag = sqrt(numMagSq / denMagSq)
    return 20.0 * log10(mag.coerceAtLeast(1e-6))
  }
}
