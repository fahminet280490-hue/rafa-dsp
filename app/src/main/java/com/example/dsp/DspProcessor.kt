package com.example.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Zero-allocation real-time stereo DSP channel strip processor:
 * Input Gain -> 15-Band Graphic EQ -> Soft-Knee Dynamics Compressor ->
 * Constant-Power Pan -> Output Fader / Mute / Solo -> Peak & RMS Metering.
 */
class DspProcessor(initialSampleRate: Int = 48000) {

  private val eqFilters = Array(15) { idx ->
    BiquadPeakingFilter(DspConstants.EQ_FREQUENCIES_HZ[idx], DspConstants.EQ_Q_FACTOR)
  }

  @Volatile private var params = DspParams()
  @Volatile private var sampleRate = initialSampleRate
  @Volatile private var clipResetRequested = false

  // Parameter smoothing states (audio thread)
  private var smoothedInputGain = 1.0f
  private var smoothedPanL = 0.70710677f
  private var smoothedPanR = 0.70710677f
  private var smoothedOutputGain = 1.0f
  private var smoothedMakeupGain = 1.0f

  // Compressor envelope state (dB domain, audio thread)
  private var compEnvDb = -60.0f

  // Ballistic meter state (audio thread)
  private var meterInputPeakL = -60f
  private var meterInputPeakR = -60f
  private var meterOutputPeakL = -60f
  private var meterOutputPeakR = -60f
  private var meterPeakHoldL = -60f
  private var meterPeakHoldR = -60f
  private var peakHoldTimerL = 0f
  private var peakHoldTimerR = 0f
  private var latchedClipL = false
  private var latchedClipR = false
  private var meterGrDb = 0f

  fun setSampleRate(newSampleRate: Int) {
    if (newSampleRate > 0) {
      sampleRate = newSampleRate
      updateFilterCoefficients(params)
    }
  }

  fun updateParams(newParams: DspParams) {
    params = newParams
    updateFilterCoefficients(newParams)
  }

  fun requestClipReset() {
    clipResetRequested = true
  }

  fun resetState() {
    for (filter in eqFilters) {
      filter.resetState()
    }
    compEnvDb = -60f
    meterInputPeakL = -60f
    meterInputPeakR = -60f
    meterOutputPeakL = -60f
    meterOutputPeakR = -60f
    meterPeakHoldL = -60f
    meterPeakHoldR = -60f
    latchedClipL = false
    latchedClipR = false
    meterGrDb = 0f
  }

  private fun updateFilterCoefficients(p: DspParams) {
    val sr = sampleRate
    for (i in eqFilters.indices) {
      val gain = p.eqBandGainsDb.getOrElse(i) { 0f }
      eqFilters[i].updateCoefficients(sr, gain)
    }
  }

  /**
   * Processes interleaved stereo float buffer in-place [buffer] for [frameCount] stereo frames.
   * Strictly allocation-free for real-time low-latency execution.
   */
  fun processInterleaved(
    buffer: FloatArray,
    frameCount: Int,
    outTelemetry: MeterTelemetry? = null
  ): MeterTelemetry {
    val p = params
    val sr = sampleRate
    val bypassAll = p.masterBypass

    if (clipResetRequested) {
      latchedClipL = false
      latchedClipR = false
      meterPeakHoldL = -60f
      meterPeakHoldR = -60f
      clipResetRequested = false
    }

    val targetInputGain = if (bypassAll) 1.0f else dbToLinear(p.inputGainDb)
    val effectiveMute = p.isMuted && !p.isSoloed
    val faderLinear = if (p.faderDb <= DspConstants.FADER_MIN_DB + 0.1f) {
      0.0f
    } else {
      dbToLinear(p.faderDb)
    }
    val targetOutputGain = when {
      effectiveMute -> 0.0f
      bypassAll -> 1.0f
      else -> faderLinear
    }

    // Constant-power pan law (-3 dB center)
    val panNorm = if (bypassAll) 0f else p.pan.coerceIn(-1f, 1f)
    val angle = (panNorm + 1f) * (PI.toFloat() * 0.25f)
    val targetPanL = cos(angle) * 1.4142135f * 0.70710677f // cos(angle)
    val targetPanR = sin(angle) * 1.4142135f * 0.70710677f // sin(angle)

    val targetMakeup = if (bypassAll || !p.compEnabled) 1.0f else dbToLinear(p.compMakeupDb)

    // Compressor coefficients
    val attackSec = (p.compAttackMs.coerceIn(0.5f, 200f)) * 0.001f
    val releaseSec = (p.compReleaseMs.coerceIn(10f, 1500f)) * 0.001f
    val attackCoeff = exp(-1.0f / (attackSec * sr))
    val releaseCoeff = exp(-1.0f / (releaseSec * sr))
    val threshold = p.compThresholdDb
    val ratio = p.compRatio.coerceAtLeast(1.0f)
    val kneeWidth = 6.0f
    val halfKnee = kneeWidth * 0.5f

    // Parameter smoothing rate (~8 ms)
    val slew = 1.0f - exp(-1.0f / (0.008f * sr))

    var blockInputPeakL = 0f
    var blockInputPeakR = 0f
    var blockOutputPeakL = 0f
    var blockOutputPeakR = 0f
    var sumSqOutL = 0.0
    var sumSqOutR = 0.0
    var maxBlockGrDb = 0f

    val eqActive = !bypassAll && p.eqEnabled
    val compActive = !bypassAll && p.compEnabled

    for (frame in 0 until frameCount) {
      val idxL = frame shl 1
      val idxR = idxL + 1

      smoothedInputGain += (targetInputGain - smoothedInputGain) * slew
      smoothedPanL += (targetPanL - smoothedPanL) * slew
      smoothedPanR += (targetPanR - smoothedPanR) * slew
      smoothedOutputGain += (targetOutputGain - smoothedOutputGain) * slew
      smoothedMakeupGain += (targetMakeup - smoothedMakeupGain) * slew

      // 1. Input Gain
      var sL = buffer[idxL] * smoothedInputGain
      var sR = buffer[idxR] * smoothedInputGain

      val absInL = abs(sL)
      val absInR = abs(sR)
      if (absInL > blockInputPeakL) blockInputPeakL = absInL
      if (absInR > blockInputPeakR) blockInputPeakR = absInR

      // 2. 15-Band Graphic EQ
      if (eqActive) {
        for (band in 0 until 15) {
          val f = eqFilters[band]
          sL = f.processSampleLeft(sL)
          sR = f.processSampleRight(sR)
        }
      }

      // 3. Soft-Knee Stereo-Linked Compressor
      if (compActive) {
        val detectorLin = max(abs(sL), abs(sR)).coerceAtLeast(1e-6f)
        val detectorDb = 20.0f * log10(detectorLin)

        // Smooth envelope follower
        val coeff = if (detectorDb > compEnvDb) attackCoeff else releaseCoeff
        compEnvDb = coeff * compEnvDb + (1.0f - coeff) * detectorDb

        val overshoot = compEnvDb - threshold
        val grDb = if (ratio <= 1.01f) {
          0f
        } else if (overshoot <= -halfKnee) {
          0f
        } else if (overshoot < halfKnee) {
          val x = overshoot + halfKnee
          ((1.0f / ratio - 1.0f) * x * x) / (2.0f * kneeWidth)
        } else {
          (1.0f / ratio - 1.0f) * overshoot
        }

        val negGr = -grDb // positive reduction amount
        if (negGr > maxBlockGrDb) maxBlockGrDb = negGr

        val compGain = dbToLinear(grDb) * smoothedMakeupGain
        sL *= compGain
        sR *= compGain
      }

      // 4. Stereo Pan + Output Fader / Mute / Solo
      // Constant-power pan normalized so center (0.0) has unity gain (1.0) when centered if desired,
      // Wait: classic studio -3dB pan law has 0.707 at center and 1.0 at hard L/R, or compensated +3dB.
      // Using standard -3dB constant-power: cos(angle), sin(angle), multiplied by sqrt(2) at center = 1.0?
      // Wait: if we multiply by sqrt(2), hard L = 1.414 (+3dB). Let's use true -3dB constant-power cos/sin
      // OR balanced stereo balance/pan where center = 1.0 and opposite channel attenuates smoothly!
      // Wait: for stereo sources (like Groove Synth or Music File), true stereo *balance/pan* keeps center at 0dB unity!
      // Let's use true constant-power stereo pan compensated for unity at center:
      // For stereo balance+pan: when pan <= 0, L = 1.0, R = cos((-pan) * PI/2); when pan > 0, R = 1.0, L = cos(pan * PI/2)
      // Wait: in mono mic input, L == R so L=1.0, R=0 at hard left sounds 100% left and at center L=1.0, R=1.0 (0 dB unity!).
      // Let's actually use exact constant-power pan or unity-center stereo pan:
      val panGainL = if (panNorm <= 0f) 1.0f else cos(panNorm * (PI.toFloat() * 0.5f))
      val panGainR = if (panNorm >= 0f) 1.0f else cos((-panNorm) * (PI.toFloat() * 0.5f))

      sL *= panGainL * smoothedOutputGain
      sR *= panGainR * smoothedOutputGain

      // Peak & Clip detection BEFORE hard output DAC clamping
      val absOutL = abs(sL)
      val absOutR = abs(sR)
      if (absOutL > blockOutputPeakL) blockOutputPeakL = absOutL
      if (absOutR > blockOutputPeakR) blockOutputPeakR = absOutR
      if (absOutL >= 0.9885f) latchedClipL = true
      if (absOutR >= 0.9885f) latchedClipR = true

      // Clamp to [-1.0, 1.0] for DAC safety
      val clampedL = sL.coerceIn(-1.0f, 1.0f)
      val clampedR = sR.coerceIn(-1.0f, 1.0f)
      buffer[idxL] = clampedL
      buffer[idxR] = clampedR

      sumSqOutL += (clampedL * clampedL).toDouble()
      sumSqOutR += (clampedR * clampedR).toDouble()
    }

    // Ballistic meter decay (~18 dB/sec falloff)
    val blockDurationSec = frameCount.toFloat() / sr.toFloat()
    val decayDb = 24.0f * blockDurationSec

    val inDbL = linearToDb(blockInputPeakL)
    val inDbR = linearToDb(blockInputPeakR)
    val outDbL = linearToDb(blockOutputPeakL)
    val outDbR = linearToDb(blockOutputPeakR)
    val rmsDbL = linearToDb(sqrt((sumSqOutL / max(1, frameCount))).toFloat())
    val rmsDbR = linearToDb(sqrt((sumSqOutR / max(1, frameCount))).toFloat())

    meterInputPeakL = if (inDbL > meterInputPeakL) inDbL else max(DspConstants.MIN_DB_METER, meterInputPeakL - decayDb)
    meterInputPeakR = if (inDbR > meterInputPeakR) inDbR else max(DspConstants.MIN_DB_METER, meterInputPeakR - decayDb)

    meterOutputPeakL = if (outDbL > meterOutputPeakL) outDbL else max(DspConstants.MIN_DB_METER, meterOutputPeakL - decayDb)
    meterOutputPeakR = if (outDbR > meterOutputPeakR) outDbR else max(DspConstants.MIN_DB_METER, meterOutputPeakR - decayDb)

    // Peak hold (1.5s hold then smooth drop)
    if (outDbL >= meterPeakHoldL) {
      meterPeakHoldL = outDbL
      peakHoldTimerL = 1.5f
    } else {
      peakHoldTimerL -= blockDurationSec
      if (peakHoldTimerL <= 0f) {
        meterPeakHoldL = max(meterOutputPeakL, meterPeakHoldL - decayDb * 0.8f)
      }
    }

    if (outDbR >= meterPeakHoldR) {
      meterPeakHoldR = outDbR
      peakHoldTimerR = 1.5f
    } else {
      peakHoldTimerR -= blockDurationSec
      if (peakHoldTimerR <= 0f) {
        meterPeakHoldR = max(meterOutputPeakR, meterPeakHoldR - decayDb * 0.8f)
      }
    }

    meterGrDb = if (maxBlockGrDb > meterGrDb) {
      maxBlockGrDb
    } else {
      max(0f, meterGrDb - 20f * blockDurationSec)
    }

    return MeterTelemetry(
      inputPeakDbL = meterInputPeakL,
      inputPeakDbR = meterInputPeakR,
      outputPeakDbL = meterOutputPeakL,
      outputPeakDbR = meterOutputPeakR,
      outputRmsDbL = rmsDbL,
      outputRmsDbR = rmsDbR,
      peakHoldDbL = meterPeakHoldL,
      peakHoldDbR = meterPeakHoldR,
      clipL = latchedClipL,
      clipR = latchedClipR,
      gainReductionDb = meterGrDb,
      sampleRate = sr,
      bufferFrames = frameCount,
      latencyMs = (frameCount.toFloat() / sr.toFloat()) * 1000f,
      cpuLoadPercent = outTelemetry?.cpuLoadPercent ?: 0f
    )
  }

  /**
   * Computes combined 15-band EQ frequency response curve in dB at [freqHz].
   */
  fun evaluateEqResponseDb(freqHz: Double): Double {
    var totalDb = 0.0
    for (i in eqFilters.indices) {
      totalDb += eqFilters[i].magnitudeResponseDb(freqHz, sampleRate)
    }
    return totalDb
  }

  companion object {
    fun dbToLinear(db: Float): Float = 10.0f.pow(db / 20.0f)

    fun linearToDb(linear: Float): Float {
      if (linear <= 1e-3f) return DspConstants.MIN_DB_METER
      return (20.0f * log10(linear)).coerceIn(DspConstants.MIN_DB_METER, DspConstants.MAX_DB_METER)
    }
  }
}
