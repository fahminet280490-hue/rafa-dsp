package com.example.dsp

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin

/**
 * Allocation-free real-time stereo audio signal generator for testing and auditioning
 * the 15-Band EQ, Compressor, Pan, Fader, and Peak Meter without external audio hardware.
 */
class SignalGenerator(private var sampleRate: Int = 48000) {

  private var phaseSine = 0.0
  private var phaseSweep = 0.0
  private var sweepTimeSec = 0.0

  // Groove synth state
  private var grooveSampleCounter = 0L
  private var phaseBass = 0.0
  private var phasePad1 = 0.0
  private var phasePad2 = 0.0
  private var phasePad3 = 0.0
  private var phaseKick = 0.0
  private var kickEnv = 0.0
  private var hatEnv = 0.0

  // Pink noise Voss-McCartney state (L & R)
  private var b0L = 0f; private var b1L = 0f; private var b2L = 0f
  private var b3L = 0f; private var b4L = 0f; private var b5L = 0f; private var b6L = 0f
  private var b0R = 0f; private var b1R = 0f; private var b2R = 0f
  private var b3R = 0f; private var b4R = 0f; private var b5R = 0f; private var b6R = 0f
  private var rngState = 0x12345678L

  fun setSampleRate(sr: Int) {
    if (sr > 0) sampleRate = sr
  }

  fun fillInterleaved(buffer: FloatArray, frameCount: Int, waveform: GeneratorWaveform) {
    when (waveform) {
      GeneratorWaveform.GROOVE_SYNTH -> fillGrooveSynth(buffer, frameCount)
      GeneratorWaveform.PINK_NOISE -> fillPinkNoise(buffer, frameCount)
      GeneratorWaveform.SINE_1KHZ -> fillSine1k(buffer, frameCount)
      GeneratorWaveform.FREQ_SWEEP -> fillSweep(buffer, frameCount)
    }
  }

  private fun nextWhiteNoise(): Float {
    // Fast xorshift32 PRNG (-1.0..1.0)
    var x = rngState
    x = x xor (x shl 13)
    x = x xor (x ushr 17)
    x = x xor (x shl 5)
    rngState = x
    val intVal = (x and 0xFFFF).toInt()
    return (intVal / 32768.0f) - 1.0f
  }

  private fun fillSine1k(buffer: FloatArray, frameCount: Int) {
    val inc = 2.0 * PI * 1000.0 / sampleRate
    val amp = 0.2512f // -12 dBFS
    for (i in 0 until frameCount) {
      val s = (sin(phaseSine) * amp).toFloat()
      phaseSine += inc
      if (phaseSine > 2.0 * PI) phaseSine -= 2.0 * PI
      val idx = i shl 1
      buffer[idx] = s
      buffer[idx + 1] = s
    }
  }

  private fun fillSweep(buffer: FloatArray, frameCount: Int) {
    val duration = 6.0
    val fStart = 25.0
    val fEnd = 18000.0
    val k = ln(fEnd / fStart)
    val dt = 1.0 / sampleRate
    val amp = 0.25f

    for (i in 0 until frameCount) {
      val tNorm = (sweepTimeSec % duration) / duration
      val freq = fStart * exp(k * tNorm)
      phaseSweep += 2.0 * PI * freq * dt
      if (phaseSweep > 2.0 * PI) phaseSweep -= 2.0 * PI
      sweepTimeSec += dt
      val s = (sin(phaseSweep) * amp).toFloat()
      val idx = i shl 1
      buffer[idx] = s
      buffer[idx + 1] = s
    }
  }

  private fun fillPinkNoise(buffer: FloatArray, frameCount: Int) {
    for (i in 0 until frameCount) {
      val wL = nextWhiteNoise()
      b0L = 0.99886f * b0L + wL * 0.0555179f
      b1L = 0.99332f * b1L + wL * 0.0750759f
      b2L = 0.96900f * b2L + wL * 0.1538520f
      b3L = 0.86650f * b3L + wL * 0.3104856f
      b4L = 0.55000f * b4L + wL * 0.5329522f
      b5L = -0.7616f * b5L - wL * 0.0168980f
      val pinkL = (b0L + b1L + b2L + b3L + b4L + b5L + b6L + wL * 0.5362f) * 0.045f
      b6L = wL * 0.115926f

      val wR = nextWhiteNoise()
      b0R = 0.99886f * b0R + wR * 0.0555179f
      b1R = 0.99332f * b1R + wR * 0.0750759f
      b2R = 0.96900f * b2R + wR * 0.1538520f
      b3R = 0.86650f * b3R + wR * 0.3104856f
      b4R = 0.55000f * b4R + wR * 0.5329522f
      b5R = -0.7616f * b5R - wR * 0.0168980f
      val pinkR = (b0R + b1R + b2R + b3R + b4R + b5R + b6R + wR * 0.5362f) * 0.045f
      b6R = wR * 0.115926f

      val idx = i shl 1
      buffer[idx] = pinkL
      buffer[idx + 1] = pinkR
    }
  }

  private fun fillGrooveSynth(buffer: FloatArray, frameCount: Int) {
    val sr = sampleRate.toDouble()
    val samplesPerBeat = (sr * 0.5).toLong() // 120 BPM
    val samplesPerHalfBeat = samplesPerBeat / 2L

    // Bass notes (A1=55Hz, C2=65.4Hz, D2=73.4Hz, E2=82.4Hz)
    val bassNotes = doubleArrayOf(55.0, 55.0, 65.41, 73.42, 82.41, 73.42, 65.41, 61.74)

    for (i in 0 until frameCount) {
      val stepSample = grooveSampleCounter % samplesPerBeat
      val halfStepSample = grooveSampleCounter % samplesPerHalfBeat
      val beatIndex = ((grooveSampleCounter / samplesPerBeat) % bassNotes.size).toInt()

      if (stepSample == 0L) {
        kickEnv = 1.0
        phaseKick = 0.0
      }
      if (halfStepSample == 0L && stepSample != 0L) {
        hatEnv = 0.9
      }

      // Kick drum (140Hz -> 42Hz pitch drop)
      val kickFreq = 42.0 + 110.0 * kickEnv * kickEnv
      phaseKick += 2.0 * PI * kickFreq / sr
      if (phaseKick > 2.0 * PI) phaseKick -= 2.0 * PI
      val kick = sin(phaseKick) * kickEnv * 0.36
      kickEnv *= exp(-1.0 / (0.095 * sr))

      // Warm sub-rich bass saw/sine hybrid
      val bassFreq = bassNotes[beatIndex]
      phaseBass += bassFreq / sr
      if (phaseBass >= 1.0) phaseBass -= 1.0
      val sawBass = (2.0 * phaseBass - 1.0) * 0.35 + sin(2.0 * PI * phaseBass) * 0.65
      val bassGate = exp(-stepSample.toDouble() / (0.28 * sr))
      val bass = sawBass * bassGate * 0.22

      // Wide stereo chord pad (A3, C4, E4, G4 harmonics)
      phasePad1 += 2.0 * PI * 220.0 / sr
      phasePad2 += 2.0 * PI * 261.63 / sr
      phasePad3 += 2.0 * PI * 329.63 / sr
      if (phasePad1 > 2.0 * PI) phasePad1 -= 2.0 * PI
      if (phasePad2 > 2.0 * PI) phasePad2 -= 2.0 * PI
      if (phasePad3 > 2.0 * PI) phasePad3 -= 2.0 * PI
      val padL = (sin(phasePad1) + 0.7 * sin(phasePad2 * 2.0) + 0.5 * sin(phasePad3)) * 0.065
      val padR = (sin(phasePad1 * 1.003) + 0.7 * sin(phasePad2) + 0.5 * sin(phasePad3 * 1.997)) * 0.065

      // Crisp hi-hat transient (high-frequency content for 6.3k-16k EQ bands)
      val hatNoise = nextWhiteNoise().toDouble()
      val hat = hatNoise * hatEnv * 0.14
      hatEnv *= exp(-1.0 / (0.022 * sr))

      val outL = (kick + bass + padL + hat).toFloat()
      val outR = (kick + bass + padR + hat * 0.85).toFloat()

      val idx = i shl 1
      buffer[idx] = outL
      buffer[idx + 1] = outR
      grooveSampleCounter++
    }
  }
}
